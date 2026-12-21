package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.*;

/** Bounded server-thread prefetch. Pending points keep their place until loaded. */
final class MarketQueue<T> {
    private final int goal;
    private final Deque<T> remaining;
    private final Map<T,Long> pending=new LinkedHashMap<>();
    private final Set<T> placed=new HashSet<>();
    MarketQueue(int goal,List<T> shuffled){
        if(goal<1||goal>10)throw new IllegalArgumentException("交易点上限越界");
        this.goal=goal;
        remaining=new ArrayDeque<>(new LinkedHashSet<>(shuffled));
    }
    int count(){return placed.size();}
    boolean done(){return count()==goal||pending.isEmpty()&&remaining.isEmpty();}
    void tick(long now,Consumer<T> acquire,Predicate<T> ready,Predicate<T> spawn,Consumer<T> release){
        for(var it=pending.entrySet().iterator();it.hasNext();){
            var e=it.next();var point=e.getKey();
            if(ready.test(point)){
                if(spawn.test(point))placed.add(point);
                else release.accept(point);
            }else if(now>=e.getValue())release.accept(point);
            else continue;
            it.remove();
        }
        if(pending.size()<2&&pending.size()+count()<goal&&!remaining.isEmpty()){
            var point=remaining.removeFirst();
            pending.put(point,now+100);
            acquire.accept(point);
        }
    }
    void close(Consumer<T> release){
        pending.keySet().forEach(release);placed.forEach(release);
        pending.clear();placed.clear();remaining.clear();
    }
}
