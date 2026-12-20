import io.github.jiaotianjian67.smallgame.*;
import java.nio.file.*;
import java.util.*;

/** Load original archives without modifying prior deliveries or the running world. */
class VerifyPreviousPacks {
    public static void main(String[] args) throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("Provide previous delivery directory");
        Path root=Files.createTempDirectory("sg-compat-");
        Path dir=Files.createDirectory(root.resolve("packs"));
        var copies=new ArrayList<Path>();
        try(var files=Files.newDirectoryStream(Path.of(args[0]),"*.zip")){
            for(Path path:files)copies.add(Files.copy(path,dir.resolve(path.getFileName())));
            if(copies.isEmpty())throw new IllegalArgumentException("No ZIP archives");
            var loader=new Packs(root);
            System.out.println(loader.reload());
            if(loader.all().size()!=copies.size())throw new AssertionError("Some archives were rejected");
            for(var pack:loader.all().values()){
                // Mapped games need a voted copy. ReadyMatrix exercises their roster and the map suite starts them.
                if(pack.data().getAsJsonObject("arena").has("mapPool")){
                    System.out.printf("PASS %s %s SHA256 %s mapped loader%n",pack.id(),pack.version(),pack.hash());
                    continue;
                }
                for(int n=pack.min();n<=pack.max();n++){
                    List<UUID> players=new ArrayList<>();
                    for(int i=0;i<n;i++)players.add(new UUID(0,i+1));
                    var game=new Game(pack,players,1,0);
                    if(game.board().cells().isEmpty())throw new AssertionError("Empty board");
                    for(UUID player:players)game.fields(player);
                }
                System.out.printf("PASS %s %s SHA256 %s players %d..%d%n",
                    pack.id(),pack.version(),pack.hash(),pack.min(),pack.max());
            }
        }finally{
            for(Path file:copies)Files.deleteIfExists(file);
            Files.delete(dir);
            Files.delete(root);
        }
    }
}
