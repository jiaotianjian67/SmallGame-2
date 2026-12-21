package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.ColorPartyCheck.*;

/** Offline only. No classes from checks/ belong in the game archive. */
public final class Candidate02Check {
    static final List<Integer> REFILLS=List.of(11,16,19,22,25,28,31);
    static final Set<String> REGULAR=Set.of("stripes","checker","rings");
    static final List<String> COLORS=List.of("red","blue","yellow","lime","white","black");
    static final long SEED=20261215L;
    static void pattern(Game g,int i){
        check(g.round()==i,"counter "+i);
        check(i%2==1?"scatter".equals(g.pattern()):REGULAR.contains(g.pattern()),"pattern "+i);
    }
    static long advance(Game g,Floor f,long now,int i){
        long end=now+Math.max(40,120-(i-1)*10);
        check(g.deadline()==end,"timer "+i);
        g.tick(end,Map.of(),f);
        check(g.deadline()==0,"fall interval");
        g.tick(end+40,Map.of(),f);
        return end+40;
    }
    static JsonArray simulate(Pack p,boolean party){
        Room r=waiting(p,party?2:1);
        check(r.selectedMode().id().equals("classic")&&r.selectedMode().sparseStages().isEmpty(),"default mode");
        reject(()->r.selectMode(B,"party"));
        if(party){
            r.selectMode(A,"party");
            check(r.ready.isEmpty()&&r.countdown==0,"reset");
            r.ready(A,true,1);r.ready(B,true,1);
        }
        r.begin(101);
        reject(()->r.selectMode(A,"classic"));
        // Keep production mode selection and use a fixed seed for a reproducible preview.
        Game g=r.game=new Game(p,List.of(A,B),101,SEED,r.selectedMode());
        var frames=new JsonArray();
        var grants=new ArrayList<Integer>();
        var f=new Floor();
        f.replace(g.board().cells());
        long now=101;
        for(int i=1;i<=32;i++){
            pattern(g,i);
            check(f.cells.size()==289&&g.board().cells().equals(f.cells),"board "+i);
            check(new HashSet<>(f.cells.values()).size()==6,"palette");
            var target="minecraft:"+g.hotbarTarget();
            var safe=new HashSet<Pos>();
            f.cells.forEach((k,v)->{if(target.equals(v))safe.add(k);});
            int count=safe.size();
            if(party)check(i<21?count>48:count==(i<26?36:i<31?24:16),"party density "+i);
            else check(count>16 && (i%2==0||count==48),"classic density "+i);
            for(Pos cell:f.cells.keySet())check(safe.stream().anyMatch(q->{
                int x=cell.x()-q.x(),z=cell.z()-q.z();return x*x+z*z<=8;
            }),"reachability "+i);
            r.grantItems(now);
            boolean due=party&&REFILLS.contains(i);
            check(r.hasItem(A)==due&&r.hasItem(B)==(party&&i>=11),"grant "+i);
            if(due){
                grants.add(i);
                check(r.item(A).equals("knockback_snowball")&&r.consumeItem(A,now),"use");
                check(!r.consumeItem(A,now),"replay");
                r.grantItems(now+1);check(!r.hasItem(A),"duplicate");
            }
            StringBuilder grid=new StringBuilder();
            for(int z=-8;z<=8;z++)for(int x=-8;x<=8;x++){
                String block=f.cells.get(new Pos(x,0,z));
                int index=COLORS.indexOf(block.substring(10,block.length()-5));
                check(index>=0,"unknown block");grid.append(index);
            }
            var frame=new JsonObject();
            frame.addProperty("pattern",g.pattern());
            frame.addProperty("target",COLORS.indexOf(g.hotbarTarget().replace("_wool","")));
            frame.addProperty("grid",grid.toString());
            frame.addProperty("ticks",g.deadline()-now);
            frame.addProperty("grant",due);
            frames.add(frame);
            long end=now+Math.max(40,120-(i-1)*10);
            check(g.deadline()==end,"duration");
            g.tick(end-1,Map.of(),f);check(f.cells.size()==289,"early erase");
            g.tick(end,Map.of(),f);check(f.cells.keySet().equals(safe),"expiry");
            g.tick(end+39,Map.of(),f);check(f.cells.keySet().equals(safe),"early refill");
            now=end+40;g.tick(now,Map.of(),f);
        }
        if(party)check(r.consumeItem(B,now)&&!r.consumeItem(B,now+1),"no stacking");
        Foot fall=new Foot(0,-3,0,false);
        g.tick(now+1,party?Map.of(A,fall,B,fall):Map.of(A,fall),f);
        check(g.done()&&Objects.equals(g.winner(),party?null:B),"end");
        r.finish();check(!r.hasItem(A)&&!r.hasItem(B),"cleanup");
        System.out.println("PASS "+r.modeLabel()+" 32 rounds, grants "+grants);
        return frames;
    }

