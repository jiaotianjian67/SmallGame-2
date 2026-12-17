import io.github.jiaotianjian67.smallgame.Packs;
import java.nio.file.*;

class Check {
    public static void main(String[] args) throws Exception {
        Packs loader = new Packs(Path.of("."));
        String status = loader.reload();
        var original = java.util.Map.copyOf(loader.all());
        if (original.size() != 5 || original.containsKey("doghunt")) throw new AssertionError(status);
        Path test = Path.of("packs/doghunt.zip");
        Files.copy(Path.of("fixture.zip"), test);
        status = loader.reload();
        var pack = loader.all().get("doghunt");
        if (pack == null || loader.all().size() != 6) throw new AssertionError(status);
        Files.copy(Path.of("invalid.zip"), test, StandardCopyOption.REPLACE_EXISTING);
        status = loader.reload();
        if (!status.contains("失败 1") || !pack.equals(loader.all().get("doghunt")))
            throw new AssertionError(status);
        Files.delete(test);
        loader.reload();
        if (!original.equals(loader.all())) throw new AssertionError("rollback");
        System.out.println("Packs PASS 5 -> 6 -> invalid retained -> 5 | " + status);
    }
}
