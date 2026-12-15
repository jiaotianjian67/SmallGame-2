package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

public final class BatchCheck {
    static void checkSpeed(Room room,int ticks){
        var p=new UUID(0,2);
        room.add(p,"P2",room.pack);
        room.ready(HOST,true,0);
        room.ready(p,true,0);
        room.begin(100);
        var cover=room.game.cover();
        check(cover.holdTicks()==ticks && cover.cooldownTicks()==0,"timing");
        var seen=new HashSet<Integer>();
        for(var cell:room.game.board().cells().keySet()){
            int initial=cover.layers(cell);
            if(!seen.add(initial)) continue;
            int count=0;
            var belt=new Loadout.Belt(room.selectedMode().loadout());
            while(cover.layers(cell)>0){
                int before=cover.layers(cell);
                var dig=new DigProgress(room,null,net.minecraft.core.BlockPos.ZERO,cell,0);
                check(dig.stage(ticks-1)<10 && dig.stage(ticks)==10,"hold duration");
                check(cover.targetY(cell)==(before>8?0:-1),"target");
                check(cover.harvest(cell,n->check(n==Math.max(0,before-2),"world update")),"harvest");
                int removed=before-cover.layers(cell);
                check(removed==Math.min(2,before),"overdraft");
                for(int i=0;i<removed;i++) belt.harvest();
                count++;
            }
            check(count==(initial+1)/2 && belt.total()==8+2*initial,"column");
        }
        check(seen.size()==8,"surface coverage");
    }
    static byte[] sample(Path source,int ticks,int batch) throws Exception {
        var buffer=new ByteArrayOutputStream();
        try(var input=new ZipFile(source.toFile()); var output=new ZipOutputStream(buffer)){
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                var json=read(input,name);
                if(name.equals("arena.json")) {
                    var cover=json.getAsJsonObject("cover");
                    cover.addProperty("layersPerHarvest",batch);
                    cover.addProperty("holdTicks",ticks);
                }
                output.putNextEntry(new ZipEntry(name));
                output.write(json.toString().getBytes(UTF_8));
                output.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=1 || !Set.of("accept","reject").contains(args[0]))
            throw new IllegalArgumentException("accept|reject");
        boolean accept=args[0].equals("accept");
        Path source=Path.of("releases/1.1.1/snowfight.zip");
        byte[] old=Files.readAllBytes(source);
        String baseline=digest(old);
        check(baseline.equals("31877dac3dcf863d788ef064188b6beff551a81a0328dd44d5e8a2724fdc0951"),"1.1.1 changed");
        Path zip=Path.of("releases/1.2.0/snowfight.zip");
        byte[] candidate=Files.readAllBytes(zip);
        check(Files.readString(zip.resolveSibling("SHA256SUMS.txt")).strip()
            .equalsIgnoreCase(digest(candidate)+"  snowfight.zip"),"checksum");
        try(var a=new ZipFile(source.toFile());var b=new ZipFile(zip.toFile())){
            check(b.size()==4,"archive");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                try(var in=b.getInputStream(b.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                        .replace("\r\n","\n").getBytes(UTF_8)),name+" source mismatch");
                }
                var expected=read(a,name);
                var actual=read(b,name);
                if(name.equals("manifest.json")){
                    expected.addProperty("version","1.2.0");
                    var desc=actual.get("description").getAsString();
                    check(desc.contains("每铲最多 2 片"),"description");
                    expected.addProperty("description",desc);
                }
                if(name.equals("arena.json")){
                    var cover=expected.getAsJsonObject("cover");
                    cover.addProperty("holdTicks",1);
                    cover.addProperty("layersPerHarvest",2);
                }
                check(expected.equals(actual),name+" unexpected change");
            }
        }
        Path root=Files.createTempDirectory(Path.of("checks"),"batch-");
        Path file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try {
            var loader=new Packs(root);
            var original=load(loader,file,old,baseline);
            var room=reserve(original,1);
            for(int ticks:new int[]{1,2,8}) {
                byte[] bytes=ticks==1?candidate:sample(source,ticks,2);
                var pack=load(loader,file,bytes,accept?digest(bytes):baseline);
                var fresh=new Packs(root);
                String cold=fresh.reload();
                if(accept){
                    check(fresh.all().get("snowfight").hash().equals(pack.hash()),cold);
                    check(!room.unavailable(pack).isEmpty(),"old room changed");
                    var current=reserve(pack,2);
                    checkSpeed(current,ticks);
                    for(int invalid:new int[]{0,3}){
                        load(loader,file,sample(source,ticks,invalid),pack.hash());
                        var empty=new Packs(root);
                        String rejection=empty.reload();
                        check(empty.all().isEmpty(),rejection);
                    }
                    load(loader,file,new byte[]{0,1},pack.hash());
                    var restored=load(loader,file,old,baseline);
                    check(current.pack.hash().equals(digest(bytes)),"lost new room");
                    check(room.unavailable(restored).isEmpty() && reserve(restored,3).pack.hash().equals(baseline),"rollback");
                }else{
                    check(fresh.all().isEmpty()&&cold.contains("layersPerHarvest"),cold);
                    load(loader,file,old,baseline);
                }
                check(room.pack.hash().equals(baseline),"lost old room");
                System.out.println("holdTicks="+ticks+" "+cold);
            }
        }finally{
            Files.deleteIfExists(file);
            Files.delete(root.resolve("packs"));
            Files.delete(root);
        }
    }
}
