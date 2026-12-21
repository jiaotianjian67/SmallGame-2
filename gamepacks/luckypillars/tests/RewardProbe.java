package io.github.jiaotianjian67.smallgame;

import java.util.*;

final class RewardProbe {
    static void check(SupplyPlan plan){
        assert plan.rewards;
        for(var e:plan.entries){
            if(e.key().equals("rescue"))assert e.until()==plan.survival.duration();
            if(plan.shared)assert !SupplyPlan.chain.contains(e.key());
            if(SupplyPlan.powers.contains(e.key())||SupplyPlan.effects.contains(e.key())){
                assert !plan.labels.get(e.key()).isBlank();
                assert plan.allowed.get(e.key()).limit()==(SupplyPlan.powers.contains(e.key())?1:2);
            }
        }
        var id=new UUID(0,1);
        var clock=new SupplyClock(plan,List.of(id),11);
        clock.due=100;
        if(plan.shared){
            assert !clock.boost(id) && !clock.advance(20,1000);
        }else{
            assert clock.boost(id) && !clock.boost(id);
            assert clock.advance(20,1000) && clock.due==60;
        }
        var control=plan.new Deck(77);
        var replay=plan.new Deck(77);
        var rng=new Random(13);
        for(int i=0;i<128;i++){
            for(int tier=2;tier<=4;tier++){
                int expectedTier=tier;
                var stack=plan.extra(rng,plan.survival.duration()/8,tier,false,"");
                assert stack!=null && !SupplyPlan.chain.contains(stack.key());
                assert plan.entries.stream().anyMatch(e->e.key().equals(stack.key())&&e.tier()==expectedTier);
            }
            var material=plan.extra(rng,600,-1,true,"stone");
            assert material!=null&&!material.key().equals("stone");
            assert plan.entries.stream().anyMatch(e->e.key().equals(material.key())&&e.category().equals("build"));
            long tick=(long)i*plan.survival.duration()/100;
            var base=replay.draw(tick);
            assert base.equals(control.draw(tick));
            assert tick<plan.survival.duration()||!base.stack().key().equals("rescue");
            var late=plan.extra(rng,plan.survival.duration(),4,false,"");
            assert late==null||!late.key().equals("rescue"):"expired rescue";
        }
    }
}
