package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class CapabilitiesCheck {
    private static JsonObject fixture() throws Exception {
        return Schema.parse("""
          {"manifest":{"format":1,"id":"tiles_sample","alias":"tiles_sample","name":"图案测试","version":"1.0.0",
            "mode":"测试","description":"公共接口验证","icon":"minecraft:stone","min":2,"max":4,
            "countdown":2,"grace":10,"level":"L1","requires":["core:1","arena:patterns","rules:exclude_previous",
            "room:modes","items:knockback_snowball","views:hotbar"],"optional":[],"depends":[]},
           "arena":{"size":17,"layers":1,"spacing":5,"palette":{"red_wool":"红","lime_wool":"绿","blue_wool":"蓝"}},
           "views":{"title":"图案测试","goal":"看目标","hotbar":"target","fields":[{"id":"target","label":"目标"},
            {"id":"alive","label":"人数"},{"id":"time","label":"时间"}],"buttons":[]},
           "rules":{"modes":[{"id":"base","label":"基础"},{"id":"push","label":"道具",
             "grant":{"item":"knockback_snowball","from":1,"every":2}}],
            "variables":{},"events":[
            {"on":"start","actions":[{"op":"choose","patterns":["checker"],"excludePrevious":true},
                {"op":"timer","event":"cycle","after":100,"show":true}]},
            {"on":"cycle","actions":[{"op":"choose","patterns":["stripes","rings"],"excludePrevious":true,"sparseFrom":3},
                {"op":"timer","event":"cycle","after":100,"show":true}]},
            {"on":"fall","actions":[{"op":"eliminate"}]}],"end":"lastAlive","tie":"none"}}
          """).getAsJsonObject();
    }
    private static JsonArray modes(JsonObject d){return d.getAsJsonObject("rules").getAsJsonArray("modes");}
    private static JsonObject grant(JsonObject d){return modes(d).get(1).getAsJsonObject().getAsJsonObject("grant");}
    private static JsonArray actions(JsonObject d){
        return d.getAsJsonObject("rules").getAsJsonArray("events").get(0).getAsJsonObject().getAsJsonArray("actions");
    }
    private static JsonObject choice(JsonObject d){return actions(d).get(0).getAsJsonObject();}
    private static void reject(Consumer<JsonObject> mutate) throws Exception{
        var d=fixture();mutate.accept(d);
        try{Schema.validate(d,"bad");throw new AssertionError("accepted invalid declaration "+d);}
        catch(IllegalArgumentException expected){}
    }
    private static void write(Path path,JsonObject data) throws IOException{
        try(var z=new ZipOutputStream(Files.newOutputStream(path))){
            for(String key:List.of("manifest","rules","arena","views")){
                z.putNextEntry(new ZipEntry(key+".json"));z.write(data.get(key).toString().getBytes(UTF_8));z.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        var session=new Platform.Session();
        assert session.acceptUse(78) && !session.acceptUse(78) && !session.acceptUse(4);
        session.resetUse();
        assert session.acceptUse(1) && !session.acceptUse(1);
        var d=fixture();
        Schema.validate(d,"good");
        for(int n=1;n<=5;n++){
            int index=n;reject(j->j.getAsJsonObject("manifest").getAsJsonArray("requires").remove(index));
        }
        reject(j->grant(j).addProperty("from",0));
        reject(j->grant(j).addProperty("every",-1));
        reject(j->grant(j).addProperty("item","unlisted"));
        reject(j->modes(j).add(modes(j).get(1).deepCopy()));
        reject(j->choice(j).addProperty("excludePrevious","false"));
        reject(j->choice(j).addProperty("sparseFrom",0));
        reject(j->choice(j).getAsJsonArray("patterns").add("checker"));
        reject(j->choice(j).getAsJsonArray("patterns").add("unknown"));
        reject(j->choice(j).remove("patterns"));
        reject(j->actions(j).add(choice(j).deepCopy()));
        reject(j->j.getAsJsonObject("arena").addProperty("layers",2));
        Path root=Path.of("build","api3");
        var file=Files.createDirectories(root.resolve("packs")).resolve("tiles_sample.zip");
        write(file,d);
        var loader=new Packs(root);loader.reload();
        var original=Objects.requireNonNull(loader.all().get("tiles_sample"));
        var room=new Room(original,1);
        UUID a=new UUID(1,2),b=new UUID(2,3);
        room.add(a,"A",original);room.add(b,"B",original);room.selectMode(a,"push");
        room.ready(a,true,0);room.ready(b,true,0);room.begin(room.countdown);room.grantItems();
        assert room.hasItem(a)&&room.hasItem(b);
        grant(d).addProperty("from",99);
        write(file,d);loader.reload();
        var latest=loader.all().get(original.id());
        assert !latest.hash().equals(original.hash())&&room.selectedMode().from()==1;
        assert new Room(latest,2).modes.get(1).from()==99;
        grant(d).addProperty("from",0);write(file,d);loader.reload();
        assert loader.all().get(original.id()).hash().equals(latest.hash());
        write(file,fixture());
        System.out.println("CapabilitiesCheck PASS: declarations, invalid input, pinned modes and bad reload");
    }
}
