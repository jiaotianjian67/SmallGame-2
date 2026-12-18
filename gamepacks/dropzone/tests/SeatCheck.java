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
            assert p.points==1 && p.failures==1 && p.hits==2;
            assert p.lives==switch(mode.id()){case "classic"->2; case "one"->0; default->-1;};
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
    public static void main(String[] args)throws Exception {
        if(!SeatCheck.class.desiredAssertionStatus()) throw new AssertionError("-ea");
        var root=Files.createTempDirectory(Path.of(args[0]),"check-");
        PackCheck.copy(Path.of(args[1]),Files.createDirectory(root.resolve("packs")));
        var loader=new Packs(root);
        String report=loader.reload();
        var pack=loader.all().get("dropzone");
        assert pack!=null:report;
        for(var mode:Room.modes(pack)){
            for(int n=1;n<=16;n++) for(int fail=0;fail<3;fail++) check(pack,mode,n,fail);
            tie(pack,mode);
        }
        System.out.println("PASS 144 seat/penalty cases + 3 ties");
    }
}
