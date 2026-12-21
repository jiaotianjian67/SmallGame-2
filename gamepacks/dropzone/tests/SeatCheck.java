package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class SeatCheck {
    static class Paint implements Effects {
        final Map<Pos,String> marks=new HashMap<>();
        public void block(Pos p,String material){
            assert !material.equals("minecraft:blue_wool");
            assert marks.putIfAbsent(p,material)==null;
        }
        public void particle(Pos p){}
    }

    static void check(Pack pack,Room.Mode mode,int n,int fail) {
        var ids=new ArrayList<UUID>();
        for(int i=0;i<n;i++) ids.add(new UUID(0,i+1));
        var g=new Game(pack,ids,0,1,mode);
        var l=g.landing;
        var fx=new Paint();
        var feet=new LinkedHashMap<UUID,Foot>();
        for(int i=n-1;i>=0;i--){
            var p=l.spawn(i);
            feet.put(ids.get(i),new Foot(p.x()+.5,41,p.z()+.5,true));
        }
        l.resets.clear();
        for(var id:ids) l.turn(id,l.player(id).side.ordinal());
        g.tick(1,feet,fx);
        assert l.resets.isEmpty();
        feet.replaceAll((id,f)->new Foot(f.x(),41.42,f.z(),false));
        g.tick(2,feet,fx);
        feet.replaceAll((id,f)->new Foot(f.x(),41,f.z(),true));
        g.tick(3,feet,fx);
        assert l.resets.isEmpty();
        for(var id:ids){
            var p=l.player(id);
            assert p.due==100 && p.attempt==1 && !p.air && p.failures==0;
            l.turn(id,(p.side.ordinal()+1)%4);
        }
        int tick=3;
        for(int round=0;round<3;round++){
            for(int i=0;i<n;i++){
                int cell=round<2?i+round*16:fail==0?i:(i+1)%n;
                double x=round==2 && fail==2?-6.5:cell%8-3.5;
                feet.put(ids.get(i),new Foot(x,15,cell/8+.5,false));
            }
            g.tick(++tick,feet,fx);
            assert l.resets.isEmpty();
            feet.replaceAll((id,f)->new Foot(f.x(),1,f.z(),true));
            g.tick(++tick,feet,fx);
            l.resets.clear();
        }
        assert fx.marks.size()==n*2 && new HashSet<>(fx.marks.values()).size()==n;
        for(int i=0;i<n;i++){
            var p=l.player(ids.get(i));
            assert !g.done() && g.alive(ids.get(i));
            assert p.points==1 && p.failures==1 && p.hits==2;
            assert p.lives==switch(mode.id()){case "classic"->3; case "one"->1; default->-1;};
            assert fx.marks.get(new Pos(i%8-4,0,i/8)).equals(l.seatSeals.get(i));
            assert fx.marks.get(new Pos(i%8-4,0,i/8+2)).equals(l.seatSeals.get(i));
        }
    }

    static void tie(Pack pack,Room.Mode mode){
        var ids=List.of(new UUID(0,1),new UUID(0,2),new UUID(0,3));
        var g=new Game(pack,ids,0,1,mode);
        var fx=new Paint();
        var feet=new LinkedHashMap<UUID,Foot>();
        for(int i=2;i>=0;i--) feet.put(ids.get(i),new Foot(i==0?.7:i==1?.4:.6,2,.5,false));
        g.tick(1,feet,fx);
        feet.replaceAll((id,f)->new Foot(f.x(),1,.5,true));
        g.tick(2,feet,fx);
        assert fx.marks.size()==1 && fx.marks.get(new Pos(0,0,0)).equals(g.landing.seatSeals.get(1));
        assert g.landing.player(ids.getFirst()).retries==1;
        assert g.landing.player(ids.get(1)).points==1 && g.landing.player(ids.get(2)).points==1;
    }
    // #175 对照旧包。第一跳封住 (0,0)，第二跳中心已进蓝格，脚边仍压到 (0,0)。
    static void mixed(Pack pack,Room.Mode mode,boolean legacy){
        var id=new UUID(0,1);
        var g=new Game(pack,List.of(id),0,1,mode);
        var fx=new Paint();
        var p=g.landing.player(id);
        int lives=p.lives,tick=0;
        for(double x:new double[]{.5,1.1}){
            g.tick(++tick,Map.of(id,new Foot(x,2,.5,false)),fx);
            g.tick(++tick,Map.of(id,new Foot(x,1,.5,true)),fx);
        }
        assert !g.done() && p.lives==lives;
        assert p.points==(legacy?0:2) && p.failures==(legacy?1:0);
        assert fx.marks.size()==(legacy?1:2) && fx.marks.containsKey(new Pos(0,0,0));
        assert fx.marks.containsKey(new Pos(1,0,0))==!legacy;
    }

    static void fast(Pack pack,Room.Mode mode){
        var id=new UUID(0,1);
        var g=new Game(pack,List.of(id),0,1,mode);
        var fx=new Paint();
        var p=g.landing.player(id);
        int lives=p.lives;
        int tick=0;
        for(double x:new double[]{.5,1.5,.5,-6.5,2.5}){
            g.tick(++tick,Map.of(id,new Foot(x,2,.5,false)),fx);
            g.tick(++tick,Map.of(id,new Foot(x,-3,.5,false)),fx);
            assert !g.done() && p.lives==lives;
        }
        assert p.hits==3 && p.failures==2 && p.points==1 && fx.marks.size()==3;
        for(int t=0;t<100;t++) g.tick(++tick,Map.of(id,new Foot(.5,41,-5.5,true)),fx);
        assert p.lives==(lives<0?-1:lives-1) && p.points==(lives<0?0:1);
        assert g.done()==mode.id().equals("one");
    }

    static void missed(Pack pack,Room.Mode mode){
        var id=new UUID(0,1);
        var g=new Game(pack,List.of(id),0,1,mode);
        var fx=new Paint();
        var p=g.landing.player(id);
        int lives=p.lives;
        g.tick(1,Map.of(id,new Foot(.5,2,.5,false)),fx);
        g.tick(2,Map.of(id,new Foot(0,-200,0,false)),fx);
        assert p.failures==1 && p.lives==(lives<0?-1:lives-1);
        assert g.done()==mode.id().equals("one");
    }

    static void floor(Pack pack,Room.Mode mode){
        UUID id=new UUID(1,1);
        var game=new Game(pack,List.of(id),0,1,mode);
        var fx=new Paint();
        game.tick(1,Map.of(id,new Foot(-6.5,15,.5,false)),fx);
        game.tick(2,Map.of(id,new Foot(-6.5,1,.5,true)),fx);
        var p=game.landing.player(id);
        assert p.points==0 && p.failures==1 && fx.marks.isEmpty();
    }

    public static void main(String[] args)throws Exception {
        if(!SeatCheck.class.desiredAssertionStatus()) throw new AssertionError("-ea");
        var root=Files.createTempDirectory(Path.of(args[0]),"check-");
        var dir=Files.createDirectory(root.resolve("packs"));
        if(args.length>2){
            try(var files=Files.newDirectoryStream(Path.of(args[2]),"*.zip")){
                for(var file:files) PackCheck.copy(file,dir);
            }
        }
        var loader=new Packs(root);
        String report=loader.reload();
        var before=new HashMap<>(loader.all());
        var file=dir.resolve("dropzone.zip");
        if(args.length>2){
            assert before.size()==10 && before.get("dropzone").version().equals("1.0.0"):report;
            Files.delete(file);
        }
        PackCheck.copy(Path.of(args[1]),dir);
        report=loader.reload();
        if(args.length==4 && args[3].equals("reject")){
            assert report.contains("缺少必需能力") && loader.all().equals(before):report;
            System.out.println("PASS unsupported core kept all 10 originals");
            return;
        }
        var pack=loader.all().get("dropzone");
        assert pack!=null && pack.version().equals("1.0.1") && Room.modes(pack).size()==3:report;
        for(var mode:Room.modes(pack)){
            for(int n=1;n<=16;n++) for(int fail=0;fail<3;fail++) check(pack,mode,n,fail);
            mixed(pack,mode,true); tie(pack,mode); floor(pack,mode); fast(pack,mode); missed(pack,mode);
            PackCheck.timeout(pack,mode);
            PackCheck.progress(pack,mode);
            for(int n=1;n<=16;n++){
                PackCheck.pool(pack,mode,n);
                PackCheck.sides(pack,mode,n);
            }
        }
        if(args.length>2){
            assert loader.all().size()==10;
            before.forEach((key,value)->{
                if(!key.equals("dropzone")) assert loader.all().get(key).hash().equals(value.hash());
            });
            Files.writeString(file,"broken");
            loader.reload();
            assert loader.all().get("dropzone").hash().equals(pack.hash());
            Files.delete(file);
            PackCheck.copy(Path.of(args[2]).resolve("dropzone.zip"),dir);
            loader.reload();
            assert loader.all().equals(before);
            System.out.println("PASS 10 packs, upgrade, bad update and rollback");
        }
        System.out.println("PASS 48 pools, 192 deck turns, progress, 144 seat/penalty cases + 3 ties + 3 zero floors + fast crossings, misses and timeouts");
    }
}
