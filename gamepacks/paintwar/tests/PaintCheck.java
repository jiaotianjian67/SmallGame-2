package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

// Offline probe only. The archive contains four UTF-8 JSON files.
public class PaintCheck {
    static final Effects sink=new Effects(){
        public void block(Pos cell,String id){}
        public void particle(Pos cell){}
    };
    static final Pos center=new Pos(0,0,0);
    static final List<UUID> seats=java.util.stream.IntStream.range(0,16)
        .mapToObj(i->new UUID(0,i+1)).toList();

    static void build(Path file,boolean square,int max) throws Exception {
        try(var out=new ZipOutputStream(Files.newOutputStream(file))){
            for(String part:List.of("manifest","arena","rules","views")){
                byte[] bytes=Files.readAllBytes(Path.of("src",part+".json"));
                if(part.equals("arena") && (square||max!=51)){
                    var json=com.google.gson.JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    var spec=json.getAsJsonObject("territory");
                    if(square) spec.addProperty("shape","square");
                    int[] sides=square?new int[]{21,31,37,45}:new int[]{25,35,43,max};
                    for(int i=0;i<4;i++) spec.getAsJsonArray("steps").get(i).getAsJsonObject().addProperty("size",sides[i]);
                    bytes=json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                var entry=new ZipEntry(part+".json");
                entry.setTimeLocal(LocalDateTime.of(2026,1,1,0,0));
                out.putNextEntry(entry);
                out.write(bytes);
                out.closeEntry();
            }
        }
    }

    static void matrix(Pack pack,boolean square) {
        var modes=Room.modes(pack);
        assert modes.size()==4;
        int[] areas=square?new int[]{441,961,1369,2025}:new int[]{441,901,1373,1961};
        for(var mode:modes)for(int n=2;n<=16;n++){
            var ids=seats.subList(0,n);
            Game game=new Game(pack,ids,0,82,mode);
            ArenaGeometry.validate(game.board());
            var t=game.territory;
            assert t.cells.size()==areas[(n-1)/4] && t.owners.isEmpty();
            assert new HashSet<>(t.starts()).size()==n;
            assert game.board().cells().values().stream().allMatch("minecraft:stone"::equals);
            UUID a=ids.get(0),b=ids.get(1);
            assert !t.offer(a,new Pos(100,0,0),1);
            assert !t.offer(a,center,Double.NaN);
            assert t.offer(a,center,2)&&!t.offer(a,center,0)&&t.offer(b,center,2);
            game.tick(1,Map.of(),sink);
            assert t.owners.isEmpty();
            assert t.offer(b,center,2)&&t.offer(a,center,1);
            game.tick(2,Map.of(),sink);
            assert t.points(a)==1&&t.points(b)==0;
            assert game.fields(a).stream().filter(f->f.id().equals("points")).findFirst().orElseThrow().value().equals("1");
            assert game.fields(a).stream().filter(f->f.id().equals("color")).findFirst().orElseThrow().value().equals("1号·红");
            assert t.offer(b,center,1);
            game.tick(3,Map.of(),sink);
            boolean steal=Set.of("contest","team").contains(mode.id());
            assert t.points(b)==(steal?1:0);
            if(mode.id().equals("fade")){
                assert t.offer(a,center,1);
                game.tick(4,Map.of(),sink);
                game.tick(302,Map.of(),sink);
                assert t.points(a)==1;
                assert t.offer(b,center,1);
                game.tick(304,Map.of(),sink);
                assert t.points(b)==1&&t.points(a)==0;
                game.tick(604,Map.of(),sink);
                assert t.owners.isEmpty();
            }
            if(mode.id().equals("team")&&n>=4)assert t.points(ids.get(3))==1;
            if(n>2){
                game.eliminate(steal?b:a,605,"exit");
                game.tick(605,Map.of(),sink);
                assert t.owners.size()==(mode.id().equals("team")?1:0);
            }
            assert !game.done();
            game.tick(2400,Map.of(),sink);
            assert game.done()&&!t.offer(a,center,1);
            assert Arrays.stream(t.scores).sum()==t.owners.size();
        }
    }

    static void ending(Pack pack) {
        var ids=seats.subList(0,2);
        var game=new Game(pack,ids,0,1);
        var other=new Game(pack,ids,0,2);
        var t=game.territory;
        int tick=0;
        for(Pos p:t.cells){
            assert !game.done()&&t.offer(ids.get(tick%2),p,1);
            game.tick(++tick,Map.of(),sink);
        }
        assert game.done()&&t.winners.equals(List.of(ids.getFirst()));
        assert other.territory.owners.isEmpty();
        assert other.territory.offer(ids.getFirst(),center,0);
        other.tick(2399,Map.of(),sink);
        assert other.territory.offer(ids.getLast(),new Pos(1,0,0),1);
        other.tick(2400,Map.of(),sink);
        assert other.territory.winners.equals(ids);
    }

    public static void main(String[] args)throws Exception {
        if(!PaintCheck.class.desiredAssertionStatus())throw new IllegalStateException("enable -ea");
        Path root=Files.createTempDirectory(Path.of("build"),"paint-");
        var packs=new Packs(root);
        packs.reload();
        if(args.length>0){
            try(var entries=Files.newDirectoryStream(Path.of(args[0]),"*.zip")){
                for(Path old:entries) Files.copy(old,root.resolve("packs").resolve(old.getFileName()));
            }
            String initial=packs.reload();
            assert packs.all().size()==7:initial;
        }
        var oldPacks=Map.copyOf(packs.all());
        var file=root.resolve("packs/paintwar.zip");
        build(file,false,51);
        var report=packs.reload();
        var pack=packs.all().get("paintwar");
        assert pack!=null:report;
        for(var old:oldPacks.values())assert old.hash().equals(packs.all().get(old.id()).hash());
        matrix(pack,false);
        ending(pack);
        build(file,false,53);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(pack.hash());
        build(file,true,45);
        packs.reload();
        var square=packs.all().get("paintwar");
        assert !square.hash().equals(pack.hash());
        matrix(square,true);
        ending(square);
        assert new Game(pack,seats,0,1).territory.cells.size()==1961;
        build(file,false,51);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(pack.hash());
        for(var old:oldPacks.values())assert old.hash().equals(packs.all().get(old.id()).hash());
        System.out.println("preserved="+oldPacks.size());
        System.out.println("120 cases OK + full, tie, reload, rollback "+file+" "+pack.hash());
    }
}
