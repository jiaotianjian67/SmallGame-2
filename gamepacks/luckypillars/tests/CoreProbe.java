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
        var src=dir.resolve("src");
        var packs=Files.createDirectories(root.resolve("packs"));
        try(var f=Files.list(Path.of(args[1]))) {
            for(var p:f.filter(p->p.toString().endsWith(".zip")).toList()) Files.copy(p,packs.resolve(p.getFileName()));
        }
        var loader=new Packs(root);
        String status=loader.reload();
        assert loader.all().size()==4:status;
        Path file=packs.resolve("test-only.zip");
        String views=Files.readString(src.resolve("views.json"));
        String flat="""
            {"size":17,"layers":1,"spacing":4,"palette":{"stone":"测试地板"}}
            """;
        if(!Files.exists(src.resolve("arena.json"))){
            try(var zip=new ZipOutputStream(Files.newOutputStream(file))){
                for(String name:List.of("manifest.json","rules.json","views.json")){
                    zip.putNextEntry(new ZipEntry(name));
                    Files.copy(src.resolve(name),zip);
                    zip.closeEntry();
                }
            }
            status=loader.reload();
            assert loader.all().size()==4&&status.contains("arena"):status;
            System.out.println("PASS unfinished source rejected by production loader");
        }
        write(file,src,flat,views);
        status=loader.reload();
        var p=Objects.requireNonNull(loader.all().get("luckypillars"),status);
        assert loader.all().size()==5&&Room.modes(p).size()==4;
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
        write(file,src,flat.replace("17","51"),views);
        status=loader.reload();
        assert loader.all().get(p.id()).hash().equals(p.hash()):status;
        var fresh=new Packs(root);
        status=fresh.reload();
        assert fresh.all().size()==4&&!fresh.all().containsKey(p.id()):status;
        write(file,src,flat,views.replace("幸运之柱","验证修订"));
        loader.reload();
        assert !loader.all().get(p.id()).hash().equals(p.hash());
        assert new Game(p,List.of(a),0,1).title().equals("幸运之柱");
        write(file,src,flat,views);
        loader.reload();
        assert loader.all().get(p.id()).hash().equals(p.hash());
        Files.delete(file);
        loader.reload();
        assert loader.all().size()==4;
        System.out.println("PASS Packs + Game: 4 legacy, 64 flat fixtures, 4 draws, reject, reload, restore");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        for(var components:BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup))components.apply();
        int checked=0;
        for (String line:Files.readAllLines(dir.resolve("model/pool.csv"))) {
            var row=line.split(",");
            if(!row[8].equals("原版"))continue;
            var key=Identifier.parse("minecraft:"+row[0]);
            assert BuiltInRegistries.ITEM.containsKey(key):key;
            assert BuiltInRegistries.ITEM.getValue(key).getDefaultMaxStackSize()>=Integer.parseInt(row[5]):key;
            checked++;
        }
        System.out.println("PASS Minecraft registry and stack bounds: "+checked);
    }
}
