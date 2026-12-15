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
