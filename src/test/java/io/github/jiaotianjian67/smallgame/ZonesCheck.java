package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class ZonesCheck {
    static final UUID A=new UUID(0,1),B=new UUID(0,2);
    static JsonObject fixture() throws Exception {
        return Schema.parse("""
          {"manifest":{"format":1,"id":"zone_test","alias":"zone_test","name":"格区测试","version":"1.0.0",
            "mode":"测试","description":"公共接口验证","icon":"minecraft:stone","min":1,"max":16,
            "countdown":2,"grace":0,"level":"L1","requires":["core:1","room:large","arena:circle",
            "arena:inner_margin","rules:zones","effects:zone_projection","rules:survival_goal"],"optional":[],"depends":[]},
           "arena":{"shape":"circle","radius":6,"outerMargin":0,"innerMargin":1,"layers":1,"spacing":4,"palette":{"smooth_stone":"石面"}},
           "views":{"title":"测试","goal":"躲避","fields":[{"id":"target","label":"目标"},{"id":"phase","label":"阶段"},
            {"id":"reason","label":"原因","visible":"eliminated"},{"id":"alive","label":"人数"},{"id":"time","label":"时间"}],"buttons":[]},
           "rules":{"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
            "zones":{"heightTenths":8,"reason":"落点命中","stages":[
             {"from":0,"label":"慢","intervalTicks":12,"warningTicks":36,"percent":5,"patterns":["scatter"]},
             {"from":60,"label":"快","intervalTicks":12,"warningTicks":24,"percent":20,
              "patterns":["line","sweep","cross","rectangle","scatter"]}]},
            "end":{"type":"survivalGoal"},"tie":"none"}}
          """).getAsJsonObject();
    }
    static void reject(Consumer<JsonObject> mutate)throws Exception{
        var d=fixture();mutate.accept(d);
        try{Schema.validate(d,"x");throw new AssertionError("accepted invalid rule");}
        catch(IllegalArgumentException expected){assert !expected.getMessage().isBlank();}
    }
    static JsonObject stage(JsonObject data){
        return data.getAsJsonObject("rules").getAsJsonObject("zones").getAsJsonArray("stages").get(0).getAsJsonObject();
    }
    static class Probe implements Zones.Sink {
        List<Zones.Batch> active=List.of();
        Set<Pos> landed=Set.of();
        boolean visible=true,accept=true;
        int frames,clears;
        public boolean reserve(Zones.Batch b){assert b.cells().size()<=32;return accept;}
        public void frame(long t,List<Zones.Batch> batches,Set<Pos> hits){
            frames++;active=batches;landed=Set.copyOf(hits);
            assert active.size()<=8&&active.stream().mapToInt(b->b.cells().size()).sum()<=64;
            assert active.stream().filter(b->b.start()==t).count()<=1;
        }
        public boolean shown(UUID id,long start){return visible;}
        public void clear(){clears++;active=List.of();}
        Foot target(){
            var p=active.getFirst().cells().stream().filter(c->c.x()*c.x()+c.z()*c.z()<=25).findFirst().orElseThrow();
            return new Foot(p.x()+.5,1,p.z()+.5,true);
        }
    }
    static void largeStatic()throws Exception{
        var data=fixture();
        var arena=data.getAsJsonObject("arena");
        arena.remove("innerMargin");
        arena.remove("radius");
        data.getAsJsonObject("manifest").getAsJsonArray("requires").add("arena:radius_steps");
        var steps=com.google.gson.JsonParser.parseString("""
            [{"from":1,"radius":12},{"from":12,"radius":18},{"from":14,"radius":20}]
            """).getAsJsonArray();
        arena.add("radiusSteps",steps);
        var pack=Schema.validate(data,"wide");
        for(int n=12;n<=16;n++){
            var ids=java.util.stream.IntStream.range(0,n).mapToObj(i->new UUID(0,i)).toList();
            var game=new Game(pack,ids,0,1);
            ArenaGeometry.validate(game.board());
            assert game.board().radius()==(n<14?18:20);
            if(n>=14)assert game.board().cells().size()==1257;
        }
        arena.addProperty("innerMargin",1);
        try{Schema.validate(data,"inset");throw new AssertionError();}catch(IllegalArgumentException ok){}
        arena.remove("innerMargin");
        steps.get(2).getAsJsonObject().addProperty("radius",21);
        try{Schema.validate(data,"oversize");throw new AssertionError();}catch(IllegalArgumentException ok){}
    }
    public static void main(String[] args)throws Exception{
        largeStatic();
        var rain=new JsonObject();
        for(var key:List.of("manifest","arena","rules","views"))
            rain.add(key,Schema.parse(Files.readString(Path.of("gamepacks/blockrain/src",key+".json"))));
        var storm=Schema.validate(rain,"rain");
        for(int n:new int[]{2,16}){
            var ids=java.util.stream.IntStream.range(0,n).mapToObj(i->new UUID(0,i)).toList();
            var game=new Game(storm,ids,0,1);
            int[] totals=new int[5];
            var sink=new Probe(){
                public boolean reserve(Zones.Batch b){assert b.cells().size()<=56;return true;}
                public void frame(long t,List<Zones.Batch> batches,Set<Pos> hits){
                    assert batches.stream().mapToInt(b->b.cells().size()).sum()<=112;
                    if(t>=1800)totals[Math.min(4,(int)(t-1800)/600)]+=hits.size();
                }
            };
            game.project(sink);
            for(int i=1;i<4800;i++)game.tick(i,Map.of(),null);
            for(int i=1;i<4;i++)assert totals[i]>totals[i-1]:Arrays.toString(totals);
            assert totals[4]>3500:Arrays.toString(totals);
        }
        assert ArenaGeometry.count(51)==8173;
        assert ArenaGeometry.safeCount(48,17,19,6)==60;
        assert ArenaGeometry.safeCount(16,17,21,6)==25;
        assert ArenaGeometry.safeCount(16,17,23,6)==29;
        assert ArenaGeometry.safeCount(48,17,25,6)==104;
        reject(d->stage(d).addProperty("intervalTicks",5));
        reject(d->stage(d).addProperty("descentTicks",41));
        reject(d->stage(d).addProperty("descentTicks",36));
        reject(d->stage(d).addProperty("from",1));
        reject(d->stage(d).addProperty("unknown",1));
        reject(d->d.getAsJsonObject("rules").getAsJsonObject("end").addProperty("soloTicks",-1));
        reject(d->d.getAsJsonObject("manifest").getAsJsonArray("requires").remove(5));
        Path root=Path.of("build","zone_test");
        CapabilitiesCheck.write(Files.createDirectories(root.resolve("packs")).resolve("zone_test.zip"),fixture());
        var packs=new Packs(root);packs.reload();
        Pack pack=Objects.requireNonNull(packs.all().get("zone_test"),"fixture rejected");
        for(String type:List.of("raise","collapse")){
            var json=fixture();
            json.getAsJsonObject("manifest").getAsJsonArray("requires").add("rules:zone_terrain");
            json.getAsJsonObject("rules").getAsJsonObject("zones").addProperty("terrain",type);
            var root2=Files.createTempDirectory("terrain");
            CapabilitiesCheck.write(Files.createDirectories(root2.resolve("packs")).resolve("zone_test.zip"),json);
            var registry=new Packs(root2);
            var report=registry.reload();
            assert registry.all().size()==1:report;
            var match=new Game(registry.all().get("zone_test"),List.of(A),0,1);
            match.project(new Probe());
            var changed=new HashSet<Pos>();
            var sink=new Effects(){
                public void block(Pos p,String id){throw new AssertionError();}
                public void particle(Pos p){}
                public boolean terrain(Pos p,boolean raised){
                    assert raised==type.equals("raise");
                    assert changed.add(p);
                    return true;
                }
            };
            for(int i=1;i<600;i++){
                int before=changed.size();
                match.tick(i,Map.of(),sink);
                assert changed.size()-before<=16;
            }
            assert !changed.isEmpty()&&changed.size()<=match.board().cells().size();
            for(Pos p:changed)assert match.zones.height(p)==(type.equals("raise")?1:0);
        }
        var solo=new Game(pack,List.of(A),0,1);
        var probe=new Probe();
        solo.rebase(100);solo.project(probe);
        for(int i=1;i<2400;i++){
            solo.tick(100+i,Map.of(),null);
            if(i==24)assert probe.active.size()==3&&probe.active.getFirst().red(i);
            if(i==60)assert solo.fields(A).get(1).value().equals("快");
            assert !solo.done();
        }
        solo.tick(2500,Map.of(),null);
        assert solo.done()&&A.equals(solo.winner())&&probe.clears==1&&solo.score(A)==2400;
        solo.tick(2501,Map.of(),null);
        assert probe.frames==2401;
        assert !Zones.exposed(63.8,63,8)&&Zones.exposed(Math.nextDown(63.8),63,8)&&Zones.exposed(200,63,0);
        assert Zones.cell(-.001,0).x()==-1&&Zones.cell(0,0).x()==0;
        assert Pages.victory(pack).contains("120秒");
        var first=new Zones.Batch(0,20,10,Set.of(new Pos(0,0,0)));
        var other=Set.of(new Pos(1,0,0));
        assert !solo.zones.safe(List.of(first,new Zones.Batch(10,27,10,other)),0);
        assert solo.zones.safe(List.of(first,new Zones.Batch(12,28,10,other)),0);
        var parallel=new Game(pack,List.of(A,B),0,1);
        var simultaneous=new Probe();parallel.project(simultaneous);
        var mirror=new Game(pack,List.of(A,B),0,1);
        var independent=new Probe();mirror.project(independent);
        for(int i=1;i<84;i++){
            parallel.tick(i,Map.of(),null);
            mirror.tick(i,Map.of(),null);
            assert simultaneous.active.equals(independent.active);
        }
        var union=new HashSet<Pos>();
        assert simultaneous.active.stream().filter(b->b.due()==84).count()==2;
        for(var batch:simultaneous.active)if(batch.due()==84)union.addAll(batch.cells());
        parallel.tick(84,Map.of(),null);
        assert simultaneous.landed.equals(union)&&independent.landed.isEmpty();
        parallel.quit(B,85);parallel.tick(85,Map.of(),null);
        assert simultaneous.clears==1&&!independent.active.isEmpty();
        var duel=new Game(pack,List.of(A,B),0,2);
        var sink=new Probe();duel.project(sink);
        Foot f=sink.target();
        duel.tick(36,Map.of(A,f,B,f),null);
        assert duel.done()&&duel.winner()==null&&duel.reason(A).equals("落点命中")&&!duel.alive(B);
        var left=new Game(pack,List.of(A,B),0,2);
        left.quit(B,1);left.tick(1,Map.of(),null);
        assert left.done()&&left.winner().equals(A);
        var hidden=new Game(pack,List.of(A),0,2);
        var silent=new Probe();silent.accept=false;hidden.project(silent);
        hidden.tick(36,Map.of(A,f),null);
        assert hidden.alive(A)&&hidden.zones.skipped==2;
        var data=fixture();
        data.getAsJsonObject("rules").getAsJsonObject("end").addProperty("soloTicks",36);
        Pack shortGame=Schema.validate(data,"test");
        for(int i=0;i<4;i++){
            var g=new Game(shortGame,List.of(A),0,2);
            var p=new Probe();g.project(p);
            p.visible=i!=1;
            g.tick(37,Map.of(A,i==2?new Foot(f.x(),1.8,f.z(),false):i==3?new Foot(0,-4,0,false):f),null);
            assert g.done()&&g.score(A)==36&&(g.winner()!=null)==(i==1||i==2);
            if(i==3)assert g.reason(A).equals("跌出场地");
            var room=new Room(shortGame,1);room.game=g;
            assert MatchReport.create(room,A,37).result()==(g.winner()==null?MatchReport.Result.LOSS:MatchReport.Result.WIN);
        }
        var deadline=fixture();
        stage(deadline).addProperty("warningTicks",80);
        var list=deadline.getAsJsonObject("rules").getAsJsonObject("zones").getAsJsonArray("stages");
        list.remove(1);
        stage(deadline).addProperty("intervalTicks",80);
        var last=new Game(Schema.validate(deadline,"deadline"),List.of(A),0,2);
        var clock=new Probe();last.project(clock);
        for(int t=1;t<2400;t++)last.tick(t,Map.of(),null);
        assert !last.done()&&clock.active.getFirst().due()==2400;
        last.tick(2400,Map.of(A,clock.target()),null);
        assert last.done()&&last.winner()==null&&!last.alive(A);
        for(int i=0;i<50;i++){
            var room=new Room(pack,2);
            room.game=new Game(pack,List.of(A),0,i);
            var p=new Probe();room.game.project(p);
            assert room.finish()&&!room.finish()&&p.clears==1;
        }
        System.out.println("ZonesCheck PASS");
    }
}
