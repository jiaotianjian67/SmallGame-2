package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.zip.*;
import java.util.function.Consumer;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class TimedArenaCheck {
    private static void reject(JsonObject data,Consumer<JsonObject> change){
        var copy=data.deepCopy();
        change.accept(copy);
        try{Schema.validate(copy,"bad");throw new AssertionError(copy);}
        catch(IllegalArgumentException expected){}
    }
    private static JsonObject grant(JsonObject data){
        return data.getAsJsonObject("rules").getAsJsonArray("modes").get(1).getAsJsonObject().getAsJsonObject("grant");
    }
    public static void main(String[] args)throws Exception{
        for(int y=-64;y<320;y++)assert Arenas.crossSection(y)==(Math.floorDiv(y,16)!=Math.floorDiv(y-1,16));
        var data=ArenaGeometryCheck.sample(16,20).data().deepCopy();
        var m=data.getAsJsonObject("manifest");
        for(String key:new String[]{"id","alias"})m.addProperty(key,"course_sample");
        m.addProperty("name","接口测试场");
        m.addProperty("description","计时与场地验收");
        m.addProperty("countdown",2);
        for(String key:new String[]{"items:timed","room:modes","items:knockback_snowball","items:double_jump_feather"})
            m.getAsJsonArray("requires").add(key);
        var arena=data.getAsJsonObject("arena");
        arena.addProperty("layers",20);
        arena.addProperty("outerMargin",3);
        var rules=data.getAsJsonObject("rules");
        rules.addProperty("end","lastAlive");
        rules.add("modes",Schema.parse("""
            [{"id":"classic","label":"经典"},{"id":"party","label":"派对","grant":{
               "pool":["knockback_snowball","double_jump_feather"],"intervalTicks":400}}]
            """));
        var step=rules.getAsJsonArray("events").get(0).getAsJsonObject();
        step.getAsJsonArray("actions").get(0).getAsJsonObject().addProperty("delay",180);
        reject(data,d->d.getAsJsonObject("arena").addProperty("size",9));
        for(String key:new String[]{"radius","maxLayers","outerMargin","layers"})
            reject(data,d->d.getAsJsonObject("arena").addProperty(key,21));
        for(int i:new int[]{1,2})reject(data,d->d.getAsJsonObject("manifest").getAsJsonArray("requires").remove(i));
        reject(data,d->d.getAsJsonObject("rules").getAsJsonArray("events").get(0).getAsJsonObject().remove("when"));
        reject(data,d->d.getAsJsonObject("rules").getAsJsonArray("events").get(0).getAsJsonObject().getAsJsonArray("actions").remove(0));
        for(int n:new int[]{0,19,72001})reject(data,d->grant(d).addProperty("intervalTicks",n));
        reject(data,d->grant(d).addProperty("from",1));
        reject(data,d->grant(d).getAsJsonArray("pool").set(1,grant(d).getAsJsonArray("pool").get(0)));
        Path root=Path.of("build/api5");
        Files.createDirectories(root.resolve("packs"));
        Path file=root.resolve("packs/course_sample.zip");
        try(var zip=new ZipOutputStream(Files.newOutputStream(file))){
            for(var entry:data.entrySet()){
                zip.putNextEntry(new ZipEntry(entry.getKey()+".json"));
                zip.write(entry.getValue().toString().getBytes(UTF_8));
                zip.closeEntry();
            }
        }
        Files.copy(file,root.resolve("course_sample.zip"),StandardCopyOption.REPLACE_EXISTING);
        var loader=new Packs(root);
        loader.reload();
        String id="course_sample";
        var old=new Room(loader.all().get(id),1);
        assert old.selectedMode().intervalTicks()==0;
        for(String edit:new String[]{"arena.layers \"players * 2\"","arena.radius 12","arena.maxLayers 10",
                "arena.outerMargin 2","rules.modes.1.grant.intervalTicks 600"})
            assert loader.edit(id,"set",edit).contains("已修改");
        assert loader.edit(id,"validate","").contains("通过");
        loader.edit(id,"save","");
        var next=new Room(loader.all().get(id),2);
        assert next.modes.get(1).intervalTicks()==600 && old.modes.get(1).intervalTicks()==400;
        assert Schema.effectiveLayers(next.pack.data().getAsJsonObject("arena"),8)==10;
        assert Schema.effectiveLayers(next.pack.data().getAsJsonObject("arena"),2)==4;
        assert !old.unavailable(next.pack).isEmpty();
        System.out.println("TimedArenaCheck PASS validation, commands, revision isolation");
    }
}
