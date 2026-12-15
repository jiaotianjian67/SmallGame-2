package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class FootCheck {
    private static final UUID A=new UUID(0,1),B=new UUID(0,2);
    private static final class Trace implements Effects {
        final List<Pos> erased=new ArrayList<>(),sounds=new ArrayList<>();
        public void block(Pos p,String id){assert id.equals("minecraft:air");erased.add(p);}
        public void particle(Pos p){}
        public void sound(Pos p,String id){sounds.add(p);}
    }
    private static void check(Pack pack,int delay,Foot foot,Pos... expected){
        var game=new Game(pack,List.of(A,B),0,1);
        var trace=new Trace();
        var feet=Map.of(A,foot,B,foot);
        for(int t=1;t<=50;t++){
            game.tick(t,feet,trace);
            assert trace.erased.size()==Math.min(expected.length,t/(delay+1)):trace.erased;
        }
        assert trace.erased.equals(List.of(expected)):trace.erased;
        if(game.board().radius()>0)assert trace.sounds.equals(trace.erased):trace.sounds;
    }
    private static Pos cell(int x,int z){return new Pos(x,0,z);}
    public static void main(String[] args)throws Exception{
        var loader=new Packs(Path.of("build"));
        loader.reload();
        Pack square=loader.all().get("tntrun"),circle=ArenaGeometryCheck.sample(16,4);
        for(Pack pack:List.of(square,circle)){
            int delay=pack==square?8:4;
            check(pack,delay,new Foot(.9,1,.5,true),cell(0,0),cell(1,0));
            check(pack,delay,new Foot(-.9,1,.5,true),cell(-1,0),cell(-2,0));
            check(pack,delay,new Foot(0,1,0,true),cell(0,0),cell(-1,-1),cell(-1,0),cell(0,-1));
            check(pack,delay,new Foot(.95,1,.8,true),cell(0,0),cell(1,0),cell(0,1),cell(1,1));
            check(pack,delay,new Foot(.9,1,.5,true,.8,1,.4,.6),cell(0,0));
            check(pack,delay,new Foot(.5,1,.5,true),cell(0,0));
            check(pack,delay,new Foot(.9,1,.5,false));
            check(pack,delay,new Foot(.9,.9,.5,true));
            check(pack,delay,new Foot(512.5,1,.5,true));
            var game=new Game(pack,List.of(A,B),0,1);
            var trace=new Trace();
            game.tick(1,Map.of(A,new Foot(.5,1,.5,true),B,new Foot(.5,1,.5,true)),trace);
            var pushed=Map.of(A,new Foot(1.95456,1,.5,true),B,new Foot(-.95456,1,.5,true));
            for(int t=2;t<=50;t++)game.tick(t,pushed,trace);
            assert trace.erased.size()==5&&new HashSet<>(trace.erased).equals(
                    Set.of(cell(0,0),cell(1,0),cell(2,0),cell(-1,0),cell(-2,0))):trace.erased;
            if(pack==circle)assert trace.sounds.size()==5;
        }
        check(circle,4,new Foot(16.5,1,1.1,true),cell(16,0));
        check(circle,4,new Foot(16.5,1,1.5,true));
        check(circle,4,new Foot(.5,-5,.5,true),new Pos(0,-6,0));
        System.out.println("FootCheck PASS square/circle, edge, corner, overlap, shared delay, push, air, layer and room bounds");
    }
}
