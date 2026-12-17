package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

// Use the loaded Game's real plan, clock, RNG and storage. Online membership is synthetic.
final class ClockProbe implements SupplyClock.Sink {
    final Map<String,SupplyPlan.Entry> entries=new HashMap<>();
    final Map<UUID,List<SupplyPlan.Entry>> history=new HashMap<>();
    final Map<UUID,Map<Long,Integer>> previews=new HashMap<>();
    final Set<UUID> online=new LinkedHashSet<>();
    final List<UUID> seats=new ArrayList<>();
    final Map<Integer,Stack> reference=new HashMap<>();
    final Map<UUID,Integer> seen=new HashMap<>();
    final MatchStorage bags;
    final SupplyClock clock;
    final boolean shared,speed;
    final Map<UUID,String> concrete=new HashMap<>();
    int now,grants,initial,forced,locked,independent,overflow;

    ClockProbe(Api.Pack pack,Room.Mode mode){
        for(int i=1;i<=16;i++)seats.add(new UUID(1,i));
        online.addAll(seats);
        var game=new Game(pack,seats,0,42,mode);
        var plan=Objects.requireNonNull(game.supply);
        speed=mode.id().equals("speed");
        shared=mode.id().equals("sync");
        assert plan.shared==shared && plan.buildReduction==(speed?4:0);
        for(var e:plan.entries)entries.put(e.key(),e);
        assert entries.size()==Map.of("classic",122,"speed",100,"sync",112,"build",97).get(mode.id());
        for(int i=0;i<16;i++)concrete.put(seats.get(i),plan.initial(i).getFirst().key());
        RewardProbe.check(plan);
        bags=new MatchStorage(plan.allowed,new FoundationProbe.Snapshot());
        for(var id:seats)assert bags.enter(id);
        clock=new SupplyClock(plan,seats,game.supplySeed);
    }
    public void preview(UUID id,int tier,long due){
        assert online.contains(id) && due-now<=40 && due>now;
        assert previews.computeIfAbsent(id,k->new HashMap<>()).put(due,tier)==null;
    }
    public void issue(UUID id,List<Stack> groups,int tier){
        assert online.contains(id) && groups.size()==1;
        var stack=groups.getFirst();
        if(tier<0){
            assert now==0 && stack.count()==16 && stack.key().endsWith("_concrete");
            assert stack.key().equals(concrete.get(id));
            initial++;
        }else{
            Integer prior=seen.put(id,now);
            assert prior==null || prior<now;
            var e=entries.get(stack.key());
            assert e!=null && e.tier()==tier && stack.count()>=e.min() && stack.count()<=e.max();
            assert now>=e.after() && now<e.until();
            if(now>0 && !id.equals(seats.get(14))){
                assert previews.get(id).remove((long)now)==tier;
                locked++;
            }
            if(id.equals(seats.getFirst()))reference.put(now,stack);
            else if(shared)assert stack.equals(reference.get(now));
            else if(!stack.equals(reference.get(now)))independent++;
            var h=history.computeIfAbsent(id,k->new ArrayList<>());
            // Seat 15 misses draws during a disconnect. Its hidden history still advances.
            if(!id.equals(seats.get(14))){
                boolean guarantee=h.size()>=2&&h.reversed().stream().limit(2).noneMatch(x->x.category().equals("build"));
                if(speed&&e.category().equals("build"))
                    assert stack.count()<=Math.max(e.max()-4,guarantee?12:e.min());
                assert h.isEmpty()||h.getLast()!=e;
                if(h.size()>=2){
                    var a=h.getLast().category();
                    var b=h.get(h.size()-2).category();
                    assert !a.equals(b)||!a.equals(e.category());
                    if(!a.equals("build")&&!b.equals("build")){
                        assert e.category().equals("build")&&stack.count()>=12;
                        forced++;
                    }
                }
                if(tier>=3)assert h.reversed().stream().limit(tier==3?2:6).noneMatch(x->x.tier()==tier);
                if(e.category().equals("fun"))
                    assert h.reversed().stream().limit(3).noneMatch(x->x.category().equals("fun"));
            }
            h.add(e);
            grants++;
        }
        long serial=grants+initial;
        var result=bags.issue(id,serial,groups,-1);
        if(result==MatchStorage.Result.NOTICE_REQUIRED){
            result=bags.issue(id,serial,groups,bags.oldest(id));
            overflow++;
        }
        assert result==MatchStorage.Result.QUEUED||result==MatchStorage.Result.APPLIED;
    }
    void run(){
        int due=0,expected=0;
        for(now=0;now<(speed?2700:5400);now++){
            if(now==215)online.remove(seats.get(14));
            if(now==370)online.add(seats.get(14));
            if(now==700){
                online.remove(seats.getLast());
                assert bags.leave(seats.getLast());
            }
            if(now==due){
                expected+=online.size();
                due+=speed?(now<1200?50:now<1800?40:30):(now<2400?100:now<3600?60:40);
            }
            clock.tick(now,online,this);
            clock.tick(now,online,this);
            assert grants==expected && clock.due==due;
        }
        assert initial==16 && forced>0 && overflow>0 && locked>0;
        assert shared?independent==0:independent>0;
        assert seen.get(seats.getLast())<700 && seen.get(seats.get(14))>370;
        assert history.get(seats.getFirst()).size()==(speed?69:89);
    }
}
