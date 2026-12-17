package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** Relative to camera release. Offline seats advance their stream without receiving missed items. */
final class SupplyClock {
    interface Sink {
        void issue(UUID id,List<Stack> groups,int tier);
        void preview(UUID id,int tier,long due);
    }
    private final SupplyPlan plan;
    private final List<UUID> order;
    private final Map<UUID,SupplyPlan.Deck> decks=new LinkedHashMap<>();
    private final Map<SupplyPlan.Deck,SupplyPlan.Award> locked=new HashMap<>();
    long due,last=-1;
    SupplyClock(SupplyPlan plan,Collection<UUID> seats,long seed){
        this.plan=plan;order=List.copyOf(seats);
        var random=new Random(seed);
        var shared=plan.new Deck(seed);
        for(UUID id:seats)decks.put(id,plan.shared?shared:plan.new Deck(random.nextLong()));
    }
    void tick(long elapsed,Set<UUID> online,Sink sink){
        tick(elapsed,online,sink,order);
    }
    void tick(long elapsed,Set<UUID> online,Sink sink,List<UUID> seats){
        if(elapsed<=last)return;
        last=elapsed;
        if(elapsed>=due){
            lock();
            decks.forEach((id,deck)->{
                if(!online.contains(id))return;
                if(due==0&&!plan.initial.isEmpty())sink.issue(id,plan.initial(seats.indexOf(id)),-1);
                var award=locked.get(deck);
                sink.issue(id,List.of(award.stack()),award.tier());
            });
            locked.clear();
            due=elapsed+plan.phase(elapsed).interval();
        }
        if(elapsed>=due-40&&locked.isEmpty()){
            lock();
            decks.forEach((id,deck)->{
                if(online.contains(id))sink.preview(id,locked.get(deck).tier(),due);
            });
        }
    }
    boolean boost(UUID id){
        if(plan.shared||decks.get(id).lucky!=0)return false;
        decks.get(id).lucky=3;
        return true;
    }
    boolean advance(long now,long end){
        if(plan.shared||due<=now+1||due>=end)return false;
        due=now+(due-now+1)/2;
        return true;
    }
    private void lock(){
        for(var deck:decks.values())locked.computeIfAbsent(deck,d->d.draw(due));
    }
}
