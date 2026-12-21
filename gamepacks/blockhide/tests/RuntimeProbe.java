package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class RuntimeProbe {
    static final Path zip=Path.of("packs/blockhide.zip");
    static void pack(Path src,String fault)throws Exception{
        try(var out=new ZipOutputStream(Files.newOutputStream(zip))){
            for(String part:List.of("manifest","arena","rules","views")){
                String name=part+".json";
                String text=Files.readString(src.resolve(name)).replace("\r\n","\n");
                if(part.equals("rules")&&!fault.isEmpty()){
                    var rules=Schema.parse(text).getAsJsonObject();
                    var spec=rules.getAsJsonObject("search");
                    var list=spec.getAsJsonArray("decor");
                    var first=list.get(0).getAsJsonObject();
                    switch(fault){
                        case "index" -> first.addProperty("index",99);
                        case "size" -> spec.getAsJsonObject("compact").addProperty("size",32);
                        case "duplicate" -> list.set(1,first.deepCopy());
                        case "overflow" -> list.add(first.deepCopy());
                        case "facing" -> spec.getAsJsonArray("pool").get(9).getAsJsonObject().addProperty("facing","up");
                        case "chests" -> {
                            for(int i=0;i<2;i++){
                                var e=list.get(i).getAsJsonObject();
                                e.addProperty("x",i);e.addProperty("y",1);e.addProperty("z",0);e.addProperty("index",9);
                            }
                        }
                        default -> throw new AssertionError();
                    }
                    text=rules.toString();
                }
                var entry=new ZipEntry(name);
                entry.setTimeLocal(LocalDateTime.of(2020,1,1,0,0));
                out.putNextEntry(entry);
                out.write(text.getBytes(UTF_8));
                out.closeEntry();
            }
        }
    }
    static void game(Api.Pack pack,Room.Mode mode,int n,boolean catchAll){
        var ids=new ArrayList<UUID>();
        for(int i=1;i<=n;i++)ids.add(new UUID(0,i));
        var game=new Game(pack,ids,0,23,mode);
        var m=game.search;
        var r=m.round;
        assert game.board().size()==(n<=5?31:39);
        assert m.decor.size()==64 && m.town.blocks.size()==(n<=5?1815:3111);
        assert r.infection==mode.id().equals("infection");
        int seek=-1;
        var targets=new ArrayList<Integer>();
        for(int i=0;i<n;i++)if(r.hiding(i))targets.add(i);else seek=i;
        assert targets.size()==n-(n<=5?1:n<=10?2:3);
        int hunter=seek;
        if(catchAll)m.input=()->{
            int offset=5500-r.tick;
            if(offset%10==0 && offset/10<targets.size()){
                int victim=targets.get(offset/10);
                assert r.inspect(hunter,victim,false,3,true)==SearchRound.Hit.FOUND;
                assert r.seats[victim].role==(r.infection?SearchRound.Role.WAIT:SearchRound.Role.WATCH);
            }
        };
        game.tick(5499,Map.of(),null);
        assert !game.done();
        game.tick(5500,Map.of(),null);
        assert game.done();
        for(int i=0;i<n;i++)assert game.champions.contains(ids.get(i))==(catchAll!=targets.contains(i));
    }
    // Server-side eligibility only. This probe cannot press a physical key or verify rendering.
    static void copyViews(Api.Pack pack,int n){
        var ids=new ArrayList<UUID>();
        for(int i=0;i<n;i++)ids.add(new UUID(1,i));
        var loaded=new Game(pack,ids,0,23);
        var gameBoard=loaded.board();
        var m=loaded.search;
        var r=m.round;
        int h=0,s=0;
        while(!r.hiding(h))h++;
        while(!r.seats[s].initialSeeker)s++;
        var source=Map.copyOf(m.decor);
        var cells=gameBoard.cells();
        assert cells.keySet().containsAll(source.keySet());
        var surfaces=new TreeSet<String>();
        for(var e:cells.entrySet()){
            if(!source.containsKey(e.getKey()))surfaces.add(e.getValue());
        }
        assert surfaces.equals(Set.of("minecraft:white_wool","minecraft:green_wool")):surfaces;
        for(String type:surfaces)assert source.values().stream().anyMatch(shape->type.equals("minecraft:"+shape.block()));
        System.out.println("PASS board n="+n+" decor="+source.size()+" base="+(cells.size()-source.size()));
        int tick=0;
        for(var shape:source.values()){
            r.begin(++tick);
            boolean change=!r.seats[h].shape.equals(shape);
            assert r.copy(h,shape)==change;
            assert r.view(h,h).shape().equals(shape)&&!r.seats[h].copied;
            r.settle();
        }
        while(tick<699){r.begin(++tick);r.settle();}
        r.begin(700);
        var before=r.view(h,h).shape();
        var next=source.values().stream().filter(v->!v.equals(before)).findFirst().orElseThrow();
        var road=m.town.roads.iterator().next();
        var pos=new SearchRound.Cell(road.x(),1,road.z());
        r.pose(h,true,false,pos,true);
        assert !r.copy(h,next)&&!r.seats[h].copied;
        r.settle();
        r.begin(701);
        r.pose(h,false,true,pos,true);
        assert !r.copy(h,before)&&!r.copy(h,null)&&!r.seats[h].copied;
        assert r.copy(h,next)&&!r.copy(h,before)&&!r.copy(s,next);
        assert r.view(h,h).shape().equals(next)&&r.view(s,h).shape().equals(next);
        assert !r.view(s,h).marked()&&source.equals(m.decor);
        r.settle();
        System.out.println("PASS copy and view state n="+n+" sources="+source.size());
    }
    public static void main(String[] args)throws Exception{
        if(!RuntimeProbe.class.desiredAssertionStatus())throw new AssertionError();
        var src=Path.of(args[0]);
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        assert packs.all().size()==7:log;
        var original=new TreeMap<String,String>();
        packs.all().forEach((id,p)->original.put(id,p.hash()));
        if(args.length==2){
            Files.copy(Path.of(args[1]),zip);
            log=packs.reload();
            assert packs.all().size()==7&&!packs.all().containsKey("blockhide")&&log.contains("arena:large_enclosure"):log;
            original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
            System.out.println("PASS rc.42 rejects candidate and retains seven originals");
            return;
        }
        pack(src,"");
        byte[] good=Files.readAllBytes(zip);
        String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(good));
        log=packs.reload();
        var pack=packs.all().get("blockhide");
        assert pack!=null && pack.hash().equalsIgnoreCase(sha) && packs.all().size()==8:log;
        copyViews(pack,5);
        copyViews(pack,6);
        var modes=Room.modes(pack);
        assert modes.size()==2 && modes.getFirst().id().equals("classic")&&modes.getLast().id().equals("infection");
        for(var mode:modes)for(int n=2;n<=16;n++)for(boolean all:List.of(false,true))game(pack,mode,n,all);
        for(String fault:List.of("index","size","duplicate","overflow","facing","chests")){
            pack(src,fault);
            log=packs.reload();
            assert log.contains("blockhide")&&packs.all().get("blockhide").hash().equals(pack.hash()):log;
            System.out.println(fault+" "+log);
            original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
        }
        Files.write(zip,good);
        var cold=new Packs(Path.of("."));
        log=cold.reload();
        assert cold.all().size()==8 && cold.all().get("blockhide").hash().equals(pack.hash()):log;
        System.out.println("PASS 60 Game rounds, 6 invalid revisions, cold reload "+sha);
    }
}
