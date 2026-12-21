package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.ColorPartyCheck.*;

/** Offline only. No classes from checks/ belong in the game archive. */
public final class Candidate03Check {
    static final List<Integer> REFILLS=List.of(11,16,19,22,25,28,31,34,37,40);
    static final Set<String> REGULAR=Set.of("stripes","checker","rings");
    static final List<String> COLORS=List.of("red","blue","yellow","lime","white","black");
    static final long SEED=20261215L;
    static Pos nearest(Set<Pos> safe,Pos start){
        return safe.stream().min(Comparator.comparingInt((Pos q)->dist2(start,q))
                .thenComparingInt(Pos::z).thenComparingInt(Pos::x)).orElseThrow();
    }
    static int dist2(Pos p,Pos q){
        int dx=p.x()-q.x(),dz=p.z()-q.z();
        return dx*dx+dz*dz;
    }
    static Foot center(Pos p){return new Foot(p.x()+.5,1,p.z()+.5,true);}
    static int index(Pos p){return (p.z()+8)*17+p.x()+8;}
    static void pattern(Game g,int i){
        check(g.round()==i,"counter "+i);
        check(i%2==1?"scatter".equals(g.pattern()):REGULAR.contains(g.pattern()),"pattern "+i);
    }
    static JsonArray simulate(Pack p,boolean party){
        Room r=waiting(p,party?2:1);
        check(r.selectedMode().id().equals("classic"),"default mode");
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
        Pos a=new Pos(-4,0,-4),b=new Pos(4,0,4);
        int misses=0;
        double early=0,late=0;
        var intersection=new HashSet<>(f.cells.keySet());
        for(int i=1;i<=40;i++){
            pattern(g,i);
            check(f.cells.size()==289&&g.board().cells().equals(f.cells),"board "+i);
            check(new HashSet<>(f.cells.values()).size()==6,"palette");
            var target="minecraft:"+g.hotbarTarget();
            var safe=new HashSet<Pos>();
            f.cells.forEach((k,v)->{if(target.equals(v))safe.add(k);});
            int count=safe.size();
            int expected=48-4*Math.min(8,(i-1)/4);
            check(count==expected,"round "+i+" expected "+expected+" safe cells, got "+count);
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
            intersection.retainAll(safe);
            Pos nextA=nearest(safe,a),nextB=nearest(safe,b);
            int threshold=i<=4?0:Math.min(24,8+2*((i-1)/4));
            int dA=dist2(a,nextA),dB=dist2(b,nextB);
            double mean=(Math.sqrt(dA)+Math.sqrt(dB))/2;
            if(i>=5&&i<=12)early+=mean/8;
            if(i>=33)late+=mean/8;
            if(100*Math.min(dA,dB)<threshold*threshold)misses++;
            frame.addProperty("a",index(a));
            frame.addProperty("b",index(b));
            frame.addProperty("dA",dA);
            frame.addProperty("dB",dB);
            frame.addProperty("min",threshold);
            a=nextA;b=nextB;
            var feet=Map.of(A,center(a),B,center(b));
            frame.addProperty("pattern",g.pattern());
            frame.addProperty("target",COLORS.indexOf(g.hotbarTarget().replace("_wool","")));
            frame.addProperty("grid",grid.toString());
            frame.addProperty("ticks",g.deadline()-now);
            frame.addProperty("grant",due);
            frames.add(frame);
            long end=now+Math.max(40,120-(i-1)*10);
            check(g.deadline()==end,"duration");
            g.tick(end-1,feet,f);check(f.cells.size()==289,"early erase");
            g.tick(end,feet,f);check(f.cells.keySet().equals(safe),"expiry");
            g.tick(end+39,feet,f);check(f.cells.keySet().equals(safe),"early refill");
            now=end+40;g.tick(now,feet,f);
        }
        check(intersection.isEmpty(),"permanent safe cell");
        System.out.println("distance fallback rounds "+misses+"/36");
        System.out.println("mean distance rounds 5-12 / 33-40: "+early+" / "+late);
        check(late>early&&misses<36,"no distance improvement");
        if(party)check(r.consumeItem(B,now)&&!r.consumeItem(B,now+1),"no stacking");
        Foot fall=new Foot(0,-3,0,false);
        g.tick(now+1,party?Map.of(A,fall,B,fall):Map.of(A,fall),f);
        check(g.done()&&Objects.equals(g.winner(),party?null:B),"end");
        r.finish();check(!r.hasItem(A)&&!r.hasItem(B),"cleanup");
        System.out.println("PASS "+r.modeLabel()+" 40 rounds, grants "+grants);
        return frames;
    }

