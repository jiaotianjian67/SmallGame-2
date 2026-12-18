package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

// Temporary fixtures only. No class or test ZIP is distributed as an L1 pack.
public final class CoreProbe {
    // Only test fixtures reach the filesystem. Never distribute a placeholder arena.
    static byte[] archive(Path src) throws IOException {
        var names=List.of("arena.json","manifest.json","rules.json","views.json");
        try(var files=Files.list(src)){
            if(!files.map(p->p.getFileName().toString()).sorted().toList().equals(names))
                throw new IOException("unexpected source entries");
        }
        var bytes=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(bytes)){
            for(String name:names){
                Path p=src.resolve(name);
                if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>32768)
                    throw new IOException(name);
                String body=Files.readString(p).replace("\r\n","\n");
                if(body.isBlank()||body.startsWith("\uFEFF")||body.contains("\r"))
                    throw new IOException(name);
                var entry=new ZipEntry(name);
                entry.setTimeLocal(java.time.LocalDateTime.of(2024,1,1,0,0));
                zip.putNextEntry(entry);
                zip.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    static void reject(Path dir) throws IOException {
        try {archive(dir);throw new AssertionError("unsafe staging");}
        catch(IOException expected){
            if(!"unexpected source entries".equals(expected.getMessage()))throw expected;
        }
    }
    static void write(Path out, Path source, String arena, String views) throws Exception {
        try (var zip=new ZipOutputStream(Files.newOutputStream(out))) {
            for (String key : List.of("manifest","arena","rules","views")) {
                var name=key+".json";
                var content=switch(key) {
                    case "arena" -> arena;
                    case "views" -> views;
                    default -> Files.readString(source.resolve(name));
                };
                var entry=new ZipEntry(name);
                entry.setTime(1704067200000L);
                zip.putNextEntry(entry);
                zip.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]), root=Path.of("fixture");
        var src=dir.resolve("model/legacy");
        var packs=Files.createDirectories(root.resolve("packs"));
        try(var f=Files.list(Path.of(args[1]))) {
            for(var p:f.filter(p->p.toString().endsWith(".zip")).toList()) Files.copy(p,packs.resolve(p.getFileName()));
        }
        int original;
        try(var files=Files.list(packs)){original=(int)files.count();}
        assert original>=4;
        var loader=new Packs(root);
        String status=loader.reload();
        assert loader.all().size()==original:status;
        Path file=packs.resolve("test-only.zip");
        String views=Files.readString(src.resolve("views.json"));
        String flat="""
            {"size":17,"layers":1,"spacing":4,"palette":{"stone":"测试地板"}}
            """;
        Files.write(file,archive(src));
        status=loader.reload();
        assert loader.all().size()==original && !loader.all().containsKey("luckypillars"):status;
        System.out.println("PASS pre-island core rejects incompatible pack");
        var staging=Files.createDirectory(Path.of("stage"));
        for(var name:List.of("manifest.json","views.json","rules.json"))
            Files.copy(src.resolve(name),staging.resolve(name));
        var manifest=staging.resolve("manifest.json");
        var json=com.google.gson.JsonParser.parseString(Files.readString(manifest)).getAsJsonObject();
        for(String cap:List.of("arena:islands","items:storage","items:supply","items:building","rules:survival_curve","items:rewards"))
            assert json.getAsJsonArray("requires").remove(new com.google.gson.JsonPrimitive(cap));
        var rulesFile=staging.resolve("rules.json");
        var rules=com.google.gson.JsonParser.parseString(Files.readString(rulesFile)).getAsJsonObject();
        rules.remove("supply");
        for(var m:rules.getAsJsonArray("modes"))m.getAsJsonObject().remove("supply");
        Files.writeString(rulesFile,rules.toString());
        var legacyViews=com.google.gson.JsonParser.parseString(views).getAsJsonObject();
        legacyViews.getAsJsonArray("fields").asList().removeIf(v->!Set.of("target","alive","time","reason")
            .contains(v.getAsJsonObject().get("id").getAsString()));
        views=legacyViews.toString();
        Files.writeString(staging.resolve("views.json"),views);
        Files.writeString(manifest,json.toString());
        {
            reject(staging);
            try(var zip=new ZipOutputStream(Files.newOutputStream(file))){
                for(String name:List.of("manifest.json","rules.json","views.json")){
                    zip.putNextEntry(new ZipEntry(name));
                    Files.copy(staging.resolve(name),zip);
                    zip.closeEntry();
                }
            }
            status=loader.reload();
            assert loader.all().size()==original&&status.contains("arena"):status;
            System.out.println("PASS unfinished source rejected by production loader");
        }
        Files.writeString(staging.resolve("arena.json"),flat);
        byte[] canonical=archive(staging);
        Files.writeString(staging.resolve("arena.json"),flat.replace("\n","\r\n"));
        assert Arrays.equals(canonical,archive(staging));
        Files.writeString(staging.resolve("script.js"),"");
        reject(staging);
        System.out.println("PASS deterministic fixture and extra file rejection");
        Files.write(file,canonical);
        status=loader.reload();
        var p=Objects.requireNonNull(loader.all().get("luckypillars"),status);
        assert loader.all().size()==original+1&&Room.modes(p).size()==4;
        var a=new UUID(1,0);
        var b=new UUID(2,0);
        for (var mode:Room.modes(p)) {
            for(int count=1;count<=16;count++) {
                var ids=new ArrayList<UUID>();
                for(int i=1;i<=count;i++)ids.add(new UUID(i,0));
                var game=new Game(p,ids,0,13,mode);
                assert game.board().cells().size()==289;
                if(count==1) {
                    game.tick(4799,Map.of(),null);
                    assert !game.done();
                    game.tick(4800,Map.of(),null);
                    assert game.done()&&a.equals(game.winner());
                } else {
                    for(int i=1;i<count;i++)game.quit(ids.get(i),1);
                    game.tick(1,Map.of(),null);
                    assert game.done()&&a.equals(game.winner());
                }
            }
            var g=new Game(p,List.of(a,b),0,0,mode);
            g.quit(a,1);g.quit(b,1);g.tick(1,Map.of(),null);
            assert g.done()&&g.winner()==null;
        }
        // A genuine old schema counterexample: a 51-wide solid floor still cannot supply islands.
        write(file,staging,flat.replace("17","51"),views);
        status=loader.reload();
        assert loader.all().get(p.id()).hash().equals(p.hash()):status;
        var fresh=new Packs(root);
        status=fresh.reload();
        assert fresh.all().size()==original&&!fresh.all().containsKey(p.id()):status;
        write(file,staging,flat,views.replace("幸运之柱","验证修订"));
        loader.reload();
        assert !loader.all().get(p.id()).hash().equals(p.hash());
        assert new Game(p,List.of(a),0,1).title().equals("幸运之柱");
        Files.write(file,canonical);
        loader.reload();
        assert loader.all().get(p.id()).hash().equals(p.hash());
        Files.delete(file);
        loader.reload();
        assert loader.all().size()==original;
        System.out.println("PASS Packs + Game: "+original+" legacy, 64 flat fixtures, 4 draws, reject, reload, restore");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        for(var components:BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup))components.apply();
        int checked=0;
        var limits=new TreeMap<String,Integer>();
        for (String line:Files.readAllLines(dir.resolve("model/pool.csv"))) {
            var row=line.split(",");
            if(!row[8].equals("原版"))continue;
            var key=Identifier.parse("minecraft:"+row[0]);
            assert BuiltInRegistries.ITEM.containsKey(key):key;
            assert BuiltInRegistries.ITEM.getValue(key).getDefaultMaxStackSize()>=Integer.parseInt(row[5]):key;
            limits.put(row[0],BuiltInRegistries.ITEM.getValue(key).getDefaultMaxStackSize());
            checked++;
        }
        Files.writeString(Path.of("limits.json"),new com.google.gson.Gson().toJson(limits));
        System.out.println("PASS Minecraft registry and stack bounds: "+checked);
    }
}
