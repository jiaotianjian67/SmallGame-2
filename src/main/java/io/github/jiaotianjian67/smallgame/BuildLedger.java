package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

/** Room-local edit ledger. Successful writes only, guarded by the server-thread world adapter. */
final class BuildLedger {
    interface World {
        boolean empty(Pos p);
        default void attach(BuildLedger ledger){}
        default boolean wettable(Pos p){return empty(p);}
        default void water(Pos p,int depth){}
        default void dry(Pos p){}
        default boolean accepts(Pos p,String block){return true;}
        void place(Pos p,String block);
        void erase(Pos p);
    }
    record Cell(UUID owner,long expires){}
    private final int radius,top,base;
    private final Map<UUID,Integer> counts=new HashMap<>();
    private final Map<UUID,Long> last=new HashMap<>();
    final Map<Pos,Cell> cells=new HashMap<>();
    final TreeMap<Integer,Set<Pos>> heights=new TreeMap<>();
    final TreeMap<Long,Set<Pos>> expiry=new TreeMap<>();
    final Set<Pos> water=new HashSet<>();
    private final World world;
    private final Set<Pos> fixed;
    private long stamp=-1;
    private int writes,platformCells;
    private static final UUID PLATFORM=new UUID(0,0);
    void platform(Pos pos){
        if(cells.putIfAbsent(pos,new Cell(PLATFORM,0))==null)platformCells++;
    }
    double bottom=-24,limit=Double.POSITIVE_INFINITY;
    BuildLedger(int boundary,Set<Pos> fixed,World world){
        this(boundary,fixed,world,false);
    }
    BuildLedger(int boundary,Set<Pos> fixed,World world,boolean pillars){
        top=pillars?159:16;
        base=pillars?-24:-8;
        radius=pillars?boundary:boundary-4;this.world=world;this.fixed=fixed;world.attach(this);
        if(!pillars)for(var p:fixed)at(p).add(p);
    }
    private Set<Pos> at(Pos p){return heights.computeIfAbsent(p.y(),k->new LinkedHashSet<>());}
    boolean legal(Pos p){
        return inside(p)&&world.empty(p);
    }
    private boolean inside(Pos p){
        return p.y()>=base&&p.y()<=top&&p.y()>=bottom&&p.x()*1L*p.x()+p.z()*1L*p.z()<=Math.min(radius*radius,limit*limit)
            &&!fixed.contains(p)&&!cells.containsKey(p);
    }
    boolean busy(long now){return now==stamp&&writes>=128;}
    private boolean budget(long now){
        if(now>stamp){stamp=now;writes=0;}
        return now==stamp&&writes<128;
    }
    boolean place(UUID id,Map<Pos,String> batch,long now,int life){
        int n=batch.size();
        if(n==0||n>25||last.getOrDefault(id,-1L)>=now||!budget(now)||writes+n>128
            ||cells.size()-platformCells+n>4096||counts.getOrDefault(id,0)+n>512||!batch.entrySet().stream().allMatch(e->"flow".equals(e.getValue())?inside(e.getKey())&&world.wettable(e.getKey()):legal(e.getKey())))return false;
        for(var e:batch.entrySet()){
            if(e.getValue()==null||!e.getValue().equals("flow")&&!world.accepts(e.getKey(),e.getValue()))return false;
        }
        long until=life==0?0:now+life;
        for(var e:batch.entrySet()){
            var p=e.getKey();
            if(e.getValue().equals("flow")){water.add(p);world.water(p,0);}
            else world.place(p,e.getValue());
            cells.put(p,new Cell(id,until));at(p).add(p);
            if(life!=0)expiry.computeIfAbsent(until,k->new HashSet<>()).add(p);
        }
        last.put(id,now);counts.merge(id,n,Integer::sum);writes+=n;return true;
    }
    boolean flow(UUID id,Pos source,long now){
        if(water.size()>=128)return false;
        return place(id,Map.of(source,"flow"),now,0);
    }
    // Vanilla chooses timing, neighbours and levels. This gate only enforces room ownership and budgets.
    boolean liquid(Pos from,Pos to,int depth,long now){
        if(!water.contains(from)||!budget(now))return false;
        if(water.contains(to)){
            if(depth<0)erase(to);
            else {world.water(to,depth);writes++;}
            return true;
        }
        var owner=cells.get(from).owner();
        if(depth<0||water.size()>=128||cells.size()-platformCells>=4096||counts.getOrDefault(owner,0)>=512
            ||!inside(to)||!world.wettable(to))return false;
        world.water(to,depth);
        cells.put(to,new Cell(owner,0));water.add(to);at(to).add(to);
        counts.merge(owner,1,Integer::sum);writes++;
        return true;
    }
    boolean dismantle(UUID id,Pos pos,long now){
        if(!cells.containsKey(pos)||last.getOrDefault(id,-1L)>=now||!budget(now))return false;
        erase(pos);last.put(id,now);return true;
    }
    private void erase(Pos pos){
        if(water.remove(pos))world.dry(pos);else world.erase(pos);
        writes++;
        var old=cells.remove(pos);
        if(old!=null){
            if(old.owner.equals(PLATFORM))platformCells--;else counts.merge(old.owner,-1,Integer::sum);
            if(old.expires>0)expiry.get(old.expires).remove(pos);
        }
        at(pos).remove(pos);
    }
    void advance(long tick,double line){
        bottom=Math.max(bottom,line);
        while(budget(tick)&&!heights.isEmpty()&&heights.firstKey()<bottom){
            var set=heights.firstEntry().getValue();
            if(set.isEmpty())heights.pollFirstEntry();else erase(set.iterator().next());
        }
        while(budget(tick)&&!expiry.isEmpty()&&expiry.firstKey()<=tick){
            var set=expiry.firstEntry().getValue();
            if(set.isEmpty())expiry.pollFirstEntry();else erase(set.iterator().next());
        }
    }
}
