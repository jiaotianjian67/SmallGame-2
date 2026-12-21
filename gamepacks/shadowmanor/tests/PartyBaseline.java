package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

/** Old-core compatibility probes. Shop inventory and tier selection are test inputs. */
public class PartyBaseline {
    static void replace(Path root,String name) throws Exception {
        Files.copy(root.resolve(name+".zip"),root.resolve("packs/shadowmanor.zip"),
                   StandardCopyOption.REPLACE_EXISTING);
    }

    static void exchange(RoleRound round, UUID civilian) {
        for(int i=0;i<9;i++) assert round.collect(civilian);
        assert !round.spend(civilian,10,()->{throw new AssertionError("overdraft");});
        assert round.spend(civilian,2,()->true);
        assert round.collect(civilian)&&round.collect(civilian);
        assert round.gold(civilian)==9&&!round.bow(civilian);
        assert round.collect(civilian)&&round.gold(civilian)==0&&round.bow(civilian);
        assert !round.spend(civilian,2,()->true);
    }

    public static void main(String[] args) throws Exception {
        var root=Path.of(args[0]);
        var shop=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonObject("shop");
        int cap=shop.get("capacity").getAsInt();
        assert cap==3&&shop.get("offers").getAsInt()==3;
        assert shop.get("minVillagers").getAsInt()==6&&shop.get("maxVillagers").getAsInt()==10;
        var prices=new HashMap<String,Integer>();
        for(var entry:shop.getAsJsonArray("goods")){
            var item=entry.getAsJsonObject();
            assert prices.put(item.get("id").getAsString(),item.get("price").getAsInt())==null;
        }
        assert prices.equals(Map.of("speed_sugar",2,"invisibility",4,"smoke",3,"flash",4,
                                    "teleport",5,"radar",6,"charm",8,"mystery",2));
        var packs=new Packs(root);
        packs.reload();
        var original=RoleLoaderCheck.hashes(packs);
        assert original.size()==11;
        for(String name:List.of("steps","shop")){
            replace(root,name);
            var log=packs.reload();
            String field=name.equals("steps")?"roleSteps":"shop";
            assert log.contains("失败")&&log.contains(field)&&RoleLoaderCheck.hashes(packs).equals(original):log;
            var cold=new Packs(root);
            cold.reload();
            var remaining=new TreeMap<>(original);
            remaining.remove("shadowmanor");
            assert RoleLoaderCheck.hashes(cold).equals(remaining);
            System.out.println(field+" cold reject, hot retain OK");
        }
        int runs=0;
        for(String name:List.of("low","high")){
            replace(root,name);
            var log=packs.reload();
            assert !log.contains("失败"):log;
            var plan=RolePlan.read(packs.all().get("shadowmanor"));
            for(int n=name.equals("low")?4:12;n<=(name.equals("low")?11:24);n++){
                var ids=IntStream.range(0,n).mapToObj(i->new UUID(2,i)).toList();
                for(int seed=0;seed<64;seed++){
                    var round=new RoleRound(plan,"party",ids,new Random(seed),Map.of());
                    for(var role:List.of(ATTACKER,INVESTIGATOR))
                        assert ids.stream().filter(id->round.role(id)==role).count()==(n<12?1:2);
                    round.begin(200);
                    var people=ids.stream().filter(id->round.role(id)==CIVILIAN).toList();
                    exchange(round,people.getFirst());
                    for(var role:List.of(ATTACKER,INVESTIGATOR,CIVILIAN)){
                        var id=ids.stream().filter(i->round.role(i)==role).findFirst().orElseThrow();
                        var bag=new ArrayList<String>();
                        for(var item:prices.entrySet()){
                            int price=item.getValue();
                            for(int i=0;i<price;i++) assert round.collect(id);
                            assert !round.spend(id,price,()->false)&&round.gold(id)==price;
                            if(bag.size()==cap) {
                                assert !round.spend(id,price,()->bag.size()<cap&&bag.add(item.getKey()));
                                assert round.gold(id)==price&&bag.size()==cap;
                                bag.removeFirst();
                            }
                            assert round.spend(id,price,()->bag.size()<cap&&bag.add(item.getKey()));
                            assert round.gold(id)==0&&bag.size()<=cap;
                        }
                    }
                    var victim=people.getLast();
                    assert round.collect(victim)&&round.collect(victim);
                    round.hazard(victim);
                    round.settle();
                    assert !round.spend(victim,2,()->true);
                    runs++;
                }
            }
        }
        replace(root,"valid");
        packs.reload();
        assert RoleLoaderCheck.hashes(packs).equals(original);
        assert runs==1344;
        System.out.println("Fixed tier runs="+runs+", item purchases="+runs*24+", rollback OK");
    }
}
