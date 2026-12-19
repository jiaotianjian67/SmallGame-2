import java.nio.file.Path;
import io.github.jiaotianjian67.smallgame.Packs;
import java.nio.file.Files;

class LoaderCheck {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]), probe = dir.resolve("shadowmanor.zip");
        Packs p = new Packs(dir);
        String initial = p.reload();
        if (p.all().size() != 10) throw new AssertionError(initial);
        var old = java.util.Map.copyOf(p.all());
        Path next = dir.resolve("packs/shadowmanor.zip");
        Files.copy(probe, next);
        String reject = p.reload();
        if (!reject.contains("arena:map_pool") || !p.all().equals(old))
            throw new AssertionError(reject);
        Packs cold = new Packs(dir);
        String fresh = cold.reload();
        if (!fresh.contains("arena:map_pool") || !cold.all().keySet().equals(old.keySet()))
            throw new AssertionError(fresh);
        Files.delete(next);
        String rollback = p.reload();
        if (!old.equals(p.all())) throw new AssertionError(rollback);
        System.out.println("rc.13 PASS cold reject, hot retain, rollback: " + reject);
    }
}
