package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;
import net.minecraft.world.phys.Vec3;
import static io.github.jiaotianjian67.smallgame.Api.*;

// 离线检查交付包。与核心同包仅为访问测试入口，不编入 ZIP。
public final class SnowFightCheck {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    static UUID id(int i) { return new UUID(0,i); }
    static int lowerLayers(Pack p) {
        return switch(p.version()) {
            case "1.0.0" -> 0;
            case "1.1.0", "1.1.1", "1.2.0" -> 8;
            default -> throw new IllegalArgumentException(p.version());
        };
    }
    static void verifyBoard(Pack pack, int n) {
        var players = new ArrayList<UUID>();
        for(int i=1;i<=n;i++) players.add(id(i));
        int radius = Math.max(12,(int)Math.round(12*Math.sqrt(n/8.0)));
        for(int seed=0;seed<8;seed++) {
            var game = new Game(pack,players,10,seed);
            var b = game.board();
            check(b.layers()==1 && b.radius()==radius && b.outerMargin()==3,"shape "+n);
            var cover = game.cover();
            int lower=lowerLayers(pack);
            check(cover.cooldownTicks()==(lower==0?8:0),"harvest cooldown");
            var seen = new HashSet<Integer>();
            int count=0;
            for(int x=-radius;x<=radius;x++) for(int z=-radius;z<=radius;z++) {
                if(x*x+z*z>radius*radius) continue;
                count++;
                Pos p = new Pos(x,0,z);
                int h = cover.layers(p);
                check(h>=lower+1 && h<=lower+8 && b.cells().containsKey(p),"gap");
                seen.add(h);
                for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++) {
                    int other = cover.layers(new Pos(x+dx,0,z+dz));
                    check(other==0 || Math.abs(h-other)<=2,"slope");
                }
            }
            check(b.cells().size()==count && seen.size()==8,"area or variation");
            game.rebase(100);
            check(game.deadline()==2500 && game.fields(id(1)).get(1).value().equals(n+" / "+n),"clock and HUD");
            game.tick(2499,Map.of(),null);
            check(!game.done() && game.score(id(1))==2399,"early timeout");
            game.tick(2500,Map.of(),null);
            check(game.done() && game.winner()==null,"timeout tie");
        }
    }
    static Room start(Pack pack,int slot) {
        var room = new Room(pack,slot);
        for(int i=1;i<=16;i++) {
            room.add(id(i),"P"+i,pack);
            room.ready(id(i),true,0);
        }
        check(room.countdown==100 && room.unavailable(pack).equals("已满"),"countdown and capacity");
        room.begin(100);
        return room;
    }
    static void verifyHarvest(Pack pack) {
        var r=start(pack,1);
        var other=start(pack,2);
        var player=id(1);
        var belt=r.belt(player);
        check(r.isTool(player,0) && belt.count(1)==8 && belt.total()==8 && r.nextGrant(player)==0,"start");
        check(!r.grantItems(140) && !r.grantItems(180) && belt.total()==8,"passive refill");
        var cover=r.game.cover();
        int removed=0;
        int batch=pack.version().equals("1.2.0")?2:1;
        int exposed=0;
        for(var p:r.game.board().cells().keySet()) {
            int before=other.game.cover().layers(p);
            int initial=cover.layers(p), actions=0;
            for(int h=initial;h>0;h-=batch) {
                int next=Math.max(0,h-batch);
                check(cover.harvest(p,value->check(value==next,"write")) && cover.layers(p)==next,"thickness");
                for(int i=0;i<h-next;i++) r.harvested(player);
                actions++;
                removed+=h-next;
                if(h>8 && next<=8) exposed++;
                int total=Math.min(112,8+2*removed);
                check(belt.total()==total,"harvest yield");
                check(belt.count(1)==Math.min(16,total) && belt.count(2)==Math.clamp(total-16,0,16),"stack");
            }
            check(actions==(initial+batch-1)/batch,"actions per cell");
            check(!cover.harvest(p,v->{throw new AssertionError("duplicate");}),"empty");
            check(other.game.cover().layers(p)==before,"room isolation");
        }
        check(exposed==(lowerLayers(pack)>0?901:0),"missing transition to lower surface");
        check(removed>52 && other.belt(player).total()==8,"overflow and other room");
        for(int i=1;i<=7;i++) check(belt.count(i)==16,"full stack");
        check(belt.consume(7,200) && belt.count(7)==15 && !belt.consume(0,206),"selected slot");
        r.harvested(player);
        check(belt.total()==112 && belt.count(7)==16,"one space");
        r.game.tick(2300,Map.of(player,new Foot(0,-2.1,0,false)),null);
        r.grantItems(2300);
        check(!r.game.alive(player) && r.belt(player)==null && r.game.board().radius()==17,"elimination");
        check(r.game.board().cells().keySet().stream().allMatch(p->cover.layers(p)==0),"refill");
        check(r.finish() && !r.finish() && other.belt(player).total()==8,"finish once");
        other.finish();
    }
    static void flights(Pack pack) {
        var r=start(pack,1);
        var eye=new Vec3(512.5,162,.5);
        var speed=new Vec3(1.3,0,0);
        for(int slot:new int[]{0,2,8}) check(!r.items.launch(r,id(1),slot,101,eye,speed),"invalid slot");
        for(int t:new int[]{101,106,107,113}) for(var p:r.members.keySet())
            check(r.items.launch(r,p,1,t,eye,speed)==(t==101||t==107),"flight "+t);
        for(var p:r.members.keySet()) check(r.belt(p).total()==6,"charge");
        r.offlineItems(id(2));
        check(r.belt(id(2)).total()==0,"disconnect");
        r.finish();
        check(r.belt(id(1))==null,"cleanup");
    }
    public static void main(String[] args) throws Exception {
        String version=System.getProperty("snowfight.version","1.0.0");
        check(Set.of("1.0.0","1.1.0","1.1.1","1.2.0").contains(version),"unknown release");
        var zip=Path.of("releases",version,"snowfight.zip");
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip)));
        check(Files.readString(zip.resolveSibling("SHA256SUMS.txt")).strip().equalsIgnoreCase(hash+"  snowfight.zip"),"digest");
        if(version.equals("1.0.0")) check(hash.equals("056b0ff6e011a206b5eaa3bcc74b704f248db6d83e132f32d6028a95929dbd73"),"archived 1.0.0 changed");
        try(var z=new ZipFile(zip.toFile())) {
            check(z.size()==4,"archive");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                check(z.getEntry(name)!=null,name);
            }
        }
        Path root=Files.createTempDirectory(Path.of("checks"),"verify-");
        Path dir=Files.createDirectory(root.resolve("packs"));
        var snow=dir.resolve("snowfight.zip");
        try {
            Files.copy(zip,snow);
            for(int i=0;i<args.length;i++) Files.copy(Path.of(args[i]),dir.resolve("sample"+i+".zip"));
            var loader=new Packs(root);
            System.out.println(loader.reload());
            check(loader.all().keySet().equals(Set.of("snowfight","colorparty","tntrun")),"catalog");
            Pack pack=loader.all().get("snowfight");
            check(pack.hash().equals(hash) && pack.min()==2 && pack.max()==16 && pack.alias().equals("snowfight")
                && pack.version().equals(version),"identity");
            for(int n=2;n<=16;n++) verifyBoard(pack,n);
            verifyHarvest(pack);
            flights(pack);
            for(int t:new int[]{1,2400}) for(boolean both:List.of(false,true)){
                var g=new Game(pack,List.of(id(1),id(2)),0,42);
                var fall=new Foot(0,-2.01,0,false);
                g.tick(t,both?Map.of(id(1),fall,id(2),fall):Map.of(id(1),fall),null);
                check(Objects.equals(g.winner(),both?null:id(2)),"fall priority");
                boolean continued=!both && t<2400 && !Boolean.getBoolean("snowfight.legacyDuel");
                check(g.done()!=continued,"duel settlement timing");
                if(continued){
                    g.tick(t+1,Map.of(id(2),fall),null);
                    check(g.done() && id(2).equals(g.winner()),"locked winner fell");
                    var timeout=new Game(pack,List.of(id(1),id(2)),0,42);
                    timeout.tick(t,Map.of(id(1),fall),null);
                    timeout.tick(2400,Map.of(),null);
                    check(timeout.done() && id(2).equals(timeout.winner()),"locked winner timeout");
                }
            }
            var trio=new Game(pack,List.of(id(1),id(2),id(3)),0,42);
            var below=new Foot(0,-2.01,0,false);
            trio.tick(1,Map.of(id(1),below),null);
            check(!trio.done() && trio.winner()==null,"two survivors");
            trio.tick(2,Map.of(id(2),below),null);
            check(trio.done() && id(3).equals(trio.winner()),"trio settlement");
            Files.writeString(snow,"broken");
            loader.reload();
            check(loader.all().get("snowfight").hash().equals(hash),"rollback");
            Files.delete(snow);
            loader.reload();
            check(loader.all().keySet().equals(Set.of("colorparty","tntrun")),"uninstall");
            System.out.println("PASS "+hash+" 120 boards, harvest, 16x2 flights, timeout, falls, rollback, uninstall");
        } finally {
            Files.deleteIfExists(snow);
            for(int i=0;i<args.length;i++) Files.deleteIfExists(dir.resolve("sample"+i+".zip"));
            Files.delete(dir);
            Files.delete(root);
        }
    }
}
