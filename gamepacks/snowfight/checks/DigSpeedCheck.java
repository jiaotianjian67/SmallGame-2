package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

public final class DigSpeedCheck {
    public static void main(String[] args) throws Exception {
        Path old=Path.of("releases/1.1.0/snowfight.zip");
        Path zip=Path.of("releases/1.1.1/snowfight.zip");
        byte[] before=Files.readAllBytes(old), after=Files.readAllBytes(zip);
        String baseline=digest(before), hash=digest(after);
        check(baseline.equals("810a5bc53aad9c29908180a0d610fb0ea3aa14fb922a278e21885a8b600c687c"),"wrong rollback ZIP");
        check(Files.readString(zip.resolveSibling("SHA256SUMS.txt")).strip()
            .equalsIgnoreCase(hash+"  snowfight.zip"),"wrong checksum");
        try(var a=new ZipFile(old.toFile()); var b=new ZipFile(zip.toFile())) {
            check(b.size()==4,"archive");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                try(var in=b.getInputStream(b.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                        .replace("\r\n","\n").getBytes(UTF_8)),name+" source mismatch");
                }
                var expected=read(a,name);
                if(name.equals("manifest.json")) expected.addProperty("version","1.1.1");
                if(name.equals("arena.json")) expected.getAsJsonObject("cover").addProperty("holdTicks",2);
                check(expected.equals(read(b,name)),name+" unexpected change");
            }
        }
        Path root=Files.createTempDirectory(Path.of("checks"),"speed-");
        Path file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try {
            var loader=new Packs(root);
            var first=reserve(load(loader,file,before,baseline),1);
            var second=reserve(load(loader,file,after,hash),2);
            check(!first.unavailable(second.pack).isEmpty(),"occupied room changed");
            for(var room:List.of(first,second)){
                var other=new UUID(0,2);
                room.add(other,"P2",room.pack);
                room.ready(HOST,true,0);
                room.ready(other,true,0);
                room.begin(100);
                var cover=room.game.cover();
                int ticks=cover.holdTicks();
                check(ticks==(room==first?8:2) && cover.cooldownTicks()==0,"duration");
                var seen=new HashSet<Integer>();
                for(var cell:room.game.board().cells().keySet()){
                    int initial=cover.layers(cell);
                    if(!seen.add(initial))continue;
                    int elapsed=0;
                    var belt=new Loadout.Belt(room.selectedMode().loadout());
                    for(int h=initial;h>0;h--){
                        check(cover.targetY(cell)==(h>8?0:-1),"wrong height");
                        var dig=new DigProgress(room,null,net.minecraft.core.BlockPos.ZERO,cell,elapsed);
                        for(int i=0;i<ticks;i++) check(dig.stage(elapsed+i)<10,"early completion");
                        elapsed+=ticks;
                        check(dig.stage(elapsed)==10,"late completion");
                        check(cover.harvest(cell,n->{ }),"missing harvest");
                        belt.harvest();
                    }
                    check(elapsed==initial*ticks && belt.total()==8+2*initial && cover.layers(cell)==0,"total");
                }
                check(seen.size()==8,"surface coverage");
                System.out.printf("%s: %d ticks/layer, %d..%d ticks/column%n",room.pack.version(),ticks,9*ticks,16*ticks);
            }
            var restored=load(loader,file,before,baseline);
            check(second.game.cover().holdTicks()==2 && !second.unavailable(restored).isEmpty(),"rollback isolation");
            System.out.println("PASS speed, delta, inventory and rollback "+hash);
        } finally {
            Files.deleteIfExists(file);
            Files.delete(root.resolve("packs"));
            Files.delete(root);
        }
    }
}
