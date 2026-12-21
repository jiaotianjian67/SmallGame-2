import io.github.jiaotianjian67.smallgame.*;
import io.github.jiaotianjian67.smallgame.Api.*;
import java.util.*;
import java.nio.file.*;
import java.util.zip.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Only a loader fixture. Never release its timer-only rules. */
class Preflight {
    static final String RULES = """
        {"variables":{"round":1,"duration":400},
         "modes":[{"id":"classic","label":"经典"},{"id":"mystery","label":"神秘"},
                  {"id":"multiple","label":"多重危机"},{"id":"speed","label":"极速"}],
         "events":[{"on":"start","actions":[{"op":"timer","event":"expire","after":"duration","show":true}]},
                   {"on":"expire","actions":[{"op":"increment","key":"round","amount":1},
                     {"op":"increment","key":"duration","amount":-40,"min":120},
                     {"op":"timer","event":"expire","after":"duration","show":true}]},
                   {"on":"fall","actions":[{"op":"eliminate"}]}],
         "end":"lastAlive","tie":"none"}
        """;
    static final Effects NO_WORLD = new Effects(){
        public void block(Pos p,String b){throw new AssertionError("unexpected write");}
        public void particle(Pos p){throw new AssertionError("unexpected particle");}
    };
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void assemble(Path zip,String rules)throws Exception{
        try(var stream=new ZipOutputStream(Files.newOutputStream(zip))){
            for(String name:List.of("manifest","arena","views","rules")){
                var e=new ZipEntry(name+".json");
                e.setTimeLocal(java.time.LocalDateTime.of(2000,1,1,0,0));
                stream.putNextEntry(e);
                if(name.equals("rules"))stream.write(rules.getBytes(StandardCharsets.UTF_8));
                else {
                    var json=com.google.gson.JsonParser.parseString(Files.readString(Path.of("src",e.getName()))).getAsJsonObject();
                    if(name.equals("manifest")){
                        var caps=json.getAsJsonArray("requires");
                        for(String cap:List.of("arena:inner_margin","rules:ownership","items:holder_speed","rules:holder_reach","rules:transfer_assist"))
                            check(caps.remove(new com.google.gson.JsonPrimitive(cap)),cap);
                    }
                    if(name.equals("arena"))json.remove("innerMargin");
                    stream.write(json.toString().getBytes(StandardCharsets.UTF_8));
                }
                stream.closeEntry();
            }
        }
    }
    static String sha(Path zip)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip)));
    }
    static void verify(Pack pack,int n){
        var ids=new ArrayList<UUID>();
        for(int i=1;i<=n;i++)ids.add(new UUID(0,i));
        Game g=new Game(pack,ids,0,77);
        int radius=Math.min(12,5+n/2);
        check(g.board().radius()==radius && g.board().layers()==1,"arena "+n);
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            check(g.board().cells().containsKey(new Pos(x,0,z))==(x*x+z*z<=radius*radius),"footprint");
        check(g.fields(ids.getFirst()).stream().anyMatch(f->f.id().equals("alive")),"HUD");
        var other=new Game(pack,ids,0,99);
        int due=0;
        for(int r=1;r<=15;r++){
            due+=Math.max(120,400-40*(r-1));
            check(g.deadline()==due,"timer "+r);
            g.tick(due,Map.of(),NO_WORLD);
        }
        check(due==2920 && !g.done() && other.deadline()==400,"timer boundaries/isolation");
        for(int i=1;i<n;i++)g.quit(ids.get(i),due);
        g.tick(due+1,Map.of(),NO_WORLD);
        check(ids.getFirst().equals(g.winner()),"last alive");
        if(n==2 && !g.done()){
            g.quit(ids.getFirst(),due+2);
            g.tick(due+2,Map.of(),NO_WORLD);
        }
        check(g.done() && ids.getFirst().equals(g.winner()),"winner retained");
        for(var id:ids)other.quit(id,1);
        other.tick(1,Map.of(),NO_WORLD);
        check(other.done() && other.winner()==null,"no winner");
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory(Path.of("checks"),"fixture-");
        try{
            var dir=Files.createDirectory(root.resolve("packs"));
            for(String name:List.of("ColorParty.zip","TNTRun.zip","snowfight.zip"))
                Files.copy(Path.of(args[0],name),dir.resolve(name));
            var zip=dir.resolve("hotpotato.zip");
            assemble(zip,RULES);
            var loader=new Packs(root);
            var msg=loader.reload();
            check(loader.all().size()==4,msg);
            var pack=loader.all().get("hotpotato");
            check(pack.hash().equals(sha(zip)) && pack.min()==2 && pack.max()==16,"identity");
            for(int n=2;n<=16;n++)verify(pack,n);
            System.out.println("PASS fixture only: 4 ZIPs, 2..16 players, circle, HUD, timer, last alive, draw");
            Files.copy(Path.of("releases/1.0.0/candidate-01/hotpotato.zip"),zip,StandardCopyOption.REPLACE_EXISTING);
            check(sha(zip).equalsIgnoreCase("06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD"),"candidate hash");
            String unsupported=loader.reload();
            check(unsupported.contains("缺少必需能力") && loader.all().get("hotpotato").hash().equals(pack.hash()),unsupported);
            System.out.println("PASS candidate rejected, prior revision retained: "+unsupported);
            // Negative proof: an existing action in a timer cannot target a player.
            assemble(zip,RULES.replace("{\"op\":\"increment\",\"key\":\"round\",\"amount\":1}","{\"op\":\"eliminate\"}"));
            String rejected=loader.reload();
            check(!sha(zip).equals(pack.hash()) && loader.all().get("hotpotato").hash().equals(pack.hash())
                && rejected.contains("缺少玩家上下文"),rejected);
            assemble(zip,RULES);
            loader.reload();
            check(loader.all().size()==4 && loader.all().get("hotpotato").hash().equals(sha(zip)),"restore");
            System.out.println("PASS expected rejection of eliminate on timer and same-name restore");
        }finally{
            try(var paths=Files.walk(root)){
                for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
    }
}
