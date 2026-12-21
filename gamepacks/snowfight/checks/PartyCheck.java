package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

// 校验指定候选原件，测试目录与实服完全隔离。
public final class PartyCheck {
    static Foot at(Pos p,FieldPickups.Drop drop){
        return new Foot(p.x()+.5,drop.floor(),p.z()+.5,true);
    }
    static void verifyDrops(Pack pack){
        var items=new TreeSet<String>();
        var modes=Room.modes(pack);
        for(int n=2;n<=16;n++){
            var ids=new ArrayList<UUID>();
            for(int i=1;i<=n;i++)ids.add(new UUID(0,i));
            int cap=Math.clamp(1+(n+3)/4,2,5);
            var g=new Game(pack,ids,0,123+n,modes.get(1));
            var c=g.cover();
            var pool=g.pickups;
            pool.advance(c,99);
            check(pool.drops.isEmpty(),"too early");
            for(int tick=100;tick<2400;tick+=300){
                pool.advance(c,tick);
                check(pool.drops.size()==cap,"capacity "+n);
                var p=pool.drops.keySet().iterator().next();
                var drop=pool.drops.get(p);
                items.add(drop.kind());
                check(c.ice(p)==0&&c.layers(p)>0,"bad spot");
                var foot=at(p,drop);
                check(pool.take(HOST,foot)&&!pool.take(ids.get(1),foot),"double claim");
                check(pool.item(HOST).equals(drop.kind()),"held");
                var next=pool.drops.keySet().iterator().next();
                check(!pool.take(HOST,at(next,pool.drops.get(next))),"overwrite");
                pool.use(HOST,tick);
                check(pool.item(HOST).isEmpty(),"consumption");
                check(pool.scale(HOST,tick+59)==(drop.kind().equals("guard")?.2:1)
                      &&pool.scale(HOST,tick+60)==1,"shield");
                while(c.layers(next)>0)check(c.harvest(next,x->{}),"hole");
                pool.advance(c,tick+1);
                check(!pool.drops.containsKey(next),"floating pickup");
                pool.advance(c,tick+299);
                check(pool.drops.size()<=cap-2,"early refill");
            }
            pool.clear();
            check(pool.drops.isEmpty()&&pool.item(HOST).isEmpty(),"cleanup");
        }
        check(items.equals(Set.of("guard","impact","double_jump")),"pool");
    }
    public static void main(String[] args)throws Exception{
        check(args.length==2 && Set.of("accept","reject").contains(args[0]),"accept|reject <zip>");
        boolean enabled=args[0].equals("accept");
        var zip=Path.of(args[1]);
        var next=Files.readAllBytes(zip);
        try(var archive=new java.util.zip.ZipFile(zip.toFile())){
            check(archive.size()==4,"count");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                try(var in=archive.getInputStream(archive.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                        .replace("\r\n","\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)),name+" source mismatch");
                }
            }
        }
        var old=Files.readAllBytes(Path.of("releases/1.3.0/candidate-02/snowfight.zip"));
        check(Files.readString(zip.resolveSibling("SHA256SUMS.txt")).strip()
            .equalsIgnoreCase(digest(next)+"  snowfight.zip"),"checksum");
        var root=Files.createTempDirectory(Path.of("checks/build"),"party-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var loader=new Packs(root);
            var pinned=reserve(load(loader,file,old,digest(old)),1);
            var p=load(loader,file,next,enabled?digest(next):digest(old));
            var cold=new Packs(root);
            String status=cold.reload();
            if(!enabled){
                check(cold.all().isEmpty() && status.contains("缺少必需能力"),status);
                System.out.println("PASS hot fallback and cold refusal: "+status);
                return;
            }
            check(cold.all().get("snowfight").hash().equals(digest(next)),status);
            check(p.version().equals("1.4.0") && !pinned.unavailable(p).isEmpty(),"revision");
            LastAliveCheck.scenarios(p,true);
            verifyDrops(p);
            var other=new UUID(0,2);
            for(String mode:List.of("classic","party")){
                var room=reserve(p,2);
                check(room.modes.size()==2 && room.selectedMode().id().equals("classic"),"default mode");
                room.selectMode(HOST,"party");
                room.selectMode(HOST,mode);
                room.add(other,"P2",p);
                room.ready(HOST,true,0);
                room.ready(other,true,0);
                room.begin(100);
                check((room.game.pickups!=null)==mode.equals("party"),"classic isolation");
                check(room.selectedMode().id().equals(mode),"selection");
                check(room.game.deadline()==2500 && room.game.board().radius()==36,"time/radius");
                check(room.isTool(HOST,0)&&room.belt(HOST).total()==8 && room.belt(HOST).count(1)==8,"kit");
                room.game.tick(101,Map.of(other,new Foot(0,-8,0,false)),null);
                check(room.game.done() && HOST.equals(room.game.winner()),"duel "+mode);
            }
            var restored=load(loader,file,old,digest(old));
            check(pinned.unavailable(restored).isEmpty(),"rollback");
            System.out.println("PASS both modes, tools, end, restore "+digest(next));
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
