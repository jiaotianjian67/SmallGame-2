package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

// Real item definitions, slot transactions and geometry helpers, with no client or server.
final class ActionProbe {
    static void relics(Api.Pack pack,Room.Mode mode,Api.Effects fx){
        var a=new UUID(2,1);
        var b=new UUID(2,2);
        var ids=List.of(a,b,new UUID(2,3));
        var random=new Random(42);
        for(String reason:List.of("远程命中","跌落","虚空","对抗","离开比赛","超时","越界")){
            var game=new Game(pack,ids,0,1,mode);
            var bag=new MatchStorage(game.supply.allowed,new FoundationProbe.Snapshot());
            assert bag.enter(a);
            var groups=List.of(new Stack("stone",2),new Stack("glass",3),
                    new Stack("egg",4),new Stack("snowball",5));
            for(var item:groups)assert bag.grant(a,item);
            assert SupplyRewards.relicLoot(game,bag,a,random).isEmpty();
            game.eliminate(a,201,reason);
            game.tick(201,Map.of(),fx);
            assert !game.done();
            var loot=SupplyRewards.relicLoot(game,bag,a,random);
            boolean allowed=Set.of("远程命中","跌落","虚空","对抗").contains(reason);
            assert loot.size()==(allowed?3:0):reason;
            assert new HashSet<>(loot).size()==loot.size()&&groups.containsAll(loot);
            game.eliminate(b,202,"虚空");
            game.tick(202,Map.of(),fx);
            assert game.done()&&SupplyRewards.relicLoot(game,bag,a,random).isEmpty();
        }
    }
    static void check(Game game){
        var plan=game.supply;
        var healing=Map.of("carrot",2,"apple",4,"baked_potato",4,"bread",5,"cooked_chicken",5,"golden_apple",8);
        var id=new UUID(12,1);
        for(var entry:plan.entries){
            String key=entry.key();
            assert SupplyActions.healing(key)==healing.getOrDefault(key,0):key;
            assert healing.containsKey(key)==entry.category().equals("heal");
            if(!plan.survival.damage())assert !healing.containsKey(key);
            boolean bow=key.equals("bow")||key.equals("crossbow");
            boolean shield=key.equals("shield");
            if(!bow&&!shield&&!healing.containsKey(key)&&
                !Set.of("egg","snowball","ender_pearl","wind_charge").contains(key))continue;
            var bag=new MatchStorage(plan.allowed,new FoundationProbe.Snapshot());
            assert bag.enter(id);
            var stack=new Stack(key,entry.max());
            assert bag.grant(id,stack);
            if(bow){
                assert plan.allowed.containsKey("arrow");
                var arrows=new Stack("arrow",2);
                assert bag.grant(id,arrows);
                assert bag.move(id,1,MatchStorage.OFFHAND,2,1,bag.revision(id));
                assert bag.spend(id,MatchStorage.OFFHAND,arrows,()->true);
                assert bag.get(id,MatchStorage.OFFHAND).count()==1;
            }
            if(bow||shield){
                bag.damage(id,0,2);
                assert bag.get(id,0).wear()==1;
            }else{
                assert !bag.spend(id,0,stack,()->false);
                assert bag.get(id,0).equals(stack);
                assert bag.spend(id,0,stack,()->true);
                assert !bag.spend(id,0,stack,()->true);
                assert stack.count()==1?bag.get(id,0)==null:bag.get(id,0).count()==stack.count()-1;
            }
            assert bag.leave(id);
        }
        var start=new Vec3(512.5,161.5,.5);
        var end=start.add(2.5,0,0);
        assert MatchItems.bounds(1,game.board()).contains(start);
        assert !MatchItems.bounds(2,game.board()).contains(end);
        var near=new AABB(513,161,0,513.5,163,1);
        var far=new AABB(514,161,0,514.5,163,1);
        var point=MatchItems.contact(near,start,end).orElseThrow();
        assert point.x==513 && MatchItems.contact(far,start,point).isEmpty();
        assert MatchItems.contact(near,start.add(0,2,0),end.add(0,2,0)).isEmpty();
        var impulse=Contact.knockback(end.subtract(start));
        assert Math.abs(impulse.x-.4)<1e-6 && Math.abs(impulse.y-.22)<1e-6;
    }
}
