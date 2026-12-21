import io.github.jiaotianjian67.smallgame.Packs;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.MessageDigest;

class Probe {
    static void add(ZipOutputStream zip,String part,String json) throws Exception {
        zip.putNextEntry(new ZipEntry(part+".json"));
        zip.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    static void check(boolean value,String msg) { if (!value) throw new AssertionError(msg); }

    public static void main(String[] args) throws Exception {
        Path dist=Path.of(args[0]), local=Path.of("tests");
        Path root=Files.createTempDirectory(local,"probe-");
        Path dir=Files.createDirectory(root.resolve("packs"));
        List<Path> created=new ArrayList<>();
        try {
            for(String row:Files.readAllLines(dist.resolve("SHA256SUMS.txt"))) {
                String[] pair=row.trim().split("\\s+",2);
                if(pair.length!=2 || !pair[1].matches("[a-zA-Z0-9_-]+\\.zip")) continue;
                byte[] data=Files.readAllBytes(dist.resolve(pair[1]));
                String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                check(hash.equalsIgnoreCase(pair[0]),"旧包摘要不符");
                created.add(Files.write(dir.resolve(pair[1]),data,StandardOpenOption.CREATE_NEW));
            }
            Packs packs=new Packs(root);
            String status=packs.reload();
            var before=Map.copyOf(packs.all());
            check(before.size()==5 && !before.containsKey("dropzone"),status);
            Path test=dir.resolve("dropzone.zip");
            created.add(test);
            try(var zip=new ZipOutputStream(Files.newOutputStream(test,StandardOpenOption.CREATE_NEW))) {
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(Files.readAllBytes(Path.of(args[1])));
                zip.closeEntry();
            }
            status=packs.reload();
            check(status.contains("四个 JSON") && before.equals(packs.all()),status);
                        // Positive control only. Never ship the flat fixture.
            try(var zip=new ZipOutputStream(Files.newOutputStream(test))) {
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(Files.readAllBytes(Path.of(args[1])));
                zip.closeEntry();
                add(zip,"arena","""
                    {"size":11,"layers":1,"spacing":4,"palette":{"blue_wool":"蓝色"}}
                    """);
                add(zip,"rules","""
                    {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],"end":"lastAlive","tie":"none"}
                    """);
                add(zip,"views","""
                    {"goal":"测试","title":"测试","fields":[{"id":"target","label":"目标"},{"id":"alive","label":"人数"},{"id":"time","label":"时间"}],"buttons":[]}
                    """);
            }
            status=packs.reload();
            var pack=packs.all().get("dropzone");
            check(packs.all().size()==6 && pack!=null && pack.min()==1 && pack.max()==16,status);
            System.out.println("Packs PASS original=5 manifest-only=rejected flat-fixture=6");
        } finally {
            for(Path p:created) Files.deleteIfExists(p);
            Files.delete(dir);
            Files.delete(root);
        }
    }
}
