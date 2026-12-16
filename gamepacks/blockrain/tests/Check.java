import io.github.jiaotianjian67.smallgame.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.util.stream.*;

class Check {
    // Load only a temporary, non-playable fixture. Never copy it into releases.
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory(Path.of("tests"),"check-");
        var packs=Files.createDirectory(root.resolve("packs"));
        var zip=packs.resolve("blockrain.zip");
        try {
            try(var out=new ZipOutputStream(Files.newOutputStream(zip))){
                for(String name:List.of("manifest","arena","views","rules")){
                    out.putNextEntry(new ZipEntry(name+".json"));
                    if(name.equals("rules")){
                        out.write("""
                            {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
                             "end":{"type":"survival","timeout":2400},"tie":"none"}
                            """.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }else Files.copy(Path.of("src",name+".json"),out);
                    out.closeEntry();
                }
            }
            var loader=new Packs(root);
            String result=loader.reload();
            var pack=loader.all().get("blockrain");
            if(pack==null||pack.min()!=1||pack.max()!=16) throw new AssertionError(result);
            for(int n=1;n<=16;n++){
                var players=IntStream.range(0,n).mapToObj(i->new UUID(0,i+1)).toList();
                var game=new Game(pack,players,1,0);
                var board=game.board();
                if(board.radius()!=6+(n-1)/4||board.layers()!=1||board.innerMargin()!=1||
                   board.cells().isEmpty())throw new AssertionError(n);
                for(var id:players)if(game.fields(id).size()!=3)throw new AssertionError(id);
            }
            // Characterize the old survival rule. These are not the desired outcomes.
            var a=new UUID(0,1);
            var b=new UUID(0,2);
            var solo=new Game(pack,List.of(a),0,0);
            var standing=new Api.Foot(.5,1,.5,true);
            var out=new Api.Foot(.5,-3,.5,false);
            solo.tick(2399,Map.of(a,standing),null);
            if(solo.done())throw new AssertionError("early end");
            solo.tick(2400,Map.of(a,standing),null);
            if(!solo.done()||solo.winner()!=null)throw new AssertionError("recheck solo contract");
            var duel=new Game(pack,List.of(a,b),0,0);
            duel.tick(1,Map.of(a,standing,b,out),null);
            if(!a.equals(duel.winner())||duel.done())throw new AssertionError("recheck duel contract");
            var draw=new Game(pack,List.of(a,b),0,0);
            draw.tick(1,Map.of(a,out,b,out),null);
            if(!draw.done()||draw.winner()!=null)throw new AssertionError("draw");
            for(int round=0;round<100;round++){
                long start=round*3000L;
                var left=new Game(pack,List.of(a),start,round);
                var right=new Game(pack,List.of(b),start,round);
                left.tick(start+2400,Map.of(a,out),null);
                right.tick(start+2400,Map.of(b,standing),null);
                if(!left.done()||left.alive(a)||!right.done()||!right.alive(b))
                    throw new AssertionError("deadline or isolation");
                left.tick(start+2410,Map.of(a,standing),null);
                right.tick(start+2410,Map.of(b,out),null);
                if(left.score(a)!=2400||right.score(b)!=2400||left.alive(a)||!right.alive(b))
                    throw new AssertionError("late tick after completion");
            }
            System.out.println("PASS 100 independent game pairs, deadline fall and late ticks");
            System.out.println("fixture: solo no winner, duel still running, simultaneous fall draw");
            System.out.println("PASS fixture only: 16 roster sizes, 4 radii, 136 HUD reads");
        } finally {
            Files.deleteIfExists(zip);
            Files.deleteIfExists(packs);
            Files.deleteIfExists(root);
        }
    }
}
