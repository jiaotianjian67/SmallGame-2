package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class MaterialsCheck {
    static final class Floor implements Effects {
        final Map<Pos,String> live=new HashMap<>();
        public void block(Pos p,String id){
            if(id.equals("minecraft:air"))live.remove(p);else live.put(p,id);
        }
        public void particle(Pos p){}
    }
    static void exercise(Pack pack,boolean external){
        var a=new UUID(1,1);var b=new UUID(2,2);
        for(var mode:Room.modes(pack))for(int seed=0;seed<4;seed++){
            var g=new Game(pack,List.of(a,b),0,seed,mode);
            var fx=new Floor();
            fx.live.putAll(g.board().cells());
            int checked=0,removed=0;
            for(long t=1;g.round()<=18&&t<12000;t++){
                int round=g.round();
                String target="minecraft:"+g.hotbarTarget();
                if(round!=checked){
                    checked=round;
                    var cells=g.board().cells();
                    assert cells.equals(fx.live)&&cells.containsValue(target)&&g.variants().containsAll(cells.values());
                    var field=g.fields(a).stream().filter(f->f.id().equals("target")).findFirst().orElseThrow();
                    assert field.icon().equals(target);
                    String suffix=target.endsWith("_wool")?"羊毛":target.endsWith("_concrete")?"混凝土":"陶瓦";
                    assert field.value().endsWith(suffix);
                    Set<String> types=new HashSet<>();
                    for(var id:cells.values())types.add(id.substring(id.lastIndexOf('_')+1));
                    assert types.equals(round<=5?Set.of("wool"):round<=10?Set.of("concrete"):
                        round<=15?Set.of("terracotta"):Set.of("wool","concrete","terracotta"));
                    if(round>=16)assert cells.values().stream().anyMatch(id->!target.equals(id)&&
                        id.substring(0,id.lastIndexOf('_')).equals(target.substring(0,target.lastIndexOf('_'))));
                    if(external)assert Collections.frequency(cells.values(),target)==(round>=16?16:48-4*((round-1)/2));
                }
                int before=fx.live.size();
                g.tick(t,Map.of(a,new Foot(.5,1,.5,true),b,new Foot(1.5,1,.5,true)),fx);
                if(fx.live.size()<before){
                    assert !fx.live.isEmpty()&&fx.live.values().stream().allMatch(target::equals);
                    removed++;
                }
            }
            assert checked==18&&(!external||removed==18);
        }
    }
    public static void main(String[] args)throws Exception{
        var d=CapabilitiesCheck.fixture();
        var arena=d.getAsJsonObject("arena");
        var stages=Schema.parse("""
            [{"from":1,"materials":["wool"]},{"from":6,"materials":["concrete"]},
             {"from":11,"materials":["terracotta"]},{"from":16,"materials":["wool","concrete","terracotta"]}]
            """).getAsJsonArray();
        arena.add("materialStages",stages);
        try{Schema.validate(d,"missing");throw new AssertionError();}catch(IllegalArgumentException expected){}
        d.getAsJsonObject("manifest").getAsJsonArray("requires").add("arena:material_stages");
        exercise(Schema.validate(d,"staged"),false);
        stages.get(1).getAsJsonObject().addProperty("from",1);
        try{Schema.validate(d,"order");throw new AssertionError();}catch(IllegalArgumentException expected){}
        stages.get(1).getAsJsonObject().addProperty("from",6);
        stages.get(1).getAsJsonObject().getAsJsonArray("materials").add("unknown");
        try{Schema.validate(d,"material");throw new AssertionError();}catch(IllegalArgumentException expected){}
        if(args.length>0){
            var packs=new Packs(Path.of(args[0]));packs.reload();
            var loaded=packs.all().values().stream().filter(p->p.data().getAsJsonObject("arena").has("materialStages")).toList();
            assert loaded.size()==1;
            exercise(loaded.getFirst(),true);
        }
        System.out.println("MaterialsCheck PASS");
    }
}
