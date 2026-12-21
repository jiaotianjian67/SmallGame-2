package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;

public class MarketProbe {
    public static void main(String[] args)throws Exception{
        if(!MarketProbe.class.desiredAssertionStatus())throw new AssertionError();
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        var old=packs.all().get("blockhide");
        assert old!=null:log;
        RuntimeProbe.pack(Path.of("valid"),"");
        log=packs.reload();
        var pack=packs.all().get("blockhide");
        assert pack!=null&&!pack.hash().equals(old.hash()):log;
        var modes=Room.modes(pack);
        assert modes.size()==2;
        for(var mode:modes)for(int n=2;n<=16;n++){
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++)ids.add(new UUID(0,i));
            var game=new Game(pack,ids,0,23,mode);
            var m=game.search;
            int size=n<=5?49:63;
            assert game.board().size()==size;
            assert m.round.infection==mode.id().equals("infection");
            assert m.decor.size()==(n<=5?144:192);
            assert m.town.blocks.size()==(n<=5?3935:5914);
            assert m.town.roads.size()==(n<=5?1904:3327);
            assert game.board().cells().keySet().containsAll(m.decor.keySet());
            try(var input=new Scanner(Path.of(size+".txt"))){
                int count=0;
                while(input.hasNextInt()){
                    var pos=new Api.Pos(input.nextInt(),0,input.nextInt());
                    assert m.town.roads.contains(pos)&&!m.town.spawns.contains(pos);
                    count++;
                }
                assert count==(n<=5?48:64);
            }
            game.tick(5500,Map.of(),null);
            assert game.done();
        }
        for(String fault:List.of("missing","oversize","budget","decor","compact","duplicate")){
            RuntimeProbe.pack(Path.of(fault),"");
            log=packs.reload();
            assert log.contains("blockhide")&&packs.all().get("blockhide").hash().equals(pack.hash()):log;
            System.out.println(fault+" "+log);
        }
        RuntimeProbe.pack(Path.of("valid"),"");
        var cold=new Packs(Path.of("."));
        cold.reload();
        assert cold.all().get("blockhide").hash().equals(pack.hash());
        Files.copy(Path.of("old.zip"),RuntimeProbe.zip,StandardCopyOption.REPLACE_EXISTING);
        cold.reload();
        assert cold.all().get("blockhide").hash().equals(old.hash());
        System.out.println("PASS 30 games, 6 rejects, cold reload, original restored");
    }
}
