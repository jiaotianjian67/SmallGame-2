package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;
import com.google.gson.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.Api.Pack;

/** 在独立临时目录替换同一文件，绝不写入真实加载目录。 */
public final class RevisionCheck {
    static final String ORIGINAL = "056b0ff6e011a206b5eaa3bcc74b704f248db6d83e132f32d6028a95929dbd73";
    static final UUID HOST = new UUID(0,1);
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    static Pack load(Packs loader, Path file, byte[] bytes, String hash) throws Exception {
        Files.write(file,bytes);
        var result=loader.reload();
        Pack p=loader.all().get("snowfight");
        check(p!=null && p.hash().equals(hash) && loader.all().size()==1,result);
        return p;
    }
    static Room reserve(Pack pack,int slot) {
        var r=new Room(pack,slot);
        r.add(HOST,"P1",pack);
        return r;
    }
    static JsonObject read(ZipFile zip,String name) throws Exception {
        try(var in=zip.getInputStream(zip.getEntry(name))) {
            return JsonParser.parseString(new String(in.readAllBytes(),UTF_8)).getAsJsonObject();
        }
    }
    static void compare(Path candidate,String hash) throws Exception {
        check(Files.readString(candidate.resolveSibling("SHA256SUMS.txt")).strip()
            .equalsIgnoreCase(hash+"  snowfight.zip"),"digest file");
        try(var old=new ZipFile("releases/1.0.0/snowfight.zip");
            var next=new ZipFile(candidate.toFile())) {
            check(next.size()==4,"ZIP root");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")) {
                try(var in=next.getInputStream(next.getEntry(name))) {
                    check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                        .replace("\r\n","\n").getBytes(UTF_8)),name+" source mismatch");
                }
                var expected=read(old,name);
                var actual=read(next,name);
                if(name.equals("manifest.json")) {
                    expected.addProperty("version","1.1.0");
                    String description=actual.get("description").getAsString();
                    check(description.contains("按住") && description.contains("8 片"),"instructions");
                    expected.addProperty("description",description);
                    var required=expected.getAsJsonArray("requires");
                    required.add("arena:segmented_cover");
                    var declared=actual.getAsJsonArray("requires");
                    check(required.size()==declared.size() && required.asList().containsAll(declared.asList())
                        && declared.asList().containsAll(required.asList()),"capabilities");
                    expected.remove("requires");
                    actual.remove("requires");
                } else if(name.equals("arena.json")) {
                    var cover=expected.getAsJsonObject("cover");
                    cover.remove("cooldownTicks");
                    cover.addProperty("lowerLayers",8);
                    cover.addProperty("holdTicks",8);
                }
                check(expected.equals(actual),"unexpected change: "+name);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2 || !Set.of("accept","reject").contains(args[0]))
            throw new IllegalArgumentException("accept|reject candidate.zip");
        boolean accept=args[0].equals("accept");
        byte[] original=Files.readAllBytes(Path.of("releases/1.0.0/snowfight.zip"));
        byte[] candidate=Files.readAllBytes(Path.of(args[1]));
        String next=digest(candidate);
        check(digest(original).equals(ORIGINAL) && !next.equals(ORIGINAL),"wrong revision");
        compare(Path.of(args[1]),next);
        Path root=Files.createTempDirectory(Path.of("checks"),"replace-");
        Path dir=Files.createDirectory(root.resolve("packs"));
        Path file=dir.resolve("snowfight.zip");
        try {
            var loader=new Packs(root);
            Pack old=load(loader,file,original,ORIGINAL);
            var first=reserve(old,1);
            Pack active=load(loader,file,candidate,accept?next:ORIGINAL);
            var fresh=new Packs(root);
            String cold=fresh.reload();
            if(accept) {
                check(fresh.all().get("snowfight")!=null && fresh.all().get("snowfight").hash().equals(next),cold);
                check(!old.version().equals(active.version()) && old.alias().equals(active.alias()),"version/alias");
                check(first.pack.hash().equals(ORIGINAL) && !first.unavailable(active).isEmpty(),"old room unlocked");
                var second=reserve(active,2);
                load(loader,file,new byte[]{0,1},next);
                var restored=load(loader,file,original,ORIGINAL);
                check(second.pack.hash().equals(next) && !second.unavailable(restored).isEmpty(),"new room unlocked");
                check(first.unavailable(restored).isEmpty() && reserve(restored,3).pack.hash().equals(ORIGINAL),"rollback");
            } else {
                check(fresh.all().isEmpty(),cold);
                System.out.println(cold);
                load(loader,file,original,ORIGINAL);
            }
            System.out.println("PASS "+args[0]+" candidate "+next+" -> restore "+ORIGINAL);
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
            Files.delete(root);
        }
    }
}
