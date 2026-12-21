package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;
import io.github.jiaotianjian67.smallgame.SupplyClock.Event;

final class EventProbe implements SupplyClock.Sink {
    final Set<String> blocks=new HashSet<>();
    final Set<Event> seen=EnumSet.noneOf(Event.class);
    final Map<UUID,Integer> preview=new HashMap<>();
    Event last,active;
    boolean shared;
    int interval,now,count,total,events;
    Stack first;

    public void event(Event event,long tick){
        assert now==tick && tick>0 && tick%interval==0 && event!=last && active==null;
        assert !shared || event!=Event.SAME;
        seen.add(event);
        active=last=event;
        events++;
    }
    public void preview(UUID id,int tier,long due){
        assert due==now+40 && preview.put(id,tier)==null;
    }
    public void issue(UUID id,List<Stack> groups,int tier){
        assert now%100==0 && groups.size()==1 && groups.getFirst().count()==1;
        if(now>0)assert preview.remove(id)==tier;
        var item=groups.getFirst();
        assert !item.key().equals("hourglass");
        if(active==Event.BUILD)assert blocks.contains(item.key());
        if(count==0)first=item;
        if(shared||active==Event.SAME)assert item.equals(first);
        count++;total++;
    }
    void run(Api.Pack pack,Room.Mode mode){
        var ids=new ArrayList<UUID>();
        for(int i=1;i<=16;i++)ids.add(new UUID(0,i));
        var online=Set.copyOf(ids);
        shared=mode.id().equals("sync");
        interval=mode.id().equals("speed")?300:600;
        for(int seed=0;seed<8;seed++){
            var game=new Game(pack,ids,0,seed,mode);
            var plan=game.supply;
            assert plan.initial.isEmpty() && plan.eventInterval==interval;
            for(var e:plan.entries)if(e.category().equals("build"))blocks.add(e.key());
            var clock=new SupplyClock(plan,ids,game.supplySeed);
            last=null;
            preview.clear();
            for(now=0;now<interval*9;now++){
                count=0;active=null;
                clock.tick(now,online,this);
                clock.tick(now,online,this);
                assert count==(now%100==0?16:0);
                assert (active!=null)==(now>0&&now%interval==0);
            }
        }
        assert events==64 && total==interval*9/100*16*8;
        assert seen.equals(shared?EnumSet.of(Event.GRAVITY,Event.BUILD):EnumSet.allOf(Event.class));
        System.out.println("PASS events "+mode.id()+" events="+events+" grants="+total+" "+seen);
    }

    public static void main(String[] args)throws Exception{
        Path packDir=Path.of(args[0]);
        byte[] data=CoreProbe.archive(packDir.resolve("src"));
        var candidate=packDir.resolve("releases/1.0.1/candidate-01/luckypillars.zip");
        if(Files.exists(candidate)){
            assert Arrays.equals(data,Files.readAllBytes(candidate));
            data=Files.readAllBytes(candidate);
        }
        var root=Path.of("event-test");
        var file=Files.createDirectories(root.resolve("packs")).resolve("luckypillars.zip");
        Files.write(file,data);
        var loader=new Packs(root);
        var status=loader.reload();
        var pack=Objects.requireNonNull(loader.all().get(PillarProbe.ID),status);
        PillarProbe.boards(pack);
        LavaProbe.check(pack);
        RevisionProbe.check(pack,true);
        for(var mode:Room.modes(pack))new EventProbe().run(pack,mode);
        for(var name:List.of("missing-events","hourglass"))
            PillarProbe.rejected(loader,file,name,pack.hash());
        var players=List.of(new UUID(0,1),new UUID(0,2));
        var live=new Game(pack,players,0,12);
        Files.write(file,Files.readAllBytes(Path.of("verified.zip")));
        loader.reload();
        assert !loader.all().get(PillarProbe.ID).hash().equals(pack.hash());
        var old=new Game(loader.all().get(PillarProbe.ID),players,0,12);
        assert live.board().pillars() && live.supply.eventInterval==600;
        assert !old.board().pillars() && old.supply.initial(0).getFirst().count()==16;
        Files.write(file,data);
        loader.reload();
        assert !old.board().pillars() && old.supply.eventInterval==0;
        assert loader.all().get(PillarProbe.ID).hash().equals(pack.hash());
        Files.write(Path.of("verified101.zip"),data,StandardOpenOption.CREATE_NEW);
    }
}
