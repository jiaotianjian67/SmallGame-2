package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class PacksCheck {
    static int checks;
    static void ok(boolean test,String msg) {
        if(!test) throw new AssertionError(msg);
        checks++;
    }

    static void pack(Path dir,String name,String modify,String value) throws Exception {
        try(var out=new ZipOutputStream(Files.newOutputStream(dir.resolve(name+".zip")))) {
            for(String file:Schema.PARTS) {
                String json=Files.readString(Path.of("examples",name,file+".json"));
                out.putNextEntry(new ZipEntry(file+".json"));
                out.write(json.replace(modify,value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
    }

    static final class Stub implements Effects {
        final List<UUID> tills=new ArrayList<>();
        public void till(UUID id,Pos pos){tills.add(id);}
        int particles,flushes;
        public void flushRemovals(){flushes++;}
        final Set<Pos> erased=new HashSet<>();
        public void particle(Pos pos) {particles++;}
        public void block(Pos pos,String id) {
            if(id.equals("minecraft:air")) erased.add(pos); else erased.remove(pos);
        }
    }

    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("sg-test-");
        Path dir=root.resolve("packs");
        Packs p=new Packs(root);
        p.reload();
        ok(p.all().isEmpty(),"empty");
        pack(dir,"TNTRun","!","!");
        System.out.println(p.reload());
        Pack a=p.all().get("tntrun");
        ok(a!=null,"first pack");
        List<UUID> ids=new ArrayList<>();
        for(int i=0;i<8;i++) ids.add(new UUID(0,i));
        for(int n:List.of(2,5,8))
            ok(new Game(a,ids.subList(0,n),10,123).board().layers()==2*n,"layers");
        List<UUID> two=ids.subList(0,2);
        UUID u=two.getFirst(),v=two.getLast();
        Stub fx=new Stub();
        Game old=new Game(a,two,10,0);
        ok(old.board().underlay().equals("tnt") && old.hotbarTarget().isEmpty(),"backing and no target");
        for(int y=0;y>-20;y-=5){
            Set<String> materials=new HashSet<>();
            for(var e:old.board().cells().entrySet()) if(e.getKey().y()==y) materials.add(e.getValue());
            ok(materials.equals(Set.of("minecraft:sand","minecraft:gravel")),"mixed layer "+y);
        }
        var legacy=a.data();
        legacy.getAsJsonObject("manifest").getAsJsonArray("requires").remove(1);
        var floor=legacy.getAsJsonObject("arena");
        floor.remove("underlay");
        try {
            Schema.validate(legacy,"bad");
            throw new AssertionError("gravity without support");
        } catch(IllegalArgumentException expected){ok(expected.getMessage().contains("地板"),"gravity check");}
        floor.add("palette",Schema.parse("{\"sandstone\":\"砂岩\"}"));
        var single=new Game(Schema.validate(legacy,"legacy"),two,10,0);
        ok(single.board().underlay().isEmpty() && single.board().layers()==4,"legacy single layer material");
        var walking=Map.of(u,new Foot(0.5,1,0.5,true),v,new Foot(0.5,1,0.5,true));
        old.tick(11,walking,fx);
        old.tick(18,walking,fx);
        ok(fx.erased.isEmpty()&&fx.particles==1&&fx.flushes==0,"dedup and no empty flush");
        old.tick(19,walking,fx);
        ok(fx.erased.equals(Set.of(new Pos(0,0,0)))&&fx.flushes==1,"delay");
        var fallen=new Foot(0,-100,0,false);
        old.tick(20,Map.of(u,fallen),fx);
        ok(!old.done()&&v.equals(old.winner())&&old.score(u)==10,"duel winner locked");
        old.tick(45,Map.of(v,fallen),fx);
        ok(old.done()&&v.equals(old.winner())&&old.score(v)==35&&old.score(u)==10,"challenge final fall");
        old.quit(v,46);
        ok(v.equals(old.winner())&&old.score(v)==35,"immutable result");
        pack(dir,"ColorParty","!","!");
        System.out.println(p.reload());
        ok(p.all().size()==2,"hot load");
        Game b=new Game(p.all().get("colorparty"),two,1,0);
        fx=new Stub();
        ok(b.deadline()==121,"deadline");
        var color=b.fields(u).getFirst().icon();
        ok(color.equals("minecraft:"+b.hotbarTarget()),"target follows field");
        var legacyColor=p.all().get("colorparty").data();
        legacyColor.getAsJsonObject("manifest").getAsJsonArray("requires").remove(1);
        try {
            Schema.validate(legacyColor,"bad");
            throw new AssertionError("missing hotbar capability");
        } catch(IllegalArgumentException expected){ok(expected.getMessage().contains("views:hotbar"),"capability check");}
        legacyColor.getAsJsonObject("views").remove("hotbar");
        ok(new Game(Schema.validate(legacyColor,"legacy"),two,1,0).hotbarTarget().isEmpty(),"legacy views");
        b.tick(121,Map.of(),fx);
        var missing=fx.erased;
        ok(!missing.isEmpty()&&b.board().cells().entrySet().stream().allMatch(e->e.getValue().equals(color)!=missing.contains(e.getKey())),"filter");
        b.tick(161,Map.of(),fx);
        ok(fx.erased.isEmpty()&&b.deadline()==271,"restore/faster");
        ok(b.fields(u).getFirst().icon().equals("minecraft:"+b.hotbarTarget()),"new target follows field");
        b.tick(162,Map.of(u,fallen,v,fallen),fx);
        ok(b.done()&&b.winner()==null,"draw");
        ok(b.hotbarTarget().isEmpty(),"clear finished target");
        p.edit("tntrun","set","arena.spacing 7");
        p.edit("tntrun","set","arena.layers 6");
        p.edit("tntrun","set","views.title \"New\"");
        p.edit("tntrun","set","views.buttons.0.action \"room\"");
        p.edit("tntrun","set","views.fields [{\"id\":\"time\",\"label\":\"t\"},{\"id\":\"alive\",\"label\":\"a\"},{\"id\":\"target\",\"label\":\"g\"}]");
        ok(p.edit("tntrun","validate","").contains("通过"),"validate");
        ok(p.edit("tntrun","save","").contains("已保存"),"save");
        Game newer=new Game(p.all().get("tntrun"),two,10,0);
        ok(newer.board().layers()==6 && old.board().layers()==4 && !old.title().equals(newer.title())
                && newer.board().spacing()==7 && old.board().spacing()==5,"pinned");
        ArenaGeometry.validate(newer.board());
        var six=new Stub();
        for(int i=0;i<6;i++){
            var foot=new Foot(.5,1-7*i,.5,true);
            newer.tick(11+i,Map.of(u,foot,v,foot),six);
        }
        newer.tick(24,Map.of(),six);
        ok(six.erased.size()==6&&six.flushes==1&&six.erased.contains(new Pos(0,-35,0)),"6x7 flush");
        ok(newer.fields(u).getFirst().id().equals("time")&&newer.buttons().getFirst().action().equals("room"),"ui changes");
        p.edit("tntrun","set","rules.end {\"type\":\"survival\",\"timeout\":60}");
        p.edit("tntrun","set","views.fields.0 {\"id\":\"time\",\"label\":\"t\",\"region\":\"left\",\"icon\":\"minecraft:clock\",\"visible\":\"alive\"}");
        p.edit("tntrun","set","views.fields.1 {\"id\":\"alive\",\"label\":\"a\",\"visible\":\"eliminated\"}");
        ok(p.edit("tntrun","save","").contains("已保存"),"timed survival draft");
        Game timed=new Game(p.all().get("tntrun"),ids.subList(0,3),10,0);
        var visible=timed.fields(u);
        ok(visible.size()==2&&visible.getFirst().region().equals("left")&&visible.getFirst().icon().equals("minecraft:clock"),"live projection");
        timed.tick(11,Map.of(u,fallen),fx);
        ok(timed.fields(u).size()==2&&timed.fields(u).getFirst().id().equals("alive")&&timed.fields(u).getFirst().region().equals("right"),"eliminated projection");
        ok(timed.fields(v).equals(visible),"per-player visibility");
        timed.tick(69,Map.of(),fx);
        ok(!timed.done()&&timed.deadline()==70,"before timeout");
        timed.tick(70,Map.of(),fx);
        ok(timed.done()&&timed.winner()==null&&timed.deadline()==0&&timed.score(v)==60,"tied survivors");
        Game duel=new Game(p.all().get("tntrun"),two,10,0);
        duel.tick(11,Map.of(v,fallen),fx);
        ok(!duel.done()&&u.equals(duel.winner()),"locked before timeout");
        duel.tick(70,Map.of(),fx);
        ok(duel.done()&&u.equals(duel.winner())&&duel.score(u)==60,"challenge timeout");
        Game sameTick=new Game(p.all().get("tntrun"),two,10,0);
        sameTick.tick(70,Map.of(v,fallen),fx);
        ok(sameTick.done()&&u.equals(sameTick.winner()),"fall on final tick");
        for(String bad:List.of("rules.end.timeout 0","views.fields.0.region \"center\"","views.fields.0.visible \"none\"","views.fields.0.icon \"bad\"")){
            p.edit("tntrun","set",bad);
            ok(p.edit("tntrun","validate","").contains("失败"),"invalid "+bad);
            p.edit("tntrun","discard","");
        }
        for(String bad:List.of("arena.spacing 3","arena.spacing 8","arena.underlay \"stone\"")){
            p.edit("tntrun","set",bad);
            ok(p.edit("tntrun","validate","").contains("失败"),"invalid "+bad);
            p.edit("tntrun","discard","");
        }
        p.edit("tntrun","set","arena.layers 17");
        ok(p.edit("tntrun","save","").contains("失败"),"invalid draft");
        p.edit("tntrun","discard","");
        var hash=p.all().get("tntrun").hash();
        Files.writeString(dir.resolve("TNTRun.zip"),"not zip");
        pack(dir,"ColorParty","1.0.1","1.0.2");
        System.out.println(p.reload());
        ok(p.all().get("tntrun").hash().equals(hash)&&p.all().get("colorparty").version().equals("1.0.2"),"independent update");
        pack(dir,"ColorParty","\"depends\": []","\"depends\": [\"tntrun\"]");
        p.reload();
        ok(p.all().get("colorparty").version().equals("1.0.2"),"dependency rollback");
        pack(dir,"TNTRun","players * 2","players * 3");
        p.reload();
        ok(p.all().get("tntrun").hash().equals(hash),"expression bounds");
        pack(dir,"TNTRun","core:1","future:2");
        p.reload();
        ok(p.all().get("tntrun").hash().equals(hash),"capability missing");
        try(var zip=new ZipOutputStream(Files.newOutputStream(dir.resolve("TNTRun.zip")))){
            zip.putNextEntry(new ZipEntry("../bad"));
        }
        p.reload();
        ok(!Files.exists(root.resolve("bad")) && p.all().get("tntrun").hash().equals(hash),"path");
        Files.delete(dir.resolve("TNTRun.zip"));
        Files.delete(dir.resolve("ColorParty.zip"));
        p.reload();
        ok(p.all().isEmpty(),"unload");
        Files.delete(dir.resolve("TNTRun.zip.bak"));
        Files.delete(dir);
        Files.delete(root);
        System.out.println("PacksCheck PASS "+checks);
    }
}
