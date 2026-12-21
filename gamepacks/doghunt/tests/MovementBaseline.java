package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.Api.Pos;
import java.nio.file.Path;
import java.util.*;

/** rc.41 route choices only. Each iteration assumes the last intended tile was reached. */
final class MovementBaseline {
    interface Route { Pos next(Pos here,Set<Pos> busy,List<Pos> threats); }
    static long measure(Set<Pos> roads,List<Pos> threats,int count,java.util.function.Supplier<Route> factory) {
        var tiles=new ArrayList<>(roads);
        tiles.removeAll(threats);
        tiles.sort(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z));
        Collections.shuffle(tiles,new Random(135));
        int tracks=count==1?tiles.size():count;
        var agents=new ArrayList<>(tiles.subList(0,tracks));
        var recent=new ArrayList<Set<Pos>>();
        for(int i=0;i<tracks;i++)recent.add(new HashSet<>());
        var busy=new HashSet<>(threats);
        if(count>1)busy.addAll(agents);
        var paths=new Route[tracks];
        for(int i=0;i<tracks;i++)paths[i]=factory.get();
        int same=0,reverse=0;
        var previous=new ArrayList<>(agents);
        for(int step=0;step<128;step++){
            for(int i=0;i<tracks;i++){
                Pos here=agents.get(i);
                Pos next=paths[i].next(here,busy,threats);
                assert roads.contains(next) && (!busy.contains(next)||here.equals(next));
                if(step>=96){
                    recent.get(i).add(next);
                    if(here.equals(next))same++;
                    else if(next.equals(previous.get(i)))reverse++;
                }
                if(count>1){
                    busy.remove(here);
                    assert busy.add(next);
                }
                previous.set(i,here);
                agents.set(i,next);
            }
        }
        long shortLoops=recent.stream().filter(set->set.size()<=2).count();
        System.out.printf(Locale.ROOT,"players=%d simultaneous=%d tracks=%d last32 <=2tiles=%d turns=%d stays=%d samples=%d%n",
                threats.size(),count,tracks,shortLoops,reverse,same,tracks*32);
        return shortLoops;
    }

    static void measure(EnclosedLayout town,List<Pos> threats,int count){
        measure(town.roads,threats,count,()->(here,busy,players)->TargetRules.escape(town,here,busy,players));
    }

    static EnclosedLayout load(String[] args){
        if(!MovementBaseline.class.desiredAssertionStatus())throw new AssertionError();
        var packs=new Packs(Path.of("."));
        String report=packs.reload();
        var pack=packs.all().get("doghunt");
        assert pack!=null && pack.hash().equalsIgnoreCase(args[0]):report;
        var town=Schema.enclosure(pack.data().getAsJsonObject("arena"),pack.max());
        assert town.roads.size()==429;
        return town;
    }

    public static void main(String[] args){
        var town=load(args);
        measure(town,List.of(),1);
        measure(town,List.of(new Pos(0,0,0)),1);
        for(int n:List.of(1,2,16)){
            var players=new ArrayList<Pos>();
            for(int i=0;i<n;i++)players.add(town.spawns.get(16*i/n));
            measure(town,players,4*n);
        }
    }
}
