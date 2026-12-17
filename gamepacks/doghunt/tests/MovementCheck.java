package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.Api.Pos;
import java.util.*;

/** Discrete route decisions only. Treat occupied destinations as a wait. */
final class MovementCheck {
    static long check(Set<Pos> roads,List<Pos> players,int count){
        var seeds=new Random(135);
        return MovementBaseline.measure(roads,players,count,()->{
            var path=new TargetRules.Walk(seeds.nextLong());
            return (here,busy,threats)->{
                var next=path.choose(roads,here,busy,threats,null);
                assert roads.contains(next);
                assert Math.abs(next.x()-here.x())+Math.abs(next.z()-here.z())<=1;
                return busy.contains(next)?here:next;
            };
        });
    }

    static void dodge(){
        var seeds=new Random(135);
        int hits=0;
        for(int i=0;i<10000;i++){
            var path=new TargetRules.Walk(seeds.nextLong());
            assert !path.dodge(9,false) && path.nextRoll==0;
            boolean hit=path.dodge(10,true);
            if(hit)hits++;
            assert path.nextRoll==50 && path.boost==(hit?15:0);
            for(int t=11;t<50;t++)assert !path.dodge(t,true) && path.nextRoll==50;
            path.dodge(50,true);
            assert path.nextRoll==90;
        }
        System.out.println("dodge="+hits+"/10000 cooldown=40 boost=5");
        assert hits>2300 && hits<2700;
    }

    public static void main(String[] args){
        var town=MovementBaseline.load(args);
        dodge();
        var center=new Pos(0,0,0);
        var east=new Pos(1,0,0);
        var path=new TargetRules.Walk(135);
        assert path.choose(town.roads,center,Set.of(),List.of(),east).equals(east);
        path.blocked=east;
        assert !path.choose(town.roads,center,Set.of(),List.of(),east).equals(east);
        assert path.blocked==null;
        var west=new Pos(-1,0,0);
        var corridor=Set.of(west,center,east);
        assert path.choose(corridor,center,Set.of(),List.of(east),null).equals(west);
        var a=new TargetRules.Walk(1);
        var b=new TargetRules.Walk(2);
        a.dodge(10,true);
        assert b.nextRoll==0;
        b.dodge(12,true);
        assert a.nextRoll==50 && b.nextRoll==52;
        assert check(town.roads,List.of(),1)==0;
        long close=check(town.roads,List.of(center),1);
        for(int n:List.of(1,2,16)){
            var players=new ArrayList<Pos>();
            for(int i=0;i<n;i++)players.add(town.spawns.get(16*i/n));
            long loops=check(town.roads,players,4*n);
            assert loops==0;
        }
        System.out.print("wide ");
        long wide=check(town.wide,List.of(),1);
        assert close==0 && wide==0;
    }
}
