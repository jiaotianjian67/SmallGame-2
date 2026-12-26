package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** Relative to camera release. Offline seats advance their stream without receiving missed items. */
final class SupplyClock {
    enum Event { BUILD, SAME, GRAVITY }
    private final Random events;
    private Event pending,previous;
    SpecialEvents.Settings settings;
    interface Sink {
        default void event(Event event,long tick){}
        default SupplyPlan.Award prepare(UUID id,SupplyPlan.Award raw,long due,Event event){return raw;}
        void issue(UUID id,List<Stack> groups,int tier);
        void preview(UUID id,int tier,long due);
    }
    private final SupplyPlan plan;
    private final List<UUID> order;
    private final Map<UUID,SupplyPlan.Deck> decks=new LinkedHashMap<>();
    private final Map<SupplyPlan.Deck,SupplyPlan.Award> locked=new HashMap<>();
    long due,last=-1;
    int interval;
    SupplyClock(SupplyPlan plan,Collection<UUID> seats,long seed){
        this.plan=plan;order=List.copyOf(seats);
        events=new Random(seed^0xD7A127L);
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
            prepare(sink);
            if(pending!=null){sink.event(pending,due);previous=pending;pending=null;}
            decks.forEach((id,deck)->{
                if(!online.contains(id))return;
                if(due==0&&!plan.initial.isEmpty())sink.issue(id,plan.initial(seats.indexOf(id)),-1);
                var award=locked.get(deck);
                sink.issue(id,List.of(award.stack()),award.tier());
            });
            locked.clear();
            due=elapsed+(interval>0?interval:plan.phase(elapsed).interval());
        }
        if(elapsed>=due-40&&locked.isEmpty()){
            prepare(sink);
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
        if(plan.eventInterval!=0||plan.shared||due<=now+1||due>=end)return false;
        due=now+(due-now+1)/2;
        return true;
    }
    private void prepare(Sink sink){
        if(!locked.isEmpty())return;
        lock();
        if(plan.shared){
            var id=order.getFirst();
            var deck=decks.get(id);
            locked.put(deck,sink.prepare(id,locked.get(deck),due,pending));
        }else decks.forEach((id,deck)->locked.put(deck,sink.prepare(id,locked.get(deck),due,pending)));
    }
    private void lock(){
        if(!locked.isEmpty())return;
        if(plan.eventInterval!=0&&due>0&&due%plan.eventInterval==0){
            var choices=EnumSet.allOf(Event.class);
            if(plan.shared)choices.remove(Event.SAME);
            if(settings!=null)choices.removeIf(e->!settings.allowed(SpecialEvents.Kind.valueOf(e.name())));
            if(choices.isEmpty()){for(var deck:decks.values())locked.computeIfAbsent(deck,d->d.draw(due));return;}
            if(choices.size()>1)choices.remove(previous);
            pending=List.copyOf(choices).get(events.nextInt(choices.size()));
            if(pending!=Event.GRAVITY){
                var unique=new LinkedHashSet<>(decks.values());
                boolean build=pending==Event.BUILD||unique.stream().anyMatch(SupplyPlan.Deck::needsBuild);
                var weights=plan.phase(due).weights();
                var pool=plan.entries.stream().filter(x->x.tier()<3&&weights[x.tier()]>0
                    &&x.after()<=due&&due<x.until()&&!x.category().equals("fun")
                    &&(!build||x.category().equals("build"))).toList();
                // A common low tier keeps rare cooldowns intact. A one-entry pool may have to repeat.
                var fresh=pool.stream().filter(x->unique.stream().noneMatch(d->d.history.peekFirst()==x)).toList();
                var options=fresh.isEmpty()?pool:fresh;
                var common=options.get(events.nextInt(options.size()));
                for(var deck:unique){
                    var item=pending==Event.SAME?common:options.get(events.nextInt(options.size()));
                    locked.put(deck,deck.take(item));
                }
                return;
            }
        }
        for(var deck:decks.values())locked.computeIfAbsent(deck,d->d.draw(due));
    }
}
