package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.ColorPartyCheck.*;
import static io.github.jiaotianjian67.smallgame.Candidate04Check.*;

public final class Candidate05Check {
    static final int[][] COUNTS={
        {60,55,50,45,40,35,30,25,20},
        {73,67,61,55,49,43,37,31,25},
        {88,81,73,66,59,51,44,37,29},
        {104,95,87,78,69,61,52,43,35}
    };

    static void rounds(Pack p,Room.Mode mode,int count,boolean eliminate){
        int tier=Math.min(3,(count-1)/2), side=19+2*tier;
        var ids=new ArrayList<UUID>();
        var feet=new LinkedHashMap<UUID,Foot>();
        for(int i=0;i<count;i++){
            var id=new UUID(0,i+1);
            ids.add(id);
            feet.put(id,center(new Pos(i%side-side/2,0,i/side-side/2)));
        }
        var g=new Game(p,ids,101,SEED+count,mode);
        var f=new Floor();
        f.replace(g.board().cells());
        check(g.board().size()==side,"players="+count+" size="+g.board().size()+" expected="+side);
        if(eliminate){
            var fall=new HashMap<UUID,Foot>();
            for(var id:ids.subList(2,count)){
                fall.put(id,new Foot(0,-3,0,false));
                feet.remove(id);
            }
            g.tick(102,fall,f);
            check(!g.alive(ids.getLast())&&!g.done(),"elimination");
        }
        var common=new HashSet<>(f.cells.keySet());
        long start=101;
        for(int r=1;r<=20;r++){
            pattern(g,r);
            check(g.board().size()==side&&f.cells.size()==side*side,"size changed");
            checkMaterials(g,f,r);
            var target="minecraft:"+g.hotbarTarget();
            var safe=new HashSet<Pos>();
            for(var entry:f.cells.entrySet()){
                var pos=entry.getKey();
                check(Math.abs(pos.x())<=side/2&&Math.abs(pos.z())<=side/2&&pos.y()==0,"outside");
                if(target.equals(entry.getValue()))safe.add(pos);
            }
            check(safe.size()==COUNTS[tier][stage(r)],"safe "+count+" r"+r+" got "+safe.size());
            common.retainAll(safe);
            for(var pos:f.cells.keySet())check(safe.stream().anyMatch(q->dist2(pos,q)<=8),"unreachable");
            long end=g.deadline();
            check(end-start==Math.max(40,120-10*(r-1)),"timer");
            g.tick(end,feet,f);
            check(f.cells.keySet().equals(safe),"wrong survivors");
            start=end+40;
            g.tick(start,feet,f);
        }
        check(common.isEmpty(),"permanent safe cell");
    }

    static void limits(Pack pack,Room.Mode mode,int n){
        Room room=new Room(pack,1);
        room.add(A,"A",pack);
        room.limits(A,1,128,1);
        room.selectMode(A,mode.id());
        for(int i=2;i<=n;i++)room.add(new UUID(0,i),"P"+i,pack);
        for(int i=1;i<=n;i++)room.ready(new UUID(0,i),true,1);
        room.begin(101);
        check(room.game.board().size()==(n<=2?19:n<=4?21:n<=6?23:25),"capacity vs roster");
    }

    static void invalid(Pack p){
        for(String key:List.of("missing","even","order","large")){
            var data=p.data();
            var steps=data.getAsJsonObject("arena").getAsJsonArray("sizeSteps");
            var second=steps.get(1).getAsJsonObject();
            switch(key){
                case "missing" -> check(data.getAsJsonObject("manifest").getAsJsonArray("requires")
                    .remove(new com.google.gson.JsonPrimitive("arena:size_steps")),"capability");
                case "even" -> second.addProperty("size",20);
                case "large" -> steps.get(3).getAsJsonObject().addProperty("size",27);
                case "order" -> second.addProperty("from",1);
            }
            try{Schema.validate(data,"invalid");}catch(IllegalArgumentException expected){continue;}
            throw new AssertionError("accepted "+key);
        }
        System.out.println("PASS rejected four invalid configs");
    }

    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),work=Path.of(args[1]);
        Path releases=root.resolve("releases/1.0.2");
        Path old=releases.resolve("candidate-04/ColorParty.zip");
        Path zip=releases.resolve("candidate-05/ColorParty.zip");
        Path live=Files.createDirectory(work.resolve("packs")).resolve("ColorParty.zip");
        Packs loader=new Packs(work);
        Pack original=load(loader,live,old);
        Room pinned=waiting(original,1);
        if(args.length>2){rounds(original,Room.modes(original).getFirst(),4,false);return;}
        try(var archive=new ZipFile(zip.toFile())){
            check(archive.size()==4,"entry count");
            for(var name:List.of("arena.json","rules.json","manifest.json","views.json"))
                try(var stream=archive.getInputStream(archive.getEntry(name))){
                    check(Arrays.equals(stream.readAllBytes(),Files.readAllBytes(root.resolve("src").resolve(name))),name);
                }
        }
        Pack p=load(loader,live,zip);
        check(!pinned.unavailable(p).isEmpty(),"not pinned");
        pinned.begin(101);
        Room fresh=waiting(p,2);
        fresh.begin(101);
        check(pinned.game.board().size()==17&&fresh.game.board().size()==19,"room sizes");
        Files.writeString(live,"bad");loader.reload();
        check(loader.all().get("colorparty").hash().equals(p.hash()),"invalid reload");
        load(loader,live,old);
        check(fresh.pack==p&&pinned.pack==original,"rollback");
        System.out.println("PASS files, revision pin, invalid reload, rollback");
        invalid(p);
        check(Room.modes(p).size()==2,"mode count");
        for(var mode:Room.modes(p)){
            for(int n:List.of(1,2,3,4,5,6,7,8,16,128)){
                limits(p,mode,n);
                rounds(p,mode,n,false);
            }
            for(int n:List.of(3,5,7,8))rounds(p,mode,n,true);
            System.out.println("PASS "+mode.id()+" 14 games x 20 rounds");
        }
    }
}
