package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

// The old arena is only a fixture. Check the revised supply independently of world features.
final class RevisionProbe implements SupplyClock.Sink {
    int tick,grants,multi,forced;
    boolean single,shared;
    Stack first;
    final Map<UUID,Integer> misses=new HashMap<>();
    final Set<String> blocks=new HashSet<>();
    final Set<UUID> recipients=new HashSet<>();
    public void preview(UUID id,int tier,long due){}
    public void issue(UUID id,List<Stack> groups,int tier){
        assert tier>=0 && groups.size()==1 && tick%100==0 && recipients.add(id);
        var stack=groups.getFirst();
        if(stack.count()!=1)multi++;
        if(shared){
            if(recipients.size()==1)first=stack;
            else assert first.equals(stack);
        }
        int prior=misses.getOrDefault(id,0);
        boolean build=blocks.contains(stack.key());
        if(prior==2){
            assert build && stack.count()==(single?1:12);
            forced++;
        }
        misses.put(id,build?0:prior+1);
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
            probe.single=single;
            probe.shared=mode.id().equals("sync");
            probe.misses.clear();
            probe.blocks.clear();
            for(var entry:game.supply.entries)if(entry.category().equals("build"))probe.blocks.add(entry.key());
            int before=probe.forced;
            var clock=new SupplyClock(game.supply,ids,game.supplySeed);
            int end=mode.id().equals("speed")?2700:5400;
            for(int t=0;t<end;t++){
                probe.tick=t;
                probe.recipients.clear();
                clock.tick(t,online,probe);
                clock.tick(t,online,probe);
                assert probe.recipients.size()==(t%100==0?16:0);
            }
            assert probe.forced>before:mode.id();
        }
        assert modes==4 && probe.grants==3024;
        assert single?probe.multi==0:probe.multi>0;
        System.out.println("empty start + 100 tick PASS grants="+probe.grants+" multi="+probe.multi+" forced="+probe.forced);
    }

    static void rollback(Path file,Packs loader,Api.Pack single)throws Exception{
        var ids=List.of(new UUID(0,1),new UUID(0,2));
        var online=Set.copyOf(ids);
        var game=new Game(single,ids,0,42);
        var clock=new SupplyClock(game.supply,ids,game.supplySeed);
        var sink=new RevisionProbe();
        sink.single=true;
        for(var entry:game.supply.entries)if(entry.category().equals("build"))sink.blocks.add(entry.key());
        clock.tick(0,online,sink);
        assert sink.grants==2;

        Files.write(file,CoreProbe.archive(Path.of("mixed")));
        var status=loader.reload();
        assert status.contains("≥12") && loader.all().get(single.id()).hash().equals(single.hash()):status;
        var empty=new Packs(file.getParent().getParent());
        empty.reload();
        assert empty.all().isEmpty();
        sink.recipients.clear();
        sink.tick=100;
        clock.tick(100,online,sink);
        assert sink.grants==4;

        Files.write(file,Files.readAllBytes(Path.of("verified.zip")));
        loader.reload();
        var old=loader.all().get(single.id());
        assert !old.hash().equals(single.hash());
        var restored=new Game(old,ids,0,42);
        assert restored.supply.initial(0).getFirst().count()==16;
        assert game.supply.initial.isEmpty();
        for(int t=200;t<=2400;t+=100){
            sink.tick=t;
            sink.recipients.clear();
            clock.tick(t,online,sink);
        }
        assert sink.grants==50 && sink.multi==0 && sink.forced>0;
        Files.write(file,CoreProbe.archive(Path.of("single")));
        loader.reload();
        assert loader.all().get(single.id()).hash().equals(single.hash());
        assert restored.supply.initial(0).getFirst().count()==16;
        System.out.println("PASS mixed rejection, cold refusal, archived rollback, active clock and reapply");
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
            assert args[0].equals("legacy"):"single pool unexpectedly rejected: "+status;
            assert status.contains("rules.supply") && status.contains("≥12"):status;
            var clean=new Packs(root);
            clean.reload();
            assert clean.all().isEmpty();
            System.out.println("BLOCKED #103 single item rejected; previous revision retained");
        }else{
            assert Set.of("single","pillars").contains(args[0]):status;
            check(next,true);
            rollback(file,loader,next);
        }
    }
}
