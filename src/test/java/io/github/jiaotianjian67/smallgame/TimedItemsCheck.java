package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

/** Isolate the item clock, independent of map construction, example packs and round changes. */
public final class TimedItemsCheck {
    private static final UUID A=new UUID(0,1), B=new UUID(0,2);
    private static final String FEATHER="double_jump_feather", SNOW="knockback_snowball";

    private static void declarations(){
        var data=JsonParser.parseString("""
            {"manifest":{"format":1,"id":"timed","alias":"timed","name":"计时","version":"1.0.0",
              "mode":"测试","description":"计时测试","icon":"minecraft:feather","min":2,"max":2,
              "countdown":1,"grace":15,"level":"L1","requires":["core:1","room:modes","items:timed",
              "items:double_jump_feather","items:knockback_snowball"],"optional":[],"depends":[]},
             "arena":{"size":9,"layers":1,"spacing":5,"palette":{"stone":"石头"}},
             "views":{"title":"测试","goal":"生存","fields":[{"id":"target","label":"目标"},
              {"id":"alive","label":"人数"},{"id":"time","label":"时间"}],"buttons":[]},
             "rules":{"variables":{},"end":"lastAlive","tie":"none",
               "events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
               "modes":[{"id":"test","label":"测试","grant":{"intervalTicks":400,
                  "pool":["knockback_snowball","double_jump_feather"]}}]}}
            """).getAsJsonObject();
        var room=new Room(Schema.validate(data,"timed"),1);
        assert room.selectedMode().intervalTicks()==400;
        for(int i=1;i<=4;i++){
            var copy=data.deepCopy();
            copy.getAsJsonObject("manifest").getAsJsonArray("requires").remove(i);
            try{Schema.validate(copy,"missing");throw new AssertionError("accepted missing capability "+i);}
            catch(IllegalArgumentException expected){}
        }
    }

    private static Room fixture(String... pool){
        var data=JsonParser.parseString("""
            {"arena":{"radius":4,"outerMargin":2,"layers":2,"spacing":5,"palette":{"stone":"石头"}},
             "views":{"buttons":[]},
             "rules":{"variables":{},"end":"lastAlive","events":[],
                      "modes":[{"id":"test","label":"测试","grant":{"intervalTicks":400,"pool":[]}}]}}
            """).getAsJsonObject();
        var grant=data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("grant");
        for(String name:pool)grant.getAsJsonArray("pool").add(name);
        var pack=new Api.Pack("timed","1.0.0","hash","测试","测试","","","timed",2,2,1,15,data);
        var r=new Room(pack,1);
        r.add(A,"A",pack);r.add(B,"B",pack);
        assert r.nextGrant(A)==0;
        r.ready(A,true,0);r.ready(B,true,0);r.begin(20);
        r.building=true;
        assert !r.grantItems(600)&&r.nextGrant(A)==0;
        r.game.rebase(700);r.start=700;r.building=false;
        assert !r.grantItems(700)&&r.nextGrant(A)==1100;
        assert r.game.round()==0;
        return r;
    }

    static double rise(double v){double y=0;while(v>0){y+=v;v=(v-.08)*.98;}return y;}
    public static void main(String[] args){
        assert Math.abs(rise(.42)*3-rise(MatchItems.FEATHER_SPEED))<.001;
        declarations();
        var r=fixture(FEATHER,SNOW);
        long s=r.start;
        assert !r.grantItems(s+399)&&!r.hasItem(A)&&r.grantNotice(A,s+399).isEmpty();
        assert r.grantItems(s+400)&&r.nextGrant(A)==s+800;
        var pool=Set.of(FEATHER,SNOW);
        String first=r.item(A);
        assert pool.contains(first)&&pool.contains(r.item(B));
        assert !r.grantItems(s+400)&&!r.grantItems(s+399)&&first.equals(r.item(A));
        assert !r.grantNotice(A,s+400).isEmpty()&&!r.grantNotice(A,s+439).isEmpty();
        assert r.grantNotice(A,s+440).isEmpty();
        r.offlineItems(B);r.offline.put(B,s+1000);
        assert !r.hasItem(B)&&r.nextGrant(B)==0&&r.grantNotice(B,s+402).isEmpty();
        assert r.grantItems(s+800)&&pool.contains(r.item(A));
        assert !r.consumeItem(A,s+799);
        assert r.consumeItem(A,s+800)&&!r.consumeItem(A,s+800)&&!r.consumeItem(A,s+801);
        r.offline.remove(B);
        assert !r.grantItems(s+810)&&!r.hasItem(B)&&r.nextGrant(B)==s+1200;
        assert r.grantItems(s+1200)&&r.hasItem(B);
        r.game.quit(B,s+1201);
        assert !r.hasItem(B)&&r.nextGrant(B)==0&&r.grantNotice(B,s+1201).isEmpty();
        r.finish();
        assert !r.grantItems(s+1600)&&!r.hasItem(A)&&r.nextGrant(A)==0&&r.grantNotice(A,s+1202).isEmpty();

        var jump=fixture(FEATHER);
        assert jump.grantItems(s+400);
        assert !jump.items.jump(jump,A,s+400,false)&&jump.hasItem(A);
        assert jump.items.jump(jump,A,s+401,true)&&!jump.hasItem(A);
        assert jump.grantItems(s+800);
        assert !jump.items.jump(jump,A,s+801,true)&&jump.hasItem(A);
        jump.items.landed(A);
        assert jump.items.jump(jump,A,s+802,true);
        var snow=fixture(SNOW);
        assert snow.grantItems(s+400)&&!snow.items.jump(snow,A,s+401,true)&&snow.hasItem(A);
        var area=MatchItems.bounds(1,snow.game.board());
        var from=new Vec3(517.5,162,.5);
        var to=new Vec3(518.6,162,.5);
        assert MatchItems.inside(snow,area,from)&&!MatchItems.inside(snow,area,to);
        assert !MatchItems.inside(snow,area,new Vec3(517.5,162,5.5));
        var clipped=MatchItems.clipExit(snow,area,from,to);
        assert MatchItems.inside(snow,area,clipped)&&clipped.x>518.49;
        System.out.println("TimedItemsCheck PASS: build, 399/400/800, expiry, reconnect, jump, clipping, cleanup");
    }
}
