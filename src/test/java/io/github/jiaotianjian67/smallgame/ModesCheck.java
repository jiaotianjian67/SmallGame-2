package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Synthetic fixed-duration rounds exercise room ownership independently of the example ZIPs. */
public final class ModesCheck {
    private static final UUID A=new UUID(0,1),B=new UUID(0,2),C=new UUID(0,3);
    private static Pack pack(boolean presets){
        var data=JsonParser.parseString("""
            {
              "arena":{"size":9,"layers":1,"spacing":5,"palette":{"stone":"石头","glass":"玻璃"}},
              "views":{"buttons":[],"goal":"保持存活"},
              "rules":{"variables":{},"end":"lastAlive",
                "modes":[{"id":"plain","label":"经典"},
                         {"id":"duel","label":"对战","grant":{"item":"knockback_snowball","from":11}},
                         {"id":"slow","label":"间隔","grant":{"item":"knockback_snowball","from":1,"every":2}},
                         {"id":"late","label":"延迟补给","grant":{"item":"knockback_snowball","from":11,"repeatFrom":21,"every":3}}],
                "events":[
                  {"on":"start","actions":[{"op":"choose"},{"op":"timer","event":"next","after":20,"show":true}]},
                  {"on":"next","actions":[{"op":"choose"},{"op":"timer","event":"next","after":20,"show":true}]}
                ]}
            }
            """).getAsJsonObject();
        if(!presets)data.getAsJsonObject("rules").remove("modes");
        return new Pack("fixture","1.0.0","hash","测试","普通","","minecraft:paper","fixture",2,3,5,30,data);
    }
    private static Room room(Pack pack,int slot){
        var r=new Room(pack,slot);
        for(UUID id:List.of(A,B,C))r.add(id,id.toString(),pack);
        return r;
    }
    private static void start(Room r){
        for(UUID id:r.members.keySet())r.ready(id,true,100);
        r.begin(r.countdown);r.grantItems();
    }
    private static void next(Room r){
        int previous=r.game.round();
        r.game.tick(r.start+previous*20L,Map.of(),null);
        r.grantItems();
        assert r.game.round()==previous+1;
    }
    private static void reject(Room r,UUID id,String mode){
        try{r.selectMode(id,mode);throw new AssertionError("unexpected mode selection");}
        catch(IllegalStateException|IllegalArgumentException expected){}
    }
    private static void delayedGrants(Pack pack){
        var delayed=room(pack,3);
        delayed.selectMode(A,"late");
        start(delayed);
        var due=Set.of(11,21,24,27);
        for(int round=1;round<=28;round++){
            if(round>1)next(delayed);
            assert delayed.hasItem(A)==due.contains(round):"unexpected grant at "+round;
            if(due.contains(round)){
                assert delayed.consumeItem(A,delayed.start+20L*(round-1));
                delayed.grantItems();
                assert !delayed.hasItem(A);
            }
        }
        assert delayed.finish();
        var data=pack.data();
        var stages=JsonParser.parseString("""
            [{"from":21,"safeCells":36},{"from":31,"safeCells":25},{"from":41,"safeCells":16}]
            """);
        data.getAsJsonObject("rules").getAsJsonArray("modes").get(3).getAsJsonObject().add("sparseStages",stages);
        var custom=new Pack("stages","1.0.0","hash","测试","普通","","minecraft:paper","stages",2,3,5,30,data);
        var preview=room(custom,4);
        assert preview.selectedMode().sparseStages().isEmpty();
        preview.selectMode(A,"late");
        assert preview.selectedMode().sparseStages().equals(List.of(
            new Room.Stage(21,36),new Room.Stage(31,25),new Room.Stage(41,16)));
        assert preview.selectedMode().from()==11&&preview.selectedMode().repeatFrom()==21;
        assert preview.modeLabel().equals(preview.selectedMode().label());
        assert delayed.selectedMode().sparseStages().isEmpty();
    }
    public static void main(String[] args){
        var legacy=room(pack(false),1);
        assert legacy.modeLabel().equals("普通");
        reject(legacy,A,"duel");start(legacy);assert !legacy.hasItem(A);
        var pack=pack(true);
        delayedGrants(pack);
        var pace=room(pack,4);
        pace.remove(C,0);
        pace.ready(A,true,5);pace.ready(B,true,5);
        assert pace.countdown==145;
        pace.ready(B,true,130);assert pace.countdown==145;
        pace.remove(B,131);assert pace.countdown==0&&pace.members.containsKey(A);
        pace.add(B,"B",pack);pace.add(C,"C",pack);
        pace.ready(B,true,140);pace.ready(C,true,140);assert pace.countdown==200;
        pace.fieldReady(170);assert pace.countdown==230;
        pace.hostClock=true;assert pace.preparation()==140;
        pace.prepareTicks=240;pace.ready(C,false,141);pace.ready(C,true,142);
        assert pace.countdown==382;
        var r=room(pack,1);
        var other=room(pack,2);
        var limits=room(pack,3);
        limits.remove(C,0);
        limits.ready(A,true,1);limits.ready(B,true,1);
        limits.limits(A,3,3,2);
        assert limits.countdown==0&&limits.ready.size()==2;
        limits.limits(A,2,2,3);
        assert limits.countdown==63&&limits.unavailable(pack).equals("已满");
        for(int[] invalid:new int[][]{{0,2},{3,2},{2,129},{1,1}}){
            try{limits.limits(A,invalid[0],invalid[1],4);throw new AssertionError();}
            catch(IllegalArgumentException expected){}
        }
        try{limits.limits(B,2,3,5);throw new AssertionError();}
        catch(IllegalStateException expected){}
        assert limits.maximum()==2&&other.maximum()==3;
        var options=new ArrayList<Api.Button>();
        Pages.preparation(limits,A,new ArrayList<>(),options,true);
        assert options.stream().filter(o->o.action().startsWith("mode ")).count()==1;
        var vanilla=new ArrayList<Api.Button>();
        Pages.preparation(limits,A,new ArrayList<>(),vanilla,false);
        assert vanilla.stream().filter(b->b.action().startsWith("mode ")).count()==1;
        var view=new Api.View("k","room","",Pages.parameters(limits,false),List.copyOf(options),0,0,0);
        assert Frames.permits(view,"limits 2 128")&&Frames.permits(view,"limits 1 2");
        assert !Frames.permits(view,"limits 1 128")&&!Frames.permits(view,"limits 2 129");
        assert Pages.parameters(limits,false).get(1).value().equals("2–2 人");
        options.clear();
        Pages.preparation(limits,B,new ArrayList<>(),options,true);
        assert options.stream().noneMatch(o->o.action().matches("(mode|limits) .*"));
        var fullFields=new ArrayList<Api.Field>();
        Pages.preparation(limits,A,fullFields,new ArrayList<>(),true);
        var fullView=new Api.View("k","room","",fullFields,view.buttons(),0,0,0);
        assert Frames.permits(fullView,"limits 1 2");
        assert !limits.pvp()&&!other.pvp()&&Frames.permits(view,"pvp on")&&!Frames.permits(view,"pvp off");
        assert vanilla.stream().anyMatch(o->o.action().equals("pvp on")&&o.icon().equals("minecraft:iron_sword"));
        assert options.stream().noneMatch(o->o.action().startsWith("pvp "));
        try{limits.pvp(B,true);throw new AssertionError();}catch(IllegalStateException expected){}
        limits.pvp(A,true);
        assert limits.pvp()&&!other.pvp()&&limits.countdown==63&&limits.ready.size()==2;
        options.clear();
        Pages.preparation(limits,A,new ArrayList<>(),options,true);
        assert options.stream().anyMatch(o->o.action().equals("pvp off"));
        assert !limits.canFight(A,B);
        limits.begin(103);
        assert limits.canFight(A,B)&&!limits.canFight(A,A)&&!limits.canFight(A,C);
        limits.building=true;
        assert !limits.canFight(A,B);
        limits.building=false;
        limits.finished=true;
        assert !limits.canFight(A,B);
        limits.finished=false;
        limits.offline.put(B,200L);
        assert !limits.canFight(A,B);
        limits.offline.remove(B);
        limits.game.quit(B,104);
        assert !limits.canFight(A,B);
        try{limits.pvp(A,false);throw new AssertionError();}catch(IllegalStateException expected){}
        try{limits.limits(A,2,3,104);throw new AssertionError();}
        catch(IllegalStateException expected){}
        assert r.modeLabel().equals("经典");
        reject(r,B,"duel");reject(r,A,"missing");
        r.offline.put(A,150L);reject(r,A,"duel");
        r.selectMode(B,"slow");r.offline.remove(A);
        for(UUID id:r.members.keySet())r.ready(id,true,50);
        r.selectMode(A,"slow");assert r.countdown==110;
        r.selectMode(A,"duel");
        assert r.countdown==110&&r.ready.equals(r.members.keySet())&&other.modeLabel().equals("经典");
        start(r);reject(r,A,"plain");
        for(int i=1;i<=10;i++){assert !r.hasItem(A);if(i<10)next(r);}
        r.offline.put(B,500L);next(r);
        assert r.hasItem(A)&&r.hasItem(C);
        r.offline.remove(B);r.grantItems();assert !r.hasItem(B);
        r.offline.put(C,500L);assert !r.consumeItem(C,400);
        r.offline.remove(C);assert r.hasItem(C);
        assert r.consumeItem(A,400)&&!r.consumeItem(A,400);
        r.grantItems();assert !r.hasItem(A);
        next(r);
        assert r.hasItem(A)&&r.hasItem(B)&&r.consumeItem(C,420)&&!r.consumeItem(C,421);
        r.game.quit(B,422);r.grantItems();assert !r.hasItem(B);
        r.remove(A,423);assert !r.hasItem(A);
        other.selectMode(A,"slow");start(other);
        assert other.consumeItem(A,200);
        next(other);assert !other.hasItem(A);
        next(other);assert other.hasItem(A);
        other.finish();assert !other.hasItem(A);
        assert Routes.markdown(List.of(pack)).contains("/sg mode <preset>");
        System.out.println("ModesCheck PASS: ownership, readiness, rounds, charge cap, reconnect, cleanup, legacy");
    }
}
