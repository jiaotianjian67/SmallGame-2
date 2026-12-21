package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class IslandProbe {
    public static void main(String[] args) throws Exception {
        var src=Path.of(args[0],"model","legacy");
        var root=Path.of("island-test");
        var dir=Files.createDirectories(root.resolve("packs"));
        try(var files=Files.list(Path.of(args[1]))){
            for(var p:files.filter(p->p.toString().endsWith(".zip")).toList())
                Files.copy(p,dir.resolve(p.getFileName()));
        }
        var loader=new Packs(root);
        loader.reload();
        var old=Set.copyOf(loader.all().keySet());
        assert old.size()==6 && !old.contains("luckypillars");
        var file=dir.resolve("luckypillars.zip");
        byte[] data=CoreProbe.archive(src);
        var candidate=Path.of(args[0]).resolve("releases/1.0.0/candidate-01/luckypillars.zip");
        if(Files.exists(candidate)){
            byte[] archived=Files.readAllBytes(candidate);
            assert Arrays.equals(archived,data):"candidate differs from tested source";
            data=archived;
        }
        Files.write(file,data);
        String status=loader.reload();
        var pack=Objects.requireNonNull(loader.all().get("luckypillars"),status);
        assert loader.all().size()==7 && loader.all().keySet().containsAll(old);
        var centers=Files.readAllLines(Path.of("centers.txt"));
        var cells=Files.readAllLines(Path.of("cells.txt"));
        var tops=com.google.gson.JsonParser.parseString(Files.readString(src.resolve("arena.json")))
                .getAsJsonObject().getAsJsonArray("tops");
        var fx=new Effects(){
            public void block(Pos p,String id){throw new AssertionError("unexpected terrain edit");}
            public void particle(Pos p){}
        };
        int builds=0,games=0,spawns=0,checked=0;
        int grants=0,forced=0,locked=0,overflow=0;
        for(var mode:Room.modes(pack)){
            ActionProbe.relics(pack,mode,fx);
            ViewProbe.check(pack,mode,fx);
            SurvivalProbe.check(pack,mode,fx);
            var probe=new ClockProbe(pack,mode);
            probe.run();
            grants+=probe.grants;forced+=probe.forced;locked+=probe.locked;overflow+=probe.overflow;
            var ids=new ArrayList<UUID>();
            for(int n=1;n<=16;n++){
                ids.add(new UUID(0,n));
                var game=new Game(pack,ids,0,19,mode);
                var b=game.board();
                ArenaGeometry.validate(b);
                ActionProbe.check(game);
                builds+=BuildProbe.check(game,ids);
                var a=Arrays.stream(centers.get(n-1).split(" ")).mapToInt(Integer::parseInt).toArray();
                assert b.starts().size()==n && b.islandBoundary()==a[0]+12;
                var expected=new HashMap<Pos,String>();
                for(int x=-a[1]/2;x<=a[1]/2;x++)for(int z=-a[1]/2;z<=a[1]/2;z++)
                    expected.put(new Pos(x,0,z),"minecraft:gold_block");
                for(int i=0;i<n;i++){
                    var seat=ArenaGeometry.spawn(b,i,n);
                    assert seat.equals(new Pos(a[2+2*i],0,a[3+2*i]));
                    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)for(int y=-19;y<=0;y++)
                        expected.put(new Pos(seat.x()+x,y,seat.z()+z),
                            "minecraft:"+(y<0?"smooth_stone":tops.get(i).getAsString()));
                    spawns++;
                }
                assert expected.equals(b.cells());
                var coords=new TreeSet<String>();
                for(var p:b.cells().keySet()){
                    assert ArenaGeometry.contains(b,p);
                    coords.add(p.x()+","+p.y()+","+p.z());
                }
                assert cells.get(n-1).equals(String.join(" ",coords));
                checked+=coords.size();
                var feet=new HashMap<UUID,Foot>();
                for(var id:ids)feet.put(id,new Foot(0,-24,0,false));
                game.tick(1,feet,fx);
                for(var id:ids)assert game.alive(id);
                feet.replaceAll((k,v)->new Foot(0,-24.01,0,false));
                game.tick(2,feet,fx);
                assert game.done() && game.winner()==null;
                games++;
            }
            ids.add(new UUID(0,17));
            try{new Game(pack,ids,0,19,mode);throw new AssertionError("17 seats");}
            catch(IllegalArgumentException e){assert e.getMessage().contains("16"):e;}
        }
        System.out.println("PASS core clocks "+grants+" grants, "+forced+" guarantees, "+locked+" preview checks, "+overflow+" notices");
        assert builds==544 && games==64 && spawns==544 && checked==101696;
        String views=Files.readString(src.resolve("views.json"));
        var arena=com.google.gson.JsonParser.parseString(Files.readString(src.resolve("arena.json"))).getAsJsonObject();
        arena.getAsJsonArray("islands").get(15).getAsJsonObject().getAsJsonArray("seats").remove(0);
        CoreProbe.write(file,src,arena.toString(),views);
        loader.reload();
        assert loader.all().get(pack.id()).hash().equals(pack.hash());
        var fresh=new Packs(root);
        fresh.reload();
        assert fresh.all().keySet().equals(old);
        CoreProbe.write(file,src,Files.readString(src.resolve("arena.json")),views.replace("幸运之柱","修订验证"));
        loader.reload();
        assert !loader.all().get(pack.id()).hash().equals(pack.hash());
        assert new Game(pack,List.of(new UUID(0,1)),0,1).title().equals("幸运之柱");
        Files.write(file,data);
        loader.reload();
        assert loader.all().get(pack.id()).hash().equals(pack.hash());
        Files.delete(file);
        loader.reload();
        assert loader.all().keySet().equals(old);
        Files.write(Path.of("verified.zip"),data,StandardOpenOption.CREATE_NEW);
        System.out.println("PASS views, reports, curves and overtime, island L1 64 games, 544 spawns and builds, 101696 cells, void, 17 refused, 6 legacy and rollback");
    }
}
