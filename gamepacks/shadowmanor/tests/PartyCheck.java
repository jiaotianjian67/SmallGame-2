package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;
import static io.github.jiaotianjian67.smallgame.RoleShop.Good.*;

/** Real RoleRound and RoleShop. World effects and client inputs are not simulated. */
public class PartyCheck {
    static void collect(RoleRound r, UUID id, int n) {
        for(int i=0;i<n;i++) assert r.collect(id);
    }

    public static void main(String[] args) {
        var packs=new Packs(Path.of(args[0]));
        String log=packs.reload();
        assert packs.all().size()==11:log;
        verify(RolePlan.read(packs.all().get("shadowmanor")));
    }

    static void verify(RolePlan plan) {
        assert plan.shops().keySet().equals(Set.of("party"));
        var shop=plan.shops().get("party");
        assert shop.min()==6&&shop.max()==10;
        var prices=Map.of(SPEED,2,INVISIBLE,4,SMOKE,3,FLASH,4,PEARL,5,RADAR,6,CHARM,8,BOX,2);
        assert prices.equals(shop.prices());
        var offers=new HashSet<Set<RoleShop.Good>>();
        var merchantRandom=new Random(244);
        for(var mode:List.of("classic","double")){
            var ids=IntStream.range(0,12).mapToObj(i->new UUID(8,i)).toList();
            var r=new RoleRound(plan,mode,ids,new Random(100),Map.of());
            r.begin(200);
            collect(r,ids.getFirst(),9);
            assert !r.buy(ids.getFirst(),SPEED)&&r.gold(ids.getFirst())==9;
        }
        int runs=0;
        for(int n=4;n<=24;n++){
            var ids=IntStream.range(0,n).mapToObj(i->new UUID(34,i)).toList();
            for(int seed=0;seed<64;seed++){
                var rand=new Random(64L*n+seed);
                var rolled=shop.offers(merchantRandom);
                assert rolled.size()==3&&Set.copyOf(rolled).size()==3;
                offers.add(Set.copyOf(rolled));
                var r=new RoleRound(plan,"party",ids,rand,Map.of());
                var k=ids.stream().filter(id->r.role(id)==ATTACKER).findFirst().orElseThrow();
                var p=ids.stream().filter(id->r.role(id)==CIVILIAN).findFirst().orElseThrow();
                r.begin(199);
                collect(r,p,9);
                assert !r.buy(p,SPEED)&&r.gold(p)==9;
                r.begin(200);
                assert r.buy(p,SPEED)&&r.gold(p)==7;
                collect(r,p,2);
                assert !r.bow(p)&&r.gold(p)==9;
                collect(r,p,1);
                assert r.bow(p)&&r.gold(p)==0&&!r.buy(p,BOX);
                assert r.consume(p,0,g->g==SPEED);
                for(var role:List.of(ATTACKER,INVESTIGATOR,CIVILIAN)){
                    var id=ids.stream().filter(i->r.role(i)==role).findFirst().orElseThrow();
                    for(var item:List.of(SPEED,INVISIBLE,SMOKE,FLASH,PEARL,RADAR,BOX,CHARM)){
                        collect(r,id,prices.get(item));
                        assert r.buy(id,item)&&r.gold(id)==0;
                        assert r.bag(id).getLast()==item;
                        assert !r.consume(id,-1,g->true)&&!r.consume(id,3,g->true);
                        if(item==BOX){
                            assert r.consume(id,0,g->false)&&r.bag(id).size()==1&&r.bag(id).getFirst()!=BOX;
                        }else{
                            int slot=r.bag(id).size()-1;
                            assert !r.consume(id,slot,g->false)&&r.bag(id).get(slot)==item;
                            assert r.consume(id,slot,g->g==item)==(item!=CHARM);
                        }
                    }
                    collect(r,id,4);
                    assert r.buy(id,SPEED)&&r.bag(id).size()==3;
                    assert !r.buy(id,BOX)&&r.gold(id)==2;
                    assert r.consume(id,2,g->g==SPEED)&&r.buy(id,BOX)&&r.gold(id)==0;
                }
                assert r.melee(k,p,1)&&r.settle().isEmpty()&&r.bag(p).size()==2;
                assert r.drown(p)&&!r.consume(p,1,g->true);
                assert r.settle().equals(List.of(p))&&r.bag(p).isEmpty();
                assert r.bag(k).size()==3&&r.counts.attackers()==(n>=12?2:1);
                runs++;
            }
        }
        assert runs==1344&&offers.size()==56 : runs+"/"+offers.size();
        System.out.println("PartyCheck PASS rounds="+runs+" offer triples="+offers.size()+" purchases="+runs*31);
    }
}
