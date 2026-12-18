package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class ArenaGeometryCheck {
    static void require(boolean ok,String label) {
        if(!ok)throw new AssertionError(label);
    }
    static final class Trace implements Effects {
        int sounds,erased;
        public void block(Pos p,String id){if(id.equals("minecraft:air"))erased++;}
        public void particle(Pos p){}
        public void sound(Pos p,String id){
            require(p.equals(new Pos(0,0,0))&&id.equals("minecraft:entity.tnt.primed"),"sound origin");
            sounds++;
        }
    }
    static Pack sample(int radius,int cap) throws Exception {
        return Schema.validate(Schema.parse("""
            {"manifest":{"format":1,"level":"L1","requires":["core:1","arena:circle","effects:step_sound","arena:underlay"],
              "optional":[],"depends":[],"id":"demo","alias":"demo","name":"demo","mode":"solo","version":"1.0.0",
              "icon":"minecraft:sand","description":"test","min":2,"max":8,"countdown":5,"grace":0},
             "views":{"title":"test","goal":"test","buttons":[],
               "fields":[{"id":"target","label":"target"},{"id":"time","label":"time"},{"id":"alive","label":"alive"}]},
             "arena":{"shape":"circle","radius":%d,"maxLayers":%d,"layers":%s,"spacing":6,
                      "underlay":"tnt","palette":{"sand":"sand","gravel":"gravel"}},
             "rules":{"end":{"type":"survival","timeout":100},"tie":"none","variables":{},"events":[
               {"on":"step","when":"unscheduled","actions":[{"op":"erase","delay":4},{"op":"sound","sound":"minecraft:entity.tnt.primed"}]},
               {"on":"fall","actions":[{"op":"eliminate"}]}
             ]}}
            """.formatted(radius,cap,cap==20?"20":"\"players * 2\"")).getAsJsonObject(),"demo");
    }
    public static void main(String[] args) throws Exception {
        for(String type:List.of("square","diamond","circle","octagon"))for(int s=19;s<=25;s+=2){
            var mask=new FloorMask(type,s,1234);
            var palette=List.of("a","b","c","d","e","f");
            var rng=new Random(7);
            var common=new HashSet<Pos>();
            for(int round=0;round<20;round++){
                var base=RoundLayouts.build(s,palette,"rings","a",false,rng);
                var map=mask.apply(base,palette,"a",17,1,20,List.of(new Foot(.5,1,.5,true)));
                var b=new Board(s,1,4,map,"",0,0,0,List.of(),0,false,type);
                ArenaGeometry.validate(b);
                for(int n=1;n<=16;n++)for(int k=0;k<n;k++)assert map.containsKey(ArenaGeometry.spawn(b,k,n));
                if(round==0)for(int n:new int[]{17,64,128}){
                    var starts=new HashSet<Pos>();
                    for(int i=0;i<n;i++){
                        var cell=ArenaGeometry.spawn(b,i,n);
                        assert map.containsKey(cell)&&starts.add(cell);
                    }
                }
                assert new HashSet<>(map.values()).size()==palette.size();
                assert Collections.frequency(map.values(),"a")==mask.groups.size();
                var safe=new HashSet<Pos>();
                for(var p:map.keySet())if(map.get(p).equals("a"))safe.add(p);
                for(var p:map.keySet())assert safe.stream().anyMatch(q->{
                    int x=p.x()-q.x(),z=p.z()-q.z();return x*x+z*z<=13;
                });
                var supported=new HashSet<Pos>();
                for(var p:safe)for(int x=0;x<=1;x++)for(int z=0;z<=1;z++)
                    supported.add(new Pos(p.x()-x,0,p.z()-z));
                if(round==0)common.addAll(supported);else common.retainAll(supported);
            }
            assert common.isEmpty():type+s+common;
        }
        require(ArenaGeometry.count(16)==797,"circle count");
        List<UUID> players=new ArrayList<>();
        for(int i=0;i<8;i++)players.add(new UUID(0,i));
        for(int radius=4;radius<=16;radius++) {
            Board b=new Game(sample(radius,2),players,5,23).board();
            ArenaGeometry.validate(b);
            require(b.radius()==radius && b.outerMargin()==3 && b.layers()==2,"bounds");
            require(b.cells().keySet().stream().allMatch(p->ArenaGeometry.contains(b,p)),"tiles");
            require(b.cells().containsKey(new Pos(radius,0,0))&&!b.cells().containsKey(new Pos(radius,0,1)),"edge");
            require(ArenaGeometry.inside(b,.5+radius+3,.5)&&!ArenaGeometry.inside(b,.5+radius+3.01,.5),"margin");
            for(int n=2;n<=8;n++) {
                var seen=new HashSet<Pos>();
                for(int i=0;i<n;i++){
                    Pos spawn=ArenaGeometry.spawn(b,i,n);
                    require(b.cells().containsKey(spawn)&&seen.add(spawn),"safe spawn");
                }
            }
        }
        Game game=new Game(sample(16,20),players,10,42);
        Board board=game.board();
        require(board.cells().size()==15940 && board.layers()==20 && board.underlay().equals("tnt"),"maximum");
        require(board.cells().containsKey(new Pos(0,-114,0)),"lowest");
        game.rebase(300);
        require(game.deadline()==400 && game.score(players.getFirst())==0,"clock");
        Trace trace=new Trace();
        var step=new Foot(.5,1,.5,true);
        var feet=Map.of(players.get(0),step,players.get(1),step);
        for(long t=301;t<=305;t++)game.tick(t,feet,trace);
        require(trace.sounds==1 && trace.erased==1,"deduplicated sound and erase");
        game.tick(306,Map.of(players.getFirst(),new Foot(.5,-117,.5,false)),trace);
        require(!game.alive(players.getFirst())&&game.score(players.getFirst())==6,"fall");
        System.out.println("ArenaGeometryCheck PASS radii 4..16, spawns 2..8, 797 x 20, rebase, sound, fall");
    }
}