    static void probability(Pack p){
        int repeats=0,total=0;
        Map<String,Integer> patterns=new TreeMap<>();
        for(var mode:Room.modes(p)){
            int n=0;
            for(int seed=0;seed<100;seed++){
                Game g=new Game(p,List.of(A,B),1,SEED+seed,mode);
                Floor f=new Floor();
                long t=1;
                for(int i=1;i<=100;i++){
                    pattern(g,i);
                    patterns.merge(g.pattern(),1,Integer::sum);
                    String previous=g.hotbarTarget();
                    t=advance(g,f,t,i);
                    if(g.hotbarTarget().equals(previous))n++;
                    total++;
                }
            }
            check(n>=400&&n<=600,"unexpected frequency "+n);
            repeats+=n;
            System.out.println(mode.id()+" repeats "+n+"/10000");
        }
        check(patterns.keySet().containsAll(REGULAR),"missing pattern");
        System.out.println("PASS adjacent repeats "+repeats+"/"+total+" patterns "+patterns);
        var data=p.data();
        var rules=data.getAsJsonObject("rules");
        rules.getAsJsonArray("modes").remove(1);
        var palette=new JsonObject();palette.addProperty("red_wool","红色羊毛");
        data.getAsJsonObject("arena").add("palette",palette);
        var mono=new Game(Schema.validate(data,"mono"),List.of(A,B),1,SEED);
        Floor f=new Floor();long t=1;
        for(int i=1;i<=32;i++){
            check(mono.hotbarTarget().equals("red_wool")&&new HashSet<>(mono.board().cells().values()).size()==1,"mono");
            t=advance(mono,f,t,i);
        }
        System.out.println("PASS single-color fallback x32 (classic fixture)");
    }
    static void invalidConfigs(Pack pack){
        for(String field:List.of("arena:scatter","rules:repeat_chance","items:repeat_from","room:sparse_stages",
                "excludePrevious","sparseFrom","repeatChance","repeatFrom","safeCells")){
            var data=pack.data();
            var rules=data.getAsJsonObject("rules");
            var choose=rules.getAsJsonArray("events").get(0).getAsJsonObject().getAsJsonArray("actions").get(1).getAsJsonObject();
            var party=rules.getAsJsonArray("modes").get(1).getAsJsonObject();
            switch(field){
                case "excludePrevious" -> choose.addProperty(field,true);
                case "sparseFrom" -> choose.addProperty(field,21);
                case "repeatChance" -> choose.addProperty(field,101);
                case "repeatFrom" -> party.getAsJsonObject("grant").addProperty(field,11);
                case "safeCells" -> party.getAsJsonArray("sparseStages").get(2).getAsJsonObject().addProperty(field,15);
                default -> check(data.getAsJsonObject("manifest").getAsJsonArray("requires").remove(new JsonPrimitive(field)),field);
            }
            try{Schema.validate(data,"invalid");}catch(IllegalArgumentException expected){continue;}
            throw new AssertionError("accepted "+field);
        }
        System.out.println("PASS rejected 4 missing capabilities and 5 invalid field combinations");
    }
    static Pack load(Packs loader,Path live,Path source)throws Exception{
        Files.copy(source,live,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        Pack pack=Objects.requireNonNull(loader.all().get("colorparty"));
        String digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source)));
        check(pack.hash().equals(digest),"wrong revision "+source);
        return pack;
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),work=Path.of(args[1]);
        Path a=root.resolve("releases/1.0.1/ColorParty.zip"),b=root.resolve("releases/1.0.2/candidate-01/ColorParty.zip"),
             c=root.resolve("releases/1.0.2/candidate-02/ColorParty.zip");
        try(var zip=new ZipFile(c.toFile())){
            check(zip.size()==4,"entry count");
            for(String name:List.of("arena.json","manifest.json","rules.json","views.json"))
                try(var in=zip.getInputStream(zip.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readAllBytes(root.resolve("src").resolve(name))),name);
                }
        }
        Path live=Files.createDirectory(work.resolve("packs")).resolve("ColorParty.zip");
        Packs loader=new Packs(work);
        Pack original=load(loader,live,a);
        Room legacy=waiting(original,1);
        Pack first=load(loader,live,b);
        Room old=waiting(first,2);
        Pack p=load(loader,live,c);
        check(first.version().equals(p.version())&&p.version().equals("1.0.2")&&!first.hash().equals(p.hash()),"same version");
        check(p.id().equals(original.id())&&p.alias().equals(original.alias())&&p.min()==2&&p.max()==8&&p.countdown()==5,"identity");
        check(!old.unavailable(p).isEmpty()&&!legacy.unavailable(p).isEmpty(),"pinned");
        old.begin(101);legacy.begin(101);
        Room fresh=waiting(p,3);
        fresh.begin(101);
        check(legacy.modes.isEmpty()&&!old.game.pattern().equals("scatter")&&fresh.game.pattern().equals("scatter"),"old/new");
        Files.writeString(live,"invalid");loader.reload();
        check(loader.all().get("colorparty").hash().equals(p.hash()),"invalid reload");
        load(loader,live,b);load(loader,live,a);
        check(fresh.pack==p&&old.pack==first&&legacy.pack==original,"rollback");
        System.out.println("PASS four files, same-name reload 1.0.1 > 01 > 02 > invalid > 01 > 1.0.1");
        var frames=new JsonObject();
        frames.add("classic",simulate(p,false));frames.add("party",simulate(p,true));
        invalidConfigs(p);
        probability(p);
        Files.writeString(work.resolve("frames.json"),frames.toString());
    }
}
