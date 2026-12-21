import io.github.jiaotianjian67.smallgame.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

// 只验证 rc.8 原有能力和拒绝路径。测试包在临时目录，不能安装。
class Rc8Probe {
    static void require(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    static void fixture(Path file, int max, String radius, String block) throws Exception {
        var manifest = """
            {"format":1,"id":"snow_probe","alias":"snow_probe","version":"1.0.0","level":"L1",
             "name":"临时验证","mode":"经典","description":"仅限离线验证","icon":"minecraft:snowball",
             "min":2,"max":%d,"countdown":5,"grace":0,"optional":[],"depends":[],
             "requires":["core:1","arena:circle"]}
            """.formatted(max);
        var arena = """
            {"shape":"circle","radius":%s,"outerMargin":3,"layers":1,"spacing":5,"palette":{"%s":"测试面"}}
            """.formatted(radius,block);
        // rc.8 不支持 loadout，仅保留原有判胜规则。
        var json = com.google.gson.JsonParser.parseString(Files.readString(Path.of("src/rules.json"))).getAsJsonObject();
        json.remove("modes");
        var rules = json.toString();
        var views = Files.readString(Path.of("src/views.json"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : Map.of("manifest",manifest,"arena",arena,"rules",rules,"views",views).entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()+".json"));
                zip.write(e.getValue().getBytes(UTF_8));
                zip.closeEntry();
            }
        }
    }

    static void checkGame(Api.Pack pack) {
        var a = new UUID(0,1);
        var b = new UUID(0,2);
        var below = new Api.Foot(15,-2.01,0,false);
        for (int n=2;n<=8;n++) {
            var players = new ArrayList<UUID>();
            for (int i=1;i<=n;i++) players.add(new UUID(0,i));
            var game = new Game(pack, players, 0, 42);
            game.rebase(35);
            require(game.deadline()==2435 && game.board().cells().size()==441,"rebase or radius");
            game.tick(2434,Map.of(),null);
            require(!game.done(),"early timeout");
            var fields = game.fields(a);
            require(game.title().equals("雪球大战") && fields.get(0).value().equals("击落对手，避开雪洞")
                && fields.get(1).value().equals(n+" / "+n) && fields.get(2).value().equals("01:59"),"HUD");
            game.tick(2435,Map.of(),null);
            require(game.done() && game.winner()==null && game.score(a)==2400,"timeout");
        }
        var c = new UUID(0,3);
        var match = new Game(pack,List.of(a,b,c),0,42);
        match.tick(20,Map.of(c,below),null);
        match.tick(80,Map.of(),null);
        require(!match.done() && match.score(c)==20 && match.fields(a).get(1).value().equals("2 / 3"),"elimination");
        match.quit(b,81);
        match.tick(81,Map.of(),null);
        require(a.equals(match.winner()),"quit");
        for (int t : List.of(1,2400)) {
            var game = new Game(pack,List.of(a,b),0,42);
            game.tick(t,Map.of(a,below),null);
            require(game.done() && b.equals(game.winner()),"last alive");
            var tie = new Game(pack,List.of(a,b),0,42);
            tie.tick(t,Map.of(a,below,b,below),null);
            require(tie.done() && tie.winner()==null,"simultaneous fall");
        }
        System.out.println("PASS rc.8 fixture: 2..8 timeout, rebased clock, single/double fall at 1 and 2400");
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("checks"),"rc8-");
        Path packs = Files.createDirectory(root.resolve("packs"));
        Path input = packs.resolve("probe.zip");
        try {
            for (String name : List.of("TNTRun.zip","ColorParty.zip"))
                Files.copy(Path.of(args[0],name),packs.resolve(name));
            fixture(input,8,"12","white_wool");
            var loader = new Packs(root);
            String result = loader.reload();
            System.out.println(result);
            require(loader.all().keySet().equals(Set.of("tntrun","colorparty","snow_probe")),result);
            var pack = loader.all().get("snow_probe");
            checkGame(pack);
            for (var c : List.of(List.of("16","12","white_wool"),List.of("8","17","white_wool"),
                    List.of("8","12","snow"),List.of("8","12","snow_block"))) {
                fixture(input,Integer.parseInt(c.get(0)),c.get(1),c.get(2));
                var fresh = new Packs(root);
                String rejected = fresh.reload();
                System.out.println(c+" "+rejected);
                require(fresh.all().keySet().equals(Set.of("tntrun","colorparty")),"unexpected catalog");
                loader.reload();
                require(loader.all().get("snow_probe").hash().equals(pack.hash()),"rollback");
            }
            System.out.println("PASS rejection and retained revision");
        } finally {
            for (String name : List.of("probe.zip","TNTRun.zip","ColorParty.zip"))
                Files.deleteIfExists(packs.resolve(name));
            Files.delete(packs);
            Files.delete(root);
        }
    }
}
