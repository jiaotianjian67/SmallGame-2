package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

public final class RoleRoundCheck {
    static void pack(Path file,int cap)throws Exception{pack(file,cap,"",false);}
    static void pack(Path file,int cap,String env,boolean declare)throws Exception{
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
            for(int i=0;i<20;i++)assert r.collect(civ);
            assert r.bow(civ)&&r.gold(civ)==10&&!r.spend(civ,1,()->false)&&r.gold(civ)==10;
            r.begin(300);assert !r.melee(a,d,3.01)&&r.melee(a,d,3)&&!r.melee(a,civ,1);
            assert r.launch(civ)&&r.bow(civ)&&r.gold(civ)==0;
            r.impact(civ,null);
            assert r.settle().equals(List.of(d))&&r.inherit(civ,d)&&r.gold(civ)==10&&!r.inherit(civ,d);
            assert r.charge(a)&&!r.launch(a);
            r.begin(320);assert r.launch(a)&&!r.melee(a,civ,1);r.impact(a,null);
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
