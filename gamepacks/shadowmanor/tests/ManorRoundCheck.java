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
        var plan = RolePlan.read(packs.all().get("shadowmanor"));
        int runs=0;
        for(String mode:List.of("classic","double"))for(int n=3;n<=25;n++){
            int count=mode.equals("classic")?1:2;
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
                var k=killers.getFirst();var d=officers.getFirst();var p=people.getFirst();
                for(var i:ids)for(var j:ids)
                    assert r.visible(i,j)==(i.equals(j)||killers.contains(i)&&killers.contains(j));
                r.begin(299);
                assert !r.charge(k)&&!r.launch(d)&&!r.melee(k,p,1);
                r.begin(300);
                for(int i=0;i<20;i++)assert r.collect(p);
                assert r.bow(p)&&r.gold(p)==10&&r.launch(p);
                r.impact(p,null);
                assert r.bow(p)&&r.gold(p)==0;
                assert r.launch(d);r.impact(d,null);
                assert r.charge(k);
                r.begin(319);assert !r.launch(k);
                r.begin(320);assert r.launch(k)&&!r.melee(k,d,1);
                r.impact(k,null);
                assert !r.melee(k,d,3.001)&&!r.melee(k,killers.getLast(),1);
                r.begin(399);assert !r.launch(d);
                r.begin(400);assert r.launch(d);r.impact(d,null);
                assert r.melee(k,d,3)&&r.settle().equals(List.of(d));
                assert !r.inherit(k,d)&&r.inherit(p,d)&&r.gold(p)==10;
                assert !r.inherit(people.getLast(),d);
                r.begin(419);assert !r.melee(k,p,1);
                r.begin(420);assert r.melee(k,p,1);
                r.settle();assert r.inherit(people.getLast(),p);
                r.begin(479);assert !r.charge(k);
                r.begin(480);assert r.charge(k);
                int hints=0;
                for(int t=4499;t<=5100;t++){r.begin(t);if(r.guide())hints++;}
                assert hints==6;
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
            r.begin(5100);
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
        System.out.println("ManorRoundCheck PASS "+runs+" rounds, both hit orders");
    }
}
