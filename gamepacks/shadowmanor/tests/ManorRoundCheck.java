package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

public class ManorRoundCheck {
    public static void main(String[] args) {
        var packs = new Packs(Path.of(args[0]));
        String log = packs.reload();
        assert packs.all().size()==11 : log;
        verify(RolePlan.read(packs.all().get("shadowmanor")));
    }

    static void verify(RolePlan plan) {
        int runs=0;
        for(String mode:List.of("classic","double","party"))for(int n=3;n<=25;n++){
            int count=mode.equals("double")||mode.equals("party")&&n>=12?2:1;
            var ids=IntStream.range(0,n).mapToObj(i->new UUID(0,i)).toList();
            if(n<count*4||n>24){
                try{new RoleRound(plan,mode,ids,new Random(1),Map.of());throw new AssertionError(n);}
                catch(IllegalArgumentException expected){continue;}
            }
            for(int seed=0;seed<64;seed++){
                var r=new RoleRound(plan,mode,ids,new Random(seed),Map.of());
                var killers=ids.stream().filter(i->r.role(i)==ATTACKER).toList();
                var officers=ids.stream().filter(i->r.role(i)==INVESTIGATOR).toList();
                var people=ids.stream().filter(i->r.role(i)==CIVILIAN).toList();
                assert killers.size()==count&&officers.size()==count;
                assert (r.shop!=null)==mode.equals("party");
                var k=killers.getFirst();var d=officers.getFirst();var p=people.getFirst();
                for(var i:ids)for(var j:ids)
                    assert r.visible(i,j)==(i.equals(j)||killers.contains(i)&&killers.contains(j));
                assert r.end()==8400 && r.combatStart()==200;
                r.begin(199);assert !r.sword(k);
                assert !r.charge(k)&&!r.launch(d)&&!r.melee(k,p,1);
                r.begin(200);assert r.sword(k)&&!r.sword(d)&&!r.charge(k);
                for(int i=0;i<9;i++)assert r.collect(k);
                assert !r.charge(k)&&r.collect(k)&&r.charge(k);
                r.cancelCharge(k);assert r.unlocked(k)&&r.gold(k)==0;
                r.begin(300);
                for(int i=1;i<=9;i++){
                    assert r.collect(p)&&r.gold(p)==i&&!r.bow(p);
                }
                assert r.collect(p)&&r.gold(p)==0&&r.bow(p);
                assert r.pickupNotice(p,false,false).equals("金锭 +1 · 已用 10 金兑换弓箭 · 箭矢 1 · 余额 0");
                for(int i=1;i<=10;i++){
                    assert r.collect(p)&&r.gold(p)==i%10&&r.bow(p);
                }
                assert r.bow(p)&&r.arrows(p)==2&&r.launch(p)&&r.arrows(p)==1;
                r.impact(p,null);
                assert r.bow(p)&&r.gold(p)==0;
                assert r.launch(d);r.impact(d,null);
                assert r.charge(k);
                r.begin(319);assert !r.launch(k);
                r.begin(320);assert r.launch(k)&&r.gold(k)==0&&!r.launch(k)&&r.bladeRemaining(k)==300;
                r.impact(k,null);
                assert !r.melee(k,d,3.001)&&!r.melee(k,killers.getLast(),1);
                r.begin(399);assert !r.launch(d);
                r.begin(400);assert !r.launch(d)&&r.bow(d);
                for(int i=0;i<10;i++)assert r.collect(d);
                assert r.launch(d);r.impact(d,null);
                assert r.melee(k,d,3,13)&&r.settle().equals(List.of(d));
                assert !r.inherit(k,d)&&r.inherit(p,d)&&r.gold(p)==0&&r.arrows(p)==1;
                assert !r.inherit(people.getLast(),d);
                r.begin(412);assert !r.melee(k,p,1,13);
                r.begin(413);assert r.melee(k,p,1,13);
                r.settle();assert r.inherit(people.getLast(),p);
                for(int i=0;i<10;i++)assert r.collect(k);
                r.begin(619);assert !r.charge(k)&&r.gold(k)==10;
                r.begin(620);assert r.charge(k);
                r.cancelCharge(k);
                r.begin(7199);assert !r.tracking(k);
                r.begin(7200);assert r.tracking(k)&&!r.tracking(d);
                var target=r.nearest(k,id->1.0);
                assert target!=null&&r.alive(target)&&!killers.contains(target);
                r.begin(8399);assert r.tracking(k);
                r.begin(8400);assert !r.tracking(k);
                r.settle();assert r.won(d)&&!r.won(k);
                runs++;
            }
        }
        for(int order=0;order<2;order++){
            var ids=IntStream.range(0,4).mapToObj(i->new UUID(1,i)).toList();
            var r=new RoleRound(plan,"classic",ids,new Random(12),Map.of());
            var k=ids.stream().filter(i->r.role(i)==ATTACKER).findFirst().orElseThrow();
            var d=ids.stream().filter(i->r.role(i)==INVESTIGATOR).findFirst().orElseThrow();
            var c=ids.stream().filter(i->r.role(i)==CIVILIAN).toList();
            r.begin(8400);
            if(order==0)assert r.melee(k,d,2);
            assert r.launch(d);r.impact(d,k);
            if(order==1)assert r.melee(k,d,2);
            c.forEach(r::hazard);r.settle();
            assert r.outcome==RoleRound.Outcome.DRAW&&ids.stream().noneMatch(r::won);
            var other=new RoleRound(plan,"classic",ids,new Random(12),Map.of());
            other.begin(300);assert other.launch(d);other.impact(d,c.getFirst());
            assert other.settle().size()==2;
            other.leave(k);other.settle();
            assert other.won(d)&&other.won(c.getFirst())&&!other.won(k);
        }
        assert runs==3776;
        System.out.println("ManorRoundCheck PASS "+runs+" rounds, both hit orders");
    }
}
