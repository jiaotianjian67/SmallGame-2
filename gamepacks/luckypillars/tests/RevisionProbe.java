package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

// The old arena is only a fixture. Check the revised supply independently of world features.
final class RevisionProbe implements SupplyClock.Sink {
    int tick,grants,multi;
    final Set<UUID> recipients=new HashSet<>();
    public void preview(UUID id,int tier,long due){}
    public void issue(UUID id,List<Stack> groups,int tier){
        assert tier>=0 && groups.size()==1 && tick%100==0 && recipients.add(id);
        if(groups.getFirst().count()!=1)multi++;
        grants++;
    }

    static void check(Api.Pack pack,boolean single){
        var probe=new RevisionProbe();
        List<UUID> ids=new ArrayList<>();
        for(int i=0;i<16;i++)ids.add(new UUID(1,i));
        var online=Set.copyOf(ids);
        int modes=0;
        for(var mode:Room.modes(pack)){
            modes++;
            var game=new Game(pack,ids,0,42,mode);
            assert game.supply.initial.isEmpty();
            var clock=new SupplyClock(game.supply,ids,game.supplySeed);
            int end=mode.id().equals("speed")?2700:5400;
            for(int t=0;t<end;t++){
                probe.tick=t;
                probe.recipients.clear();
                clock.tick(t,online,probe);
                clock.tick(t,online,probe);
                assert probe.recipients.size()==(t%100==0?16:0);
            }
        }
        assert modes==4 && probe.grants==3024;
        assert single?probe.multi==0:probe.multi>0;
        System.out.println("empty start + 100 tick PASS grants="+probe.grants+" multi="+probe.multi);
    }

    public static void main(String[] args)throws Exception{
        Path root=Path.of("revision-test");
        Path file=Files.createDirectories(root.resolve("packs")).resolve("luckypillars.zip");
        var loader=new Packs(root);
        Files.write(file,CoreProbe.archive(Path.of("control")));
        String status=loader.reload();
        var control=Objects.requireNonNull(loader.all().get("luckypillars"),status);
        check(control,false);
        Files.write(file,CoreProbe.archive(Path.of("single")));
        status=loader.reload();
        var next=loader.all().get("luckypillars");
        if(next.hash().equals(control.hash())){
            assert status.contains("rules.supply") && status.contains("≥12"):status;
            var clean=new Packs(root);
            clean.reload();
            assert clean.all().isEmpty();
            System.out.println("BLOCKED #103 single item rejected; previous revision retained");
        }else{
            check(next,true);
        }
    }
}
