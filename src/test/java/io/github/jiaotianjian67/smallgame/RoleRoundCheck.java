package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

public final class RoleRoundCheck {
    static void pack(Path file,int cap)throws Exception{pack(file,cap,"",false);}
    static void pack(Path file,int cap,String env,boolean declare)throws Exception{
        pack(file,cap,env,declare,null,false);
    }
    static void pack(Path file,int cap,String env,boolean declare,String pursuit,boolean enabled)throws Exception{
        String[] bodies={
            """
            {"format":1,"id":"private_test","alias":"private_test","version":"1.0.0","name":"测试","mode":"单组",
            "description":"目标","level":"L1","icon":"minecraft:iron_sword","min":4,"max":24,"countdown":10,"grace":15,
            "requires":["core:1","room:modes","room:large","arena:map_pool","rules:private_roles","items:ground_drops"],"optional":[],"depends":[]}
            """,
            """
            {"mapPool":{"pool":"test","voteTicks":200,"choices":3,"avoidRepeat":true}}
            """,
            """
            {"modes":[{"id":"one","label":"单组","roles":{"attackers":1,"investigators":1}},
            {"id":"two","label":"双组","roles":{"attackers":2,"investigators":2}}],
            "roundTicks":{"prepare":200,"reveal":100,"protect":200,"play":4800,"result":200},
            "groundDrops":{"interval":40,"pointCooldown":240,"lifetime":1200,"spacing":3,
            "steps":[{"min":1,"initial":6,"batch":1,"cap":12},{"min":5,"initial":10,"batch":2,"cap":%d}]}}
            """.formatted(cap),
            """
            {"title":"测试","goal":"生存","fields":[{"id":"target","label":"目标"},{"id":"time","label":"时间"},{"id":"alive","label":"存活"}],"buttons":[]}
            """};
        if(enabled)bodies[0]=bodies[0].replace("\"core:1\"","\"core:1\",\"rules:role_pursuit\"");
        if(pursuit!=null)bodies[2]=bodies[2].replace("\"groundDrops\"","\"pursuit\":"+pursuit+",\"groundDrops\"")
            .replace("\"protect\":200,\"play\":4800","\"protect\":100,\"play\":8200");
        if(declare)bodies[0]=bodies[0].replace("\"core:1\"","\"core:1\",\"rules:role_environment\"");
        if(!env.isEmpty())bodies[2]=bodies[2].replace("\"groundDrops\"","\"environment\":"+env+",\"groundDrops\"");
        try(var out=new ZipOutputStream(Files.newOutputStream(file))){
            int i=0;
            for(var part:List.of("manifest","arena","rules","views")){
                out.putNextEntry(new ZipEntry(part+".json"));
                out.write(bodies[i++].getBytes(java.nio.charset.StandardCharsets.UTF_8));out.closeEntry();
            }
        }
    }
    static void loading(){
        var q=new MarketQueue<>(10,java.util.stream.IntStream.range(0,96).boxed().toList());
        var pinned=new HashSet<Integer>();
        var seen=new HashSet<Integer>();
        for(int t=0;t<200;t++){
            int now=t;
            q.tick(t,p->{assert pinned.add(p);},p->now>=35,p->{assert seen.add(p);return p%3!=0;},
                p->{assert pinned.remove(p);});
            assert pinned.size()<=10&&pinned.size()-q.count()<=2;
            if(t<35)assert seen.isEmpty();
        }
        assert q.done()&&q.count()==10&&pinned.size()==10;
        q.close(p->{assert pinned.remove(p);});assert pinned.isEmpty();
        var missing=new MarketQueue<>(6,List.of(1,2,3));
        for(int t=0;t<=100;t++)missing.tick(t,pinned::add,p->false,p->{throw new AssertionError();},pinned::remove);
        assert pinned.equals(Set.of(2,3));
        missing.close(pinned::remove);assert pinned.isEmpty();
    }
    static void market(Api.Pack original){
        loading();
        var data=original.data().deepCopy();
        var mode=data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject();
        mode.getAsJsonObject("roles").add("steps",com.google.gson.JsonParser.parseString("""
            [{"from":12,"attackers":2,"investigators":2}]
            """));
        mode.add("shop",com.google.gson.JsonParser.parseString("""
            {"min":6,"max":10,"prices":{"speed":2,"invisible":4,"smoke":3,"flash":4,"pearl":5,"radar":6,"charm":8,"box":2}}
            """));
        var plan=RolePlan.read(Schema.validate(data,"0".repeat(64)));
        var rand=new Random(123);
        for(int n=4;n<=24;n++){
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++)ids.add(new UUID(n,i));
            var r=new RoleRound(plan,"one",ids,rand,Map.of());
            assert r.counts.attackers()==(n<12?1:2)&&r.counts.investigators()==r.counts.attackers();
            assert plan.counts("two",n).attackers()==2&&plan.shops().get("two")==null;
            assert r.shop.prices().size()==8&&new HashSet<>(r.shop.offers(rand)).size()==3;
            var civ=ids.stream().filter(id->r.role(id)==CIVILIAN).findFirst().orElseThrow();
            var killer=ids.stream().filter(id->r.role(id)==ATTACKER).findFirst().orElseThrow();
            var officer=ids.stream().filter(id->r.role(id)==INVESTIGATOR).findFirst().orElseThrow();
            r.begin(r.combatStart());
            assert r.arrows(officer)==1&&r.launch(officer);
            r.impact(officer,null);
            r.begin(r.combatStart()+100);
            assert !r.launch(officer)&&r.bow(officer)&&r.arrows(officer)==0;
            for(int i=1;i<=21;i++){
                assert r.collect(officer)&&r.gold(officer)==i%10&&r.arrows(officer)==i/10;
            }
            for(int i=0;i<9;i++)assert r.collect(civ);
            assert r.buy(civ,RoleShop.Good.CHARM)&&r.gold(civ)==1;
            assert !r.buy(civ,RoleShop.Good.BOX)&&r.gold(civ)==1;
            for(int i=0;i<9;i++)assert r.collect(civ);
            assert r.bow(civ)&&r.gold(civ)==0;
            assert r.melee(killer,civ,1,20)&&r.settle().isEmpty()&&r.bag(civ).isEmpty();
            for(int i=0;i<29;i++)assert r.collect(civ);
            assert r.arrows(civ)==3&&r.gold(civ)==9;
            for(int i=0;i<3;i++)assert r.buy(civ,RoleShop.Good.SPEED);
            assert !r.buy(civ,RoleShop.Good.BOX)&&r.gold(civ)==3;
            assert !r.consume(civ,0,g->false)&&r.bag(civ).size()==3;
            assert r.consume(civ,0,g->true)&&r.buy(civ,RoleShop.Good.BOX);
            assert r.consume(civ,2,g->false)&&r.bag(civ).get(2)!=RoleShop.Good.BOX;
            r.drown(civ);r.settle();assert r.bag(civ).isEmpty();
            for(int i=0;i<64;i++)assert r.collect(killer);
            for(var good:RoleShop.Good.values()){
                assert r.buy(killer,good);
                if(good!=RoleShop.Good.CHARM)assert r.consume(killer,r.bag(killer).size()-1,g->true);
            }
        }
        mode.getAsJsonObject("shop").addProperty("max",11);
        try{Schema.validate(data,"1".repeat(64));throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("roles");
        var file=Files.createDirectory(root.resolve("packs")).resolve("test.zip");
        var packs=new Packs(root);
        pack(file,20);
        String result=packs.reload();
        assert packs.all().size()==1:result;
        var p=packs.all().get("private_test");
        var room=new Room(p,1);
        var plan=room.rolePlan;
        market(p);
        assert plan.drops().forCount(4).cap()==12&&plan.drops().forCount(5).cap()==20;
        assert plan.blockUse()&&plan.waterDeath().isEmpty();
        String env="{\"waterDeath\":\"你被神秘黑魔法杀死\",\"blockUse\":false}";
        pack(file,20,env,true);
        var updated=new Packs(root);updated.reload();
        var wet=RolePlan.read(updated.all().get(p.id()));
        assert !wet.blockUse()&&wet.waterDeath().equals("你被神秘黑魔法杀死");
        for(var invalid:List.of("","{}","{\"waterDeath\":\"\"}","{\"blockUse\":0}","{\"unknown\":false}")){
            pack(file,20,invalid,true);var check=new Packs(root);check.reload();assert check.all().isEmpty();
        }
        pack(file,20,env,false);updated.reload();assert !RolePlan.read(updated.all().get(p.id())).blockUse();
        String chase="{\"swordDelay\":200,\"compassTicks\":1200,\"bladeCost\":10,\"sourceTitles\":{\"lane\":\"原投影\"}}";
        pack(file,20,env,true,chase,true);updated.reload();
        var current=updated.all().get(p.id());
        var configured=RolePlan.read(current);
        var card=new MapVote.Card("lane","分区","测试","说明");
        assert configured.pursuit().title(card).equals("原投影")&&plan.pursuit().title(card).equals("分区");
        for(var mode:configured.modes().keySet()){
            var ids=java.util.stream.IntStream.range(0,8).mapToObj(i->new UUID(0,i)).toList();
            var r=new RoleRound(configured,mode,ids,new Random(31),Map.of());
            var killer=ids.stream().filter(r::sword).findFirst();
            assert killer.isEmpty();
            var a=ids.stream().filter(i->r.role(i)==ATTACKER).findFirst().orElseThrow();
            var targets=ids.stream().filter(i->r.role(i)!=ATTACKER).toList();
            var first=targets.getFirst();var second=targets.get(1);
            r.begin(199);assert !r.sword(a)&&!r.charge(a);
            r.begin(200);assert r.sword(a)&&!r.sword(first)&&r.end()==8400;
            assert !r.charge(a);
            for(int i=0;i<10;i++)assert r.collect(a);
            assert r.charge(a)&&!r.launch(a)&&r.gold(a)==10;
            r.begin(220);assert r.launch(a)&&r.gold(a)==0&&!r.launch(a);
            r.impact(a,null);r.begin(380);assert !r.charge(a);
            assert r.melee(a,first,3,13);
            r.begin(392);assert !r.melee(a,second,2,13);
            r.begin(393);assert r.melee(a,second,2,13);
            r.begin(7199);assert !r.tracking(a);
            r.begin(7200);assert r.tracking(a)&&!r.tracking(first);
            assert r.nearest(a,i->r.role(i)==ATTACKER?0:i.equals(first)?1:4).equals(first);
            assert r.nearest(a,i->i.equals(second)?1:2).equals(second);
            r.leave(second);assert r.nearest(a,i->i.equals(first)?1:2).equals(first);
            assert r.nearest(a,i->Double.POSITIVE_INFINITY)==null;
            r.begin(8399);assert r.tracking(a);
            r.begin(8400);assert !r.tracking(a);
        }
        for(var bad:List.of(chase.replace("200,","201,"),chase.replace("1200","8201"),"{}",chase.replace("lane","!"),chase.replace("10,","0,"))){
            pack(file,20,env,true,bad,true);updated.reload();assert updated.all().get(p.id()).hash().equals(current.hash());
            var refused=new Packs(root);refused.reload();assert refused.all().isEmpty();
        }
        pack(file,20,env,true,chase,false);updated.reload();assert updated.all().get(p.id()).hash().equals(current.hash());
        pack(file,1);packs.reload();assert packs.all().get(p.id()).hash().equals(p.hash());
        var cold=new Packs(root);cold.reload();assert cold.all().isEmpty();
        Files.delete(file);Files.delete(file.getParent());Files.delete(root);
        var random=new Random(12);
        for(var mode:plan.modes().keySet())for(int n=plan.modes().get(mode).minimum();n<=24;n++){
            var ids=java.util.stream.IntStream.range(0,n).mapToObj(i->new UUID(0,i)).toList();
            var r=new RoleRound(plan,mode,ids,random,Map.of());
            var attackers=ids.stream().filter(id->r.role(id)==ATTACKER).toList();
            var investigators=ids.stream().filter(id->r.role(id)==INVESTIGATOR).toList();
            var civ=ids.stream().filter(id->r.role(id)==CIVILIAN).findFirst().orElseThrow();
            var water=new RoleRound(wet,mode,ids,new Random(15),Map.of());
            water.begin(1);
            for(var id:ids){assert water.drown(id)&&!water.drown(id);}
            assert water.settle().size()==ids.size()&&water.outcome==RoleRound.Outcome.DRAW;
            assert !water.drown(ids.getFirst());
            var a=attackers.getFirst();var d=investigators.getFirst();
            assert attackers.size()==plan.modes().get(mode).attackers()&&investigators.size()==attackers.size();
            assert !r.visible(civ,d)&&!r.visible(d,a)&&r.visible(a,attackers.getLast());
            if(investigators.size()>1)assert !r.visible(d,investigators.getLast());
            r.begin(299);assert !r.melee(a,d,1)&&!r.launch(d);
            for(int i=1;i<=20;i++){
                boolean had=r.bow(civ);
                assert r.collect(civ);
                assert r.gold(civ)==i%10&&r.arrows(civ)==i/10;
                assert r.pickupNotice(civ,false,had).contains("补箭")== (i==20);
                assert r.pickupNotice(civ,false,had).contains("兑换弓箭")== (i==10);
            }
            assert r.bow(civ)&&r.gold(civ)==0&&r.arrows(civ)==2;
            r.begin(300);assert !r.melee(a,d,3.01)&&r.melee(a,d,3)&&!r.melee(a,civ,1);
            assert r.launch(civ)&&r.bow(civ)&&r.gold(civ)==0&&r.arrows(civ)==1;
            assert !r.launch(civ)&&r.arrows(civ)==1;
            assert r.launch(d)&&r.arrows(d)==0;
            r.impact(d,null);
            r.impact(civ,null);
            assert r.settle().equals(List.of(d))&&r.inherit(civ,d)&&r.gold(civ)==0&&!r.inherit(civ,d);
            assert r.arrows(civ)==1&&r.launch(civ)&&r.bow(civ)&&r.arrows(civ)==0;
            r.impact(civ,null);
            assert r.charge(a)&&!r.launch(a);
            r.begin(320);assert r.launch(a)&&!r.melee(a,civ,1);r.impact(a,null);
            r.begin(420);assert !r.launch(civ)&&r.bow(civ)&&r.arrows(civ)==0;
            for(int i=0;i<10;i++)assert r.collect(civ);
            assert r.arrows(civ)==1&&r.gold(civ)==0;
            r.begin(4500);assert r.guide();
            r.begin(5100);
            for(var id:ids)if(r.alive(id))r.hazard(id);
            assert r.reveal(Map.of()).isEmpty();
            r.settle();assert r.outcome==RoleRound.Outcome.DRAW;
            assert r.reveal(Map.of(civ,"接任",d,"原侦探")).contains("原侦探")&&r.reveal(Map.of(civ,"接任")).contains("接任");
            var next=new RoleRound(plan,mode,ids,random,Map.of());
            next.begin(300);
            var officer=ids.stream().filter(id->next.role(id)==INVESTIGATOR).findFirst().orElseThrow();
            var innocent=ids.stream().filter(id->next.role(id)==CIVILIAN).findFirst().orElseThrow();
            assert next.launch(officer);next.impact(officer,innocent);
            assert next.settle().size()==2;
            next.begin(5100);next.settle();assert next.won(officer)&&next.won(innocent);
        }
        System.out.println("RoleRoundCheck PASS");
    }
}
