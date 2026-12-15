import io.github.jiaotianjian67.smallgame.Packs;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

// Run with Java 25 after "gradlew build paths". The production loader checks the combined catalog.
class VerifyGamepacks {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("sg-verify-");
        try {
            Path packs = Files.createDirectory(root.resolve("packs"));
            Path games = Path.of("gamepacks");
            Set<String> ids = new TreeSet<>();
            if (Files.exists(games)) try (var dirs = Files.list(games)) {
                for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                    String id = dir.getFileName().toString();
                    if (!id.matches("[a-z][a-z0-9_]{0,23}")) throw new IllegalArgumentException(id);
                    ids.add(id);
                    Path src = dir.resolve("src");
                    try (var files = Files.list(src);
                         var zip = new ZipOutputStream(Files.newOutputStream(packs.resolve(id+".zip"), StandardOpenOption.CREATE_NEW))) {
                        for (var file : files.sorted().toList()) {
                            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file)>32768)
                                throw new IllegalArgumentException(file.toString());
                            zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
                            Files.copy(file,zip);
                            zip.closeEntry();
                        }
                    }
                }
            }
            int expected=ids.size();
            for (String sample : List.of("TNTRun", "ColorParty")) {
                Path source=Path.of("build/packs",sample+".zip");
                try (var zip=new ZipFile(source.toFile());
                     var reader=new java.io.InputStreamReader(zip.getInputStream(zip.getEntry("manifest.json")),java.nio.charset.StandardCharsets.UTF_8)){
                    String id=com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().get("id").getAsString();
                    if(ids.contains(id))continue;
                }
                Files.copy(source,packs.resolve(sample+".zip"));
                expected++;
            }
            var loader = new Packs(root);
            String result = loader.reload();
            System.out.println(result);
            if (loader.all().size()!=expected) throw new IllegalStateException("Invalid pack or catalog conflict");
            for (String id : ids) {
                var pack = Objects.requireNonNull(loader.all().get(id), id);
                try (var input = Files.newInputStream(packs.resolve(id+".zip"))) {
                    var hash = java.security.MessageDigest.getInstance("SHA-256").digest(input.readAllBytes());
                    if (!HexFormat.of().formatHex(hash).equals(pack.hash())) throw new IllegalArgumentException("ID mismatch: "+id);
                }
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