    // Fixed snapshots stress different layouts. No packet or player movement is simulated.
    static void crowded(Pack pack,boolean corners){
        var feet=new LinkedHashMap<UUID,Foot>();
        for(int n=0;n<8;n++){
            int k=n<4?8:4;
            Foot pos=corners?new Foot(.5+(n%2==0?-k:k),1,.5+(n%4<2?-k:k),true)
                            :new Foot(0,1,0,true);
            feet.put(new UUID(0,n+1),pos);
        }
        Game g=new Game(pack,List.copyOf(feet.keySet()),101,SEED);
        var f=new Floor();
        f.replace(g.board().cells());
        long now=101;
        int misses=0;
        double early=0,late=0;
        for(int round=1;round<=40;round++){
            var safe=f.cells.entrySet().stream().filter(e->e.getValue().equals("minecraft:"+g.hotbarTarget()))
                    .map(Map.Entry::getKey).toList();
            check(safe.size()==48-4*Math.min(8,(round-1)/4),"8-player count");
            double threshold=round<5?0:Math.min(24,8+2*((round-1)/4))/10.0;
            for(var foot:feet.values()){
                double nearest=safe.stream().mapToDouble(q->Math.hypot(q.x()+.5-foot.x(),q.z()+.5-foot.z())).min().orElseThrow();
                if(nearest+1e-9<threshold)misses++;
                if(round>=5&&round<=12)early+=nearest/64;
                if(round>=33)late+=nearest/64;
            }
            long end=g.deadline();
            g.tick(end,feet,f);
            now=end+40;
            g.tick(now,feet,f);
        }
        System.out.println("8 players corners="+corners+" misses="+misses+"/288 mean="+early+" / "+late);
        check(late>early,"8-player mean did not increase");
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
        Path a=root.resolve("releases/1.0.1/ColorParty.zip"),b=root.resolve("releases/1.0.2/candidate-02/ColorParty.zip"),
             c=root.resolve("releases/1.0.2/candidate-03/ColorParty.zip");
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
        check(legacy.modes.isEmpty()&&old.game.pattern().equals("scatter")&&fresh.game.pattern().equals("scatter"),"old/new");
        Files.writeString(live,"invalid");loader.reload();
        check(loader.all().get("colorparty").hash().equals(p.hash()),"invalid reload");
        load(loader,live,b);load(loader,live,a);
        check(fresh.pack==p&&old.pack==first&&legacy.pack==original,"rollback");
        System.out.println("PASS four files, same-name reload 1.0.1 > 02 > 03 > invalid > 02 > 1.0.1");
        for(int bad:new int[]{-1,29,999}){
            var data=p.data();
            if(bad==999)check(data.getAsJsonObject("manifest").getAsJsonArray("requires")
                .remove(new JsonPrimitive("room:target_distance")),"missing capability");
            else data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject()
                .getAsJsonArray("sparseStages").get(1).getAsJsonObject().addProperty("minDistanceTenths",bad);
            try{Schema.validate(data,"invalid");}catch(IllegalArgumentException expected){continue;}
            throw new AssertionError("accepted invalid distance "+bad);
        }
        System.out.println("PASS rejected missing capability and both distance bounds");
        var frames=new JsonObject();
        frames.add("classic",simulate(p,false));frames.add("party",simulate(p,true));
        crowded(p,true);crowded(p,false);
        Files.writeString(work.resolve("frames.json"),frames.toString());
    }
}
