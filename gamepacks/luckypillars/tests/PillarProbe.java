package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

// Loading, generated board and revision isolation only. No server world or packets.
final class PillarProbe {
    static final String ID="luckypillars";

    static void rejected(Packs loader,Path file,String name,String retained)throws Exception{
        Files.write(file,CoreProbe.archive(Path.of(name)));
        var status=loader.reload();
        assert loader.all().get(ID).hash().equals(retained):name+" "+status;
        var cold=new Packs(file.getParent().getParent());
        cold.reload();
        assert cold.all().isEmpty():name;
    }

    static void bounds(Game game,UUID id)throws Exception{
        var board=game.board();
        var world=new BuildProbe(board);
        // Resolve only on #101 so legacy refusal checks compile with their own JAR.
        var ledger=BuildLedger.class.getDeclaredConstructor(int.class,Set.class,BuildLedger.World.class,boolean.class)
                .newInstance(board.islandBoundary(),board.cells().keySet(),world,true);
        var bag=new MatchStorage(game.supply.allowed,new FoundationProbe.Snapshot());
        var stone=new MatchStorage.Stack("stone",1);
        assert bag.enter(id)&&bag.grant(id,stone);
        for(var p:List.of(new Pos(30,159,1),new Pos(0,160,0),new Pos(0,-25,0),
                new Pos(0,-26,0),board.starts().getFirst())){
            assert !bag.spend(id,0,stone,()->ledger.place(id,Map.of(p,"stone"),1,0));
            assert stone.equals(bag.get(id,0))&&ledger.cells.isEmpty();
        }
        var edge=new Pos(30,159,0);
        assert bag.spend(id,0,stone,()->ledger.place(id,Map.of(edge,"stone"),2,0));
        assert bag.get(id,0)==null && world.blocks.containsKey(edge);
        assert ledger.dismantle(id,edge,3) && world.blocks.equals(board.cells());
        assert bag.leave(id);
    }

    static void boards(Api.Pack pack)throws Exception{
        var plans=Files.readAllLines(Path.of("centers.txt"));
        int games=0,spawns=0;
        for(var mode:Room.modes(pack)){
            List<UUID> ids=new ArrayList<>();
            for(int n=1;n<=16;n++){
                ids.add(new UUID(0,n));
                var game=new Game(pack,List.copyOf(ids),0,42,mode);
                var board=game.board();
                ArenaGeometry.validate(board);
                assert board.islandBoundary()==30 && board.starts().size()==n;
                var coords=Arrays.stream(plans.get(n-1).split(" ")).mapToInt(Integer::parseInt).toArray();
                var expected=new HashMap<Pos,String>();
                for(int x=-30;x<=30;x++)for(int z=-30;z<=30;z++)
                    if(x*x+z*z<=900)expected.put(new Pos(x,-25,z),"minecraft:glass");
                for(int i=0;i<n;i++){
                    int x=coords[2+i*2],z=coords[3+i*2];
                    assert ArenaGeometry.spawn(board,i,n).equals(new Pos(x,0,z));
                    for(int y=-19;y<=0;y++)expected.put(new Pos(x,y,z),"minecraft:bedrock");
                    spawns++;
                }
                assert expected.size()==2821+20*n && expected.equals(board.cells()):mode.id()+" "+n;
                assert game.fields(ids.getFirst()).stream().noneMatch(f->f.id().equals("center"));
                bounds(game,ids.getFirst());
                games++;
            }
        }
        assert games==64 && spawns==544;
        System.out.println("PASS #101 64 boards, 544 spawns, exact glass and bedrock");
    }

    public static void main(String[] args)throws Exception{
        var root=Path.of("pillar-test");
        var file=Files.createDirectories(root.resolve("packs")).resolve("luckypillars.zip");
        Files.copy(Path.of("verified.zip"),file);
        var loader=new Packs(root);
        loader.reload();
        var previous=loader.all().get(ID);
        if(!args[0].equals("pillars")){
            rejected(loader,file,"pillars",previous.hash());
            rejected(loader,file,"events",previous.hash());
            System.out.println("PASS pre-101 loader rejects pillars and retains archive");
            return;
        }
        Files.write(file,CoreProbe.archive(Path.of("pillars")));
        var status=loader.reload();
        var pack=loader.all().get(ID);
        assert !pack.hash().equals(previous.hash()):status;
        boards(pack);
        RevisionProbe.check(pack,true);
        rejected(loader,file,"undeclared",pack.hash());
        rejected(loader,file,"with-center",pack.hash());
        Files.write(file,Files.readAllBytes(Path.of("verified.zip")));
        loader.reload();
        assert loader.all().get(ID).hash().equals(previous.hash());
        System.out.println("PASS #101 invalid fixtures rejected, rollback restored");
    }
}
