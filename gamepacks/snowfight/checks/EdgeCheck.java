package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

/** 只用独立临时包目录；把旧版的复现数据和候选区分开。 */
public final class EdgeCheck {
    static List<UUID> players(int n){
        var ids=new ArrayList<UUID>();
        for(int i=1;i<=n;i++)ids.add(new UUID(0,i));
        return ids;
    }
    static int radius(int n){
        return n<9?36:n<11?39:n<12?42:n<14?45:n<16?48:51;
    }
    static void layouts(Pack pack,boolean legacy){
        int total=0,outer=0,inside=0;
        for(int n:new int[]{2,9,11,12,14,16}){
            for(var mode:Room.modes(pack)){
                var shapes=new HashSet<Set<Pos>>();
                for(int seed=0;seed<16;seed++){
                    var g=new Game(pack,players(n),0,1000L*n+seed,mode);
                    var b=g.board();
                    var c=g.cover();
                    check(b.radius()==radius(n),"radius "+n);
                    check((g.pickups!=null)==mode.id().equals("party"),"mode");
                    shapes.add(b.cells().keySet());
                    for(int i=0;i<n;i++){
                        var p=ArenaGeometry.spawn(b,i,n);
                        check(b.cells().containsKey(p)&&c.layers(p)>0&&c.height(p)==0,"spawn "+p);
                    }
                    boolean in=false,out=false;
                    for(var p:b.cells().keySet()){
                        if(c.height(p)==0||c.ice(p)>0)continue;
                        if(Math.hypot(p.x(),p.z())>b.size()/3)out=true;
                        else in=true;
                    }
                    total++;
                    if(in)inside++;
                    if(out)outer++;
                }
                check(legacy?shapes.size()==1:shapes.size()>1,"shape variety "+n);
            }
        }
        System.out.printf("%s layouts=%d inner=%d outer=%d%n",pack.version(),total,inside,outer);
        check(inside==total&&outer==(legacy?0:total),"terrain spread");
    }
    static void supplies(Pack pack,boolean legacy){
        for(int n=1;n<=16;n++){
            var g=new Game(pack,players(n),0,100+n,Room.modes(pack).get(1));
            var pool=g.pickups;
            int cap=legacy?Math.clamp(1+(n+3)/4,2,5):4+2*((n-1)/4);
            int interval=legacy?300:n<=4?200:n<=8?160:n<=12?140:120;
            for(int t=1;t<=100+interval;t++){
                pool.advance(g.cover(),t);
                int expected=t<100?0:t==100||t==100+interval?cap:cap-1;
                check(pool.drops.size()==expected,"refill n="+n+" tick="+t);
                if(t==100){
                    var point=pool.drops.entrySet().iterator().next();
                    var foot=PartyCheck.at(point.getKey(),point.getValue());
                    check(pool.take(HOST,foot)&&!pool.take(players(2).get(1),foot),"claim");
                }
            }
        }
    }
    static void archive(Path zip,byte[] bytes)throws Exception{
        check(Files.readString(zip.resolveSibling("SHA256SUMS.txt")).strip()
            .equalsIgnoreCase(digest(bytes)+"  snowfight.zip"),"checksum");
        try(var archive=new java.util.zip.ZipFile(zip.toFile())){
            check(archive.size()==4,"count");
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                try(var in=archive.getInputStream(archive.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                        .replace("\r\n","\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)),name+" source mismatch");
                }
            }
        }
    }
    public static void main(String[] args)throws Exception{
        check(args.length==2&&Set.of("accept","reject").contains(args[0]),"accept|reject <zip>");
        var zip=Path.of(args[1]);
        var bytes=Files.readAllBytes(zip);
        archive(zip,bytes);
        var root=Files.createTempDirectory(Path.of("checks/build"),"edge-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var loader=new Packs(root);
            var old=Files.readAllBytes(Path.of("releases/1.4.0/candidate-01/snowfight.zip"));
            var original=load(loader,file,old,digest(old));
            layouts(original,true);
            supplies(original,true);
            var pinned=reserve(original,1);
            boolean enabled=args[0].equals("accept");
            var p=load(loader,file,bytes,enabled?digest(bytes):digest(old));
            var cold=new Packs(root);
            String status=cold.reload();
            if(!enabled){
                check(cold.all().isEmpty()&&(status.contains("缺少必需能力")||status.contains("plan")||status.contains("beam")),status);
                System.out.println("PASS hot fallback and cold refusal "+status);
                return;
            }
            check(cold.all().get("snowfight").hash().equals(digest(bytes)),status);
            check(p.version().equals("1.5.0")&&!pinned.unavailable(p).isEmpty(),"pinned");
            LastAliveCheck.scenarios(p,true);
            layouts(p,false);
            supplies(p,false);
            var restored=load(loader,file,old,digest(old));
            check(pinned.unavailable(restored).isEmpty(),"rollback");
            System.out.println("PASS modes, refill, layouts, last alive and rollback "+digest(bytes));
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
