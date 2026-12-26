package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import com.google.gson.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

public final class SupplyCheck {
    static JsonObject spec(){
        return JsonParser.parseString("""
            {"shared":true,"initial":[{"id":"apple","count":2}],
             "phases":[{"from":0,"interval":100,"weights":[60,25,12,3,0]},
                       {"from":160,"interval":30,"weights":[35,28,22,12,3]}],
             "pool":[
                {"id":"stone","category":"build","tier":0,"weight":1,"min":8,"max":16},
                {"id":"bread","category":"food","tier":1,"weight":2,"min":1,"max":5},
                {"id":"poppy","category":"fun","tier":2,"weight":1,"min":1,"max":1},
                {"id":"iron_helmet","category":"armor","tier":3,"weight":1,"min":1,"max":1},
                {"id":"shield","category":"armor","tier":4,"weight":1,"min":1,"max":1}]}
            """).getAsJsonObject();
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("supply-check");
        var packs=new Packs(root);packs.reload();
        var path=root.resolve("packs/supply.zip");
        var spec=spec();
        var single=spec.deepCopy();
        single.add("initial",new JsonArray());
        for(var raw:single.getAsJsonArray("pool")){
            var entry=raw.getAsJsonObject();
            entry.addProperty("min",1);
            entry.addProperty("max",1);
        }
        var singlePlan=new SupplyPlan(single,null,"solo",Set.of("solo"));
        assert singlePlan.initial.isEmpty();
        var singleDeck=singlePlan.new Deck(42);
        int forced=0;
        for(int i=0;i<5000;i++){
            var previous=singleDeck.history.stream().limit(2).toList();
            boolean force=previous.size()==2&&previous.stream().noneMatch(e->e.category().equals("build"));
            var award=singleDeck.draw(i*100L);
            assert award.stack().count()==1;
            if(force){
                assert award.stack().key().equals("stone");
                forced++;
            }
        }
        assert forced>0;
        for(boolean shared:List.of(false,true)){
            var eventSpec=single.deepCopy();
            eventSpec.addProperty("shared",shared);
            eventSpec.addProperty("eventInterval",300);
            eventSpec.getAsJsonArray("phases").remove(1);
            var eventPlan=new SupplyPlan(eventSpec,null,"solo",Set.of());
            var roster=java.util.stream.Stream.generate(UUID::randomUUID).limit(16).toList();
            var events=new SupplyClock(eventPlan,roster,1234);
            var seen=new ArrayList<SupplyClock.Event>();
            var round=new ArrayList<String>();
            var previews=new HashMap<UUID,Integer>();
            var receiver=new SupplyClock.Sink(){
                public void issue(UUID id,List<MatchStorage.Stack> groups,int tier){
                    assert groups.size()==1&&groups.getFirst().count()==1;
                    if(!round.isEmpty()||previews.containsKey(id))assert previews.isEmpty()||previews.get(id)==tier;
                    round.add(groups.getFirst().key());
                }
                public void preview(UUID id,int tier,long due){previews.put(id,tier);}
                public void event(SupplyClock.Event event,long tick){
                    assert tick==(seen.size()+1)*300L&&(seen.isEmpty()||event!=seen.getLast());
                    seen.add(event);
                }
            };
            var online=Set.copyOf(roster);
            for(int tick=0;tick<=30000;tick++){
                round.clear();
                events.tick(tick,online,receiver);
                events.tick(tick,online,receiver);
                assert round.size()==(tick%100==0?16:0);
                if(tick>0&&tick%300==0){
                    if(seen.getLast()==SupplyClock.Event.BUILD)assert round.stream().allMatch("stone"::equals);
                    if(shared||seen.getLast()==SupplyClock.Event.SAME)assert new HashSet<>(round).size()==1;
                }
            }
            assert seen.size()==100&&new HashSet<>(seen).size()==(shared?2:3);
            assert !events.advance(30010,72000);
        }
        var mixed=single.deepCopy();
        mixed.getAsJsonArray("pool").get(1).getAsJsonObject().addProperty("max",2);
        try{new SupplyPlan(mixed,null,"solo",Set.of("solo"));throw new AssertionError("mixed");}
        catch(IllegalArgumentException expected){assert expected.getMessage().contains("≥12");}
        var items="0,".repeat(149)+"0";
        assert Schema.parse("{\"supply\":{\"pool\":["+items+"]}}").isJsonObject();
        try{Schema.parse("["+items+"]");throw new AssertionError();}catch(IllegalArgumentException expected){}
        try{Schema.parse("{\"supply\":{\"pool\":["+items+",0]}}");throw new AssertionError();}catch(IllegalArgumentException expected){}
        IslandPackCheck.write(path,IslandPackCheck.arena(),spec);
        String result=packs.reload();
        assert packs.all().size()==1:result;
        var pack=packs.all().values().iterator().next();
        var ids=new ArrayList<UUID>();
        for(int i=0;i<16;i++)ids.add(UUID.randomUUID());
        var game=new Game(pack,ids,0,123);
        assert ArenaGeometry.inside(game.board(),game.board().islandBoundary()+.5,.5);
        assert !ArenaGeometry.inside(game.board(),game.board().islandBoundary()+.6,.5);
        var plan=game.supply;
        var clock=new SupplyClock(plan,ids,123);
        var online=new LinkedHashSet<>(ids);
        var prizes=new HashMap<UUID,List<Stack>>();
        var previews=new HashMap<UUID,Integer>();
        var sink=new SupplyClock.Sink(){
            public void issue(UUID id,List<Stack> items,int tier){
                if(tier>=0&&previews.containsKey(id))assert previews.remove(id)==tier;
                prizes.computeIfAbsent(id,x->new ArrayList<>()).addAll(items);
            }
            public void preview(UUID id,int tier,long due){previews.put(id,tier);}
        };
        for(int tick=0;tick<=5000;tick++){
            if(tick==99){online.remove(ids.getLast());previews.remove(ids.getLast());}
            if(tick==101)online.add(ids.getLast());
            clock.tick(tick,online,sink);clock.tick(tick,online,sink);
            if(tick==160)assert clock.due==200;
        }
        var seq=prizes.get(ids.getFirst());
        assert seq.size()==164:seq.size();
        for(var id:ids.subList(0,15))assert prizes.get(id).equals(seq);
        var missed=new ArrayList<>(seq);missed.remove(2);
        assert prizes.get(ids.getLast()).equals(missed);
        var colored=spec.deepCopy();
        var slots=new JsonArray();
        for(int i=0;i<16;i++)slots.add(i==15?"blue_concrete":"red_concrete");
        var group=colored.getAsJsonArray("initial").get(0).getAsJsonObject();
        group.remove("id");group.add("bySeat",slots);group.addProperty("count",16);
        var mode=new JsonObject();mode.addProperty("buildReduction",4);
        var fast=new SupplyPlan(colored,mode,"",Set.of());
        assert fast.initial(15).equals(List.of(new Stack("blue_concrete",16)));
        assert fast.initial(0).equals(List.of(new Stack("red_concrete",16)));
        var speed=fast.new Deck(45);
        for(int i=0;i<1000;i++)assert speed.draw(i).stack().count()<=12;
        var deck=plan.new Deck(42);
        var history=new ArrayList<String>();
        for(int t=0;t<10000;t++){
            var s=deck.draw(t).stack();String key=s.key();
            if(t>0)assert !key.equals(history.getLast());
            if(t>=2&&!history.subList(t-2,t).contains("stone"))assert key.equals("stone")&&s.count()>=12;
            int cooldown=switch(key){case "shield"->6;case "iron_helmet"->2;case "poppy"->3;default->0;};
            assert !history.subList(Math.max(0,t-cooldown),t).contains(key);
            history.add(key);
        }
        var test=new MatchStorage(Map.of("stone",new MatchStorage.Item(64,0),"bucket",new MatchStorage.Item(1,0),
            "water_bucket",new MatchStorage.Item(1,0)),new MatchStorage.Backup(){
                public boolean save(UUID id){return true;}public boolean restore(UUID id){return true;}
            });
        var who=UUID.randomUUID();
        assert test.enter(who)&&test.grant(who,new Stack("stone",6));
        assert test.click(who,0,false,0,test.revision(who));
        long held=test.revision(who);
        assert test.issue(who,1,List.of(new Stack("water_bucket",1)),-1)==MatchStorage.Result.QUEUED;
        assert !test.distribute(who,Set.of(8,9),false,1,held);
        assert test.distribute(who,Set.of(1,2,3),false,1,held)&&test.get(who,41)==null;
        assert test.get(who,1).count()==2&&test.get(who,2).count()==2&&test.get(who,3).count()==2;
        var full=new Stack("water_bucket",1);var empty=new Stack("bucket",1);
        assert !test.exchange(who,0,full,empty,()->false)&&test.get(who,0).equals(full);
        assert test.exchange(who,0,full,empty,()->true)&&test.exchange(who,0,empty,full,()->true);
        var thrown=test.drop(who,1,2,false).orElseThrow();
        assert test.get(who,1).count()==1&&test.pickup(who,thrown,42)&&!test.pickup(who,thrown,42);
        var mined=test.loot(new Stack("stone",1),43).orElseThrow();
        assert test.pickup(who,mined,53)&&!test.pickup(who,mined,54);
        assert test.click(who,2,false,55,test.revision(who));
        var outside=test.drop(who,41,56,true).orElseThrow();
        assert test.get(who,41)==null&&test.pickup(who,outside,96);
        assert MatchStorage.sameTool(new Stack("stone",1),new Stack("stone",2));
        assert !MatchStorage.sameTool(new Stack("stone",1),new Stack("bucket",1));
        assert !MatchStorage.sameTool(null,new Stack("stone",1));
        var keys=new HashSet<UUID>();
        for(int i=0;i<64;i++)keys.add(test.loot(new Stack("stone",1),100).orElseThrow());
        assert keys.size()==64&&test.loot(new Stack("stone",1),100).isEmpty();
        keys.forEach(test::cancelLoot);
        assert test.loot(new Stack("stone",1),101).isPresent();
        var bag=new MatchStorage(plan.allowed,new MatchStorage.Backup(){
            public boolean save(UUID id){return true;}public boolean restore(UUID id){return true;}
        });
        var id=ids.getFirst();
        assert bag.enter(id)&&bag.grant(id,new Stack("stone",15));
        long old=bag.revision(id);
        assert bag.click(id,0,true,1,old)&&bag.get(id,41).count()==8;
        assert !bag.click(id,1,false,1,old)&&!bag.click(id,8,false,1,bag.revision(id));
        assert bag.click(id,1,true,1,bag.revision(id))&&bag.get(id,1).count()==1;
        assert bag.click(id,0,false,1,bag.revision(id))&&bag.get(id,0).count()==14;
        var drop=bag.drop(id,0,2,false).orElseThrow();
        assert bag.get(id,0).count()==13&&bag.pickup(id,drop,3)&&!bag.pickup(id,drop,3);
        assert bag.grant(id,new Stack("shield",1));
        bag.damage(id,2,10);
        assert bag.grant(id,new Stack("shield",1))&&bag.get(id,2).wear()==1&&bag.get(id,3).wear()==0;
        try{MatchReport.supplies(new int[10]);throw new AssertionError();}catch(IllegalArgumentException expected){}
        var notice=SupplyRuntime.Notice.merge(null,"第一项",20);
        assert SupplyRuntime.Notice.merge(notice,"第二项",20).text().equals("第一项 · 第二项");
        assert SupplyRuntime.Notice.merge(notice,"第二项",21).text().equals("第二项");
        assert SupplyRuntime.Notice.merge(null,"物".repeat(91)+"§a物资×12",20).text().equals("物".repeat(91)+"§r…");
        assert SupplyRuntime.Notice.merge(null,"🎁".repeat(97),20).text().equals("🎁".repeat(92)+"§r…");
        var invalidStats=new int[11];
        invalidStats[10]=-1;
        try{MatchReport.supplies(invalidStats);throw new AssertionError();}catch(IllegalArgumentException expected){}
        assert MatchReport.supplies(new int[]{1,2,3,4,5,6,7,8,9,10,11}).getLast().endsWith("救援 11");
        var hazard=spec.deepCopy();
        hazard.addProperty("building",true);
        hazard.add("survival",JsonParser.parseString("""
            {"duration":4800,"overtime":600,"finalRadius":2,"damage":true,"protection":200,
             "curve":[{"tick":0,"height":-24},{"tick":2400,"height":-24},{"tick":4800,"height":10},{"tick":5400,"height":16}]}
            """));
        hazard.addProperty("shared",false);hazard.addProperty("rewards",true);
        hazard.getAsJsonObject("survival").addProperty("push",true);
        for(String power:SupplyPlan.powers){
            var obj=hazard.getAsJsonArray("pool").get(2).getAsJsonObject().deepCopy();
            obj.addProperty("id",power);obj.addProperty("label",power);
            hazard.getAsJsonArray("pool").add(obj);
        }
        IslandPackCheck.write(path,IslandPackCheck.arena(),hazard);
        result=packs.reload();pack=packs.all().values().iterator().next();
        var solo=new Game(pack,List.of(id),0,1);
        var survival=solo.supply.survival;
        assert survival!=null&&survival.push():result;
        assert solo.supply.entries.stream().filter(e->e.key().equals("rescue")).findFirst().orElseThrow().until()==4800;
        var speedy=hazard.getAsJsonObject("survival").deepCopy();
        speedy.addProperty("duration",2400);speedy.addProperty("overtime",300);
        for(var p:speedy.getAsJsonArray("curve"))p.getAsJsonObject().addProperty("tick",p.getAsJsonObject().get("tick").getAsInt()/2);
        var options=new JsonObject();options.add("survival",speedy);
        var speedPlan=new SupplyPlan(hazard,options,"",Set.of());
        assert speedPlan.entries.stream().filter(e->e.key().equals("rescue")).findFirst().orElseThrow().until()==2400;
        var extra=new Random(123);
        var speedDeck=speedPlan.new Deck(111);
        for(int i=2400;i<=2700;i++){
            assert !speedDeck.draw(i).stack().key().equals("rescue");
            assert !speedPlan.extra(extra,i,-1,false,"").key().equals("rescue");
        }
        for(int i=0;i<2000;i++){
            assert !SupplyPlan.chain.contains(solo.supply.extra(extra,i,-1,false,"").key());
            assert solo.supply.kit(extra,i).count()==16;
        }
        assert !clock.boost(id)&&!clock.advance(5000,5400);
        var personal=new SupplyClock(solo.supply,List.of(id),123);
        personal.tick(0,Set.of(),sink);
        assert personal.boost(id)&&!personal.boost(id)&&personal.advance(10,4800)&&personal.due==55;
        assert survival.bottom(3600)==-7&&survival.warning(2300);
        assert survival.radius(5100,20)==11;
        var lavaSpec=hazard.getAsJsonObject("survival").deepCopy();
        lavaSpec.addProperty("risingLava",true);
        lavaSpec.addProperty("damage",false);
        var lava=SurvivalPlan.read(lavaSpec);
        assert lava.radius(2400,30)==30&&lava.radius(5400,30)==2&&lava.warning(2300);
        var edge=new Api.Foot(30.5,10,.5,true);
        assert lava.exposure(2400,edge,30)==0&&lava.exposure(2420,edge,30)==2;
        assert lava.exposure(2421,edge,30)==0&&lava.exposure(100,edge,30)==0;
        assert lava.exposure(4800,new Api.Foot(30.5,9.99,.5,false),30)==4;
        assert lava.exposure(4800,new Api.Foot(.5,10,.5,true),30)==0;
        assert survival.exposure(4800,edge,30)==0;
        var flatSpec=lavaSpec.deepCopy();
        flatSpec.remove("risingLava");
        for(var node:flatSpec.getAsJsonArray("curve"))node.getAsJsonObject().addProperty("height",-24);
        var flat=SurvivalPlan.read(flatSpec,true);
        assert flat.shrinkOnly()&&!flat.risingLava()&&flat.gradualBorder();
        assert flat.warning(2300)&&!flat.warning(4700)&&flat.bottom(5400)==-24;
        assert flat.radius(2400,30)==30&&flat.radius(3600,30)==16&&flat.radius(4800,30)==2&&flat.radius(5400,30)==2;
        assert flat.exposure(3900,edge,30)==0&&flat.exposure(3901,edge,30)==0;
        assert flat.exposure(3900,new Api.Foot(16.5,-24,.5,true),30)==0;
        assert flat.exposure(3900,new Api.Foot(30.5,-24.01,.5,false),30)==0;
        assert flat.exposure(180,new Api.Foot(31,.1,.5,true),30)==0;
        var legacy=SurvivalPlan.read(flatSpec,false);
        assert !legacy.gradualBorder()&&legacy.radius(3900,30)==30&&legacy.exposure(3900,edge,30)==0;
        assert !SurvivalPlan.read(hazard.getAsJsonObject("survival"),true).gradualBorder();
        assert !SurvivalPlan.read(lavaSpec,true).shrinkOnly();
        var fight=new Game(pack,ids.subList(0,3),0,1);
        fight.eliminate(id,1,"远程命中");fight.tick(1,Map.of(),new PacksCheck.Stub());
        assert !fight.done()&&SupplyRewards.relicLoot(fight,bag,id,extra).size()==3;
        fight.eliminate(ids.get(1),2,"对抗");fight.tick(2,Map.of(),new PacksCheck.Stub());
        assert fight.done()&&SupplyRewards.relicLoot(fight,bag,id,extra).isEmpty();
        var quit=new Game(pack,ids.subList(0,3),0,1);
        quit.eliminate(id,1,"离开比赛");quit.tick(1,Map.of(),new PacksCheck.Stub());
        assert !quit.done()&&SupplyRewards.relicLoot(quit,bag,id,extra).isEmpty();
        var safe=new Api.Foot(.5,10,.5,true);
        var low=new Api.Foot(.5,9.999,.5,true);
        var fx=new PacksCheck.Stub();
        solo.tick(4800,Map.of(id,safe),fx);
        assert solo.done()&&id.equals(solo.winner());
        solo=new Game(pack,List.of(id),0,1);
        solo.tick(4800,Map.of(id,low),fx);
        assert solo.done()&&solo.winner()==null;
        var duel=new Game(pack,ids.subList(0,2),0,1);
        duel.tick(4800,Map.of(id,safe,ids.get(1),safe),fx);assert !duel.done();
        var top=new Api.Foot(.5,17,.5,true);
        duel.tick(5400,Map.of(id,top,ids.get(1),top),fx);assert duel.done()&&duel.winner()==null;
        duel=new Game(pack,ids.subList(0,2),0,1);
        duel.tick(4800,Map.of(id,low,ids.get(1),low),fx);assert duel.done()&&duel.winner()==null;
        for(String key:List.of("command_block","shield")){
            spec.getAsJsonArray("pool").get(0).getAsJsonObject().addProperty("id",key);
            IslandPackCheck.write(path,IslandPackCheck.arena(),spec);
            packs.reload();assert packs.all().values().iterator().next().hash().equals(pack.hash());
        }
        System.out.println("SUPPLY PASS 16 seats, 10000 draws, reconnect, slots, rollback");
    }
}
