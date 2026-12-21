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

    private static void retained(){
        var data=JsonParser.parseString("""
            {"manifest":{"format":1,"id":"timed","alias":"timed","name":"计时","version":"1.0.0",
              "mode":"测试","description":"计时测试","icon":"minecraft:feather","min":2,"max":8,
              "countdown":5,"grace":0,"level":"L1","requires":["core:1","arena:underlay","arena:circle",
              "room:modes","items:retained_pool","items:double_jump_feather","items:knockback_snowball"],"optional":[],"depends":[]},
             "arena":{"shape":"circle","radius":16,"outerMargin":3,"layers":6,"maxLayers":20,"spacing":7,
              "underlay":"tnt","palette":{"sand":"沙子","gravel":"沙砾"}},
             "views":{"title":"测试","goal":"生存","fields":[{"id":"target","label":"目标"},{"id":"alive","label":"人数"},{"id":"time","label":"时间"}],"buttons":[]},
             "rules":{"variables":{},"end":"lastAlive","tie":"none",
              "events":[{"on":"step","when":"unscheduled","actions":[{"op":"erase","delay":8}]},{"on":"fall","actions":[{"op":"eliminate"}]}],
              "modes":[{"id":"plain","label":"普通"},{"id":"test","label":"测试","itemPool":{
              "grantTicks":400,"dropTicks":200,"expireTicks":600,"maxDrops":8,"items":[]}}]}}
            """).getAsJsonObject();
        var config=data.getAsJsonObject("rules").getAsJsonArray("modes").get(1).getAsJsonObject().getAsJsonObject("itemPool");
        var items=config.getAsJsonArray("items");
        for(var k:RetainedPool.Kind.values()){
            var row=new com.google.gson.JsonObject();
            row.addProperty("id",k.name());row.addProperty("weight",k.ordinal()>=8?1:2);items.add(row);
        }
        var pack=Schema.validate(data,"retained");
        var ids=java.util.List.of(A,B);
        assert new Game(pack,ids,0,17).retained==null;
        var game=new Game(pack,ids,0,17,Room.modes(pack).get(1));
        var pool=game.retained;
        assert pool.plan.draws().size()==18;
        var feet=java.util.Map.of(A,new Api.Foot(.5,1,.5,true),B,new Api.Foot(.5,-6,.5,true));
        assert !pool.advance(game,0,200,feet)&&pool.drops.size()==1;
        var p=pool.drops.keySet().iterator().next();
        var foot=new Api.Foot(p.x()+.5,p.y()+1,p.z()+.5,true);
        assert pool.advance(game,0,201,java.util.Map.of(A,foot,B,foot))&&pool.drops.isEmpty();
        assert pool.bags.values().stream().mapToInt(b->b.revision).sum()==1;
        assert pool.advance(game,0,400,feet)&&!pool.advance(game,0,400,feet);
        var b=pool.bags.get(A);
        var first=b.slots[0];
        while(b.slots[7]==null)b.give(first,true,400);
        assert !b.give(first,false,401)&&b.give(RetainedPool.Kind.shield,true,401);
        assert b.slots[0]==first&&b.pending.size()==1;
        b.spend(0,402);
        assert b.pending.isEmpty()&&b.slots[0]==RetainedPool.Kind.shield;
        b.spend(0,403);
        assert b.guard==503;
        var tiles=new java.util.HashSet<Api.Pos>();
        var effects=new Api.Effects(){
            public void block(Api.Pos pos,String id){if(id.equals("minecraft:air"))tiles.add(pos);else tiles.remove(pos);}
            public void particle(Api.Pos pos){}
        };
        var center=new Api.Pos(0,0,0);
        game=new Game(pack,ids,0,17,Room.modes(pack).get(1));
        game.tick(1,feet,effects);
        assert !game.safeDrop(center)&&game.patch(center,false);
        game.tick(10,java.util.Map.of(),effects);
        assert game.safeDrop(center)&&tiles.size()==1;
        assert game.patch(center,true);
        game.tick(11,java.util.Map.of(),effects);
        assert tiles.size()==10;
        assert game.patch(center,false);
        game.tick(12,java.util.Map.of(A,new Api.Foot(.5,0,.5,false)),effects);
        assert tiles.size()==2&&!game.solid(center)&&!game.patch(new Api.Pos(0,-2,0),true);
        assert game.patch(center,false);
        game.tick(13,java.util.Map.of(),effects);
        assert game.solid(center)&&tiles.size()==1;
        items.add(items.get(0).deepCopy());
        try{Schema.validate(data,"duplicate");throw new AssertionError();}catch(IllegalArgumentException expected){}
    }

    static double rise(double v){double y=0;while(v>0){y+=v;v=(v-.08)*.98;}return y;}
    public static void main(String[] args){
        assert Math.abs(rise(.42)*3-rise(MatchItems.FEATHER_SPEED))<.001;
        declarations();
        retained();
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
