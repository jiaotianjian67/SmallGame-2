import io.github.jiaotianjian67.smallgame.Packs;
import io.github.jiaotianjian67.smallgame.Api.Pack;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.zip.*;

// Java 25 after "gradlew build paths". Never write to build/packs or gamepacks.
class VerifyGamepacks {
    private static final Set<String> SAMPLES = Set.of("TNTRun.zip", "ColorParty.zip");
    private static final Set<String> PARTS = Set.of("manifest.json", "arena.json", "rules.json", "views.json");
    private record Source(Path path, byte[] bytes, String hash) {
        static Source of(Path path, byte[] bytes) throws Exception {
            return new Source(path, bytes, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        }
    }

    private static List<Path> children(Path dir) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected directory: "+dir);
        try (var entries = Files.list(dir)) {
            return entries.sorted().toList();
        }
    }

    private static byte[] read(Path file, int limit) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected file: "+file);
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] data = in.readNBytes(limit+1);
            if (data.length>limit) throw new IOException("Oversized input: "+file);
            return data;
        }
    }

    private static Source archive(Path src) throws Exception {
        var names = new HashSet<>(PARTS);
        var buffer = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(buffer)) {
            for (Path file : children(src)) {
                String name = file.getFileName().toString();
                if (!names.remove(name)) throw new IOException("Unexpected file: "+file);
                var entry = new ZipEntry(name);
                entry.setTimeLocal(LocalDateTime.of(2000,1,1,0,0));
                out.putNextEntry(entry);
                out.write(read(file,name.equals("rules.json")?262144:32768));
                out.closeEntry();
            }
        }
        if (!names.isEmpty()) throw new IOException(src+" missing "+names);
        return Source.of(src,buffer.toByteArray());
    }

    private static Map<String,Pack> load(Path root, Collection<Source> sources) throws IOException {
        Path packs = Files.createDirectories(root.resolve("packs"));
        int n=0;
        for (var source : sources) {
            // Opaque names avoid Windows case folding (TNTRun.zip vs tntrun.zip) and device names.
            Path target = packs.resolve("source-"+(++n)+".zip");
            Files.write(target,source.bytes(),StandardOpenOption.CREATE_NEW);
            System.out.println(target.getFileName()+" <- "+source.path()+" SHA-256 "+source.hash());
        }
        // A fresh loader cannot mask rejection by retaining a valid earlier revision.
        var loader = new Packs(root,true,true);
        String result = loader.reload();
        System.out.println(result);
        if (loader.all().size()!=sources.size()) throw new IllegalStateException("Incomplete catalog: "+result);
        return loader.all();
    }

    private static void verify(Path root) throws Exception {
        System.out.println("[1/2] Validate original bundled catalog");
        var originals = new TreeMap<String,Source>();
        var missing = new HashSet<>(SAMPLES);
        for (var file : children(Path.of("build/packs"))) {
            String name = file.getFileName().toString();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
            if (!missing.remove(name)) throw new IOException("Unexpected bundled ZIP: "+file);
            var source = Source.of(file,read(file,131072));
            if (originals.putIfAbsent(source.hash(),source)!=null) throw new IOException("Duplicate bundled ZIP: "+file);
        }
        if (!missing.isEmpty()) throw new IOException("Missing bundled ZIPs: "+missing);
        var baseline = load(root.resolve("bundled"),originals.values());
        var expected = new TreeMap<String,Source>();
        for (var pack : baseline.values()) {
            var source = originals.remove(pack.hash());
            if (source==null) throw new IllegalStateException("Unknown bundled SHA-256 for "+pack.id());
            expected.put(pack.id(),source);
            System.out.println("BUNDLED "+pack.id()+" <- "+source.path());
        }

        System.out.println("[2/2] Validate independent sources together with remaining bundled packs");
        Path games = Path.of("gamepacks");
        if (!Files.notExists(games,LinkOption.NOFOLLOW_LINKS)) {
            for (Path dir : children(games)) {
                if (Files.isRegularFile(dir,LinkOption.NOFOLLOW_LINKS)) continue;
                String id = dir.getFileName().toString();
                if (!id.matches("[a-z][a-z0-9_]{0,23}")||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Invalid gamepack directory: "+dir);
                var source = archive(dir.resolve("src"));
                var replaced = expected.put(id,source);
                if (replaced==null) System.out.println("ADD "+id+" <- "+source.path());
                else System.out.println("REPLACE "+id+" "+replaced.path()+" -> "+source.path());
                if (expected.size()>64) throw new IllegalStateException("Catalog exceeds 64 packs");
            }
        }
        var actual = load(root.resolve("combined"),expected.values());
        for (var entry : expected.entrySet()) {
            String id = entry.getKey();
            var source = entry.getValue();
            var pack = actual.get(id);
            if (pack==null || !id.equals(pack.id()) || !source.hash().equals(pack.hash()))
                throw new IllegalStateException("Expected ID "+id+" and SHA-256 "+source.hash()+" from "+source.path());
            System.out.println("VERIFIED "+id+" "+pack.version()+" <- "+source.path());
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("sg-verify-");
        try {
            verify(root);
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
