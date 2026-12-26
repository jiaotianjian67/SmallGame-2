package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.Predicate;

/** Ray distance and line of sight are supplied by the server, never the client. */
final class CaptureRound {
    enum Button { ATTACK, INTERACT, INTERACT_AT, NET, EXTENDED }
    record Request(int seat,UUID target,Button button,boolean empty,boolean visible,double distance) {}
    record Contribution(int seat,UUID target,int ordinal,boolean complete) {}
    private static final class Target {
        final int required,expiry;
        int hits;
        Target(int required,int expiry){this.required=required;this.expiry=expiry;}
    }
    private final Map<UUID,Target> targets=new HashMap<>();
    private final int[] ready;
    private final int duration,cooldown;
    private final double reach;
    private int last=-1,priority;
    record Spawn(Api.Pos tile,String name,boolean baby,int life,int required,int speedPercent,int scalePercent,boolean agile,int armorColor,TargetProfiles.Look look) {
        Spawn(Api.Pos tile,String name,boolean baby,int life,int required,int speedPercent,int scalePercent,boolean agile,int armorColor){
            this(tile,name,baby,life,required,speedPercent,scalePercent,agile,armorColor,null);
        }
        // Vanilla WolfArmorLayer skips babies. Match their physical dimensions via the scale attribute.
        boolean nativeBaby(){return baby&&armorColor<0;}
        double entityScale(){return scalePercent/100.0*(baby&&!nativeBaby()?.5:1);}
        Spawn(Api.Pos tile,String name,boolean baby,int life,int required,int speedPercent,int scalePercent){
            this(tile,name,baby,life,required,speedPercent,scalePercent,false,-1);
        }
        Spawn(Api.Pos tile,String name,boolean baby,int life,int required,int speedPercent){
            this(tile,name,baby,life,required,speedPercent,100);
        }
        Spawn(Api.Pos tile,String name,boolean baby,int life,int required){this(tile,name,baby,life,required,100,100);}
    }
    interface World {
        void begin(int tick);
        boolean remove(UUID id);
        boolean present(UUID id);
        UUID spawn(Spawn request,int expiry);
    }
    // Only the combined operation is used by the world adapter. Raw register is for fixtures.
    List<Contribution> advance(int tick,Set<Integer> present,List<Request> inputs,World world,List<Spawn> refill) {
        if(tick<=last) return List.of();
        if(tick>=duration) {
            world.begin(tick);
            targets.clear();
            last=tick;
            return List.of();
        }
        if(overBudget(inputs) || refill.size()>4) throw new IllegalArgumentException("targets.capture 时刻预算超限");
        for(Spawn s:refill) if(s.armorColor< -1||s.armorColor>0xffffff||s.scalePercent<50 || s.scalePercent>200 || s.speedPercent<50 || s.speedPercent>200 || s.life<1 || s.life>1800 || s.required<1 || s.required>16)
            throw new IllegalArgumentException("targets.capture 补位参数无效");
        world.begin(tick);
        targets.keySet().removeIf(id->!world.present(id));
        var events=step(tick,present,inputs,world::remove);
        for(Spawn s:refill) {
            if(targets.size()>=64 || tick+1>=duration) break;
            int expiry=Math.min(duration,tick+s.life);
            UUID id=world.spawn(s,expiry);
            if(id==null) continue;
            try {register(id,s.required,expiry);}
            catch(RuntimeException e) {
                world.remove(id);
                targets.remove(id);
                throw e;
            }
        }
        return events;
    }
    boolean available(int seat,int tick){return seat>=0 && seat<ready.length && tick>=ready[seat] && tick<duration;}
    private boolean overBudget(List<Request> inputs){
        int normal=3*Math.max(16,ready.length);
        return inputs.size()>Math.max(128,5*ready.length) || inputs.size()>normal && inputs.stream().filter(r->r.button!=Button.NET).count()>normal;
    }
    int count(){return targets.size();}

    CaptureRound(int seats,int duration,int cooldown,double reach) {
        if(seats<1 || seats>32 || duration<1 || duration>72000 || cooldown<0 || cooldown>40
                || !Double.isFinite(reach) || reach<0.5 || reach>4)
            throw new IllegalArgumentException("targets.capture 参数越界");
        ready=new int[seats];
        this.duration=duration;
        this.cooldown=cooldown;
        this.reach=reach;
    }
    void register(UUID id,int required,int expiry) {
        if(required<1 || required>16 || expiry<=last || expiry>duration || targets.size()>=64
                || targets.putIfAbsent(Objects.requireNonNull(id),new Target(required,expiry))!=null)
            throw new IllegalArgumentException("targets.capture 目标无效");
    }
    List<Contribution> step(int tick,Set<Integer> present,List<Request> inputs,Predicate<UUID> remove) {
        if(tick<=last || tick>=duration) return List.of();
        if(overBudget(inputs)) throw new IllegalArgumentException("targets.capture 输入超限");
        last=tick;
        targets.values().removeIf(t->t.expiry<=tick);
        var sorted=inputs.stream().filter(r->r.seat>=0 && r.seat<ready.length && present.contains(r.seat)
                && ready[r.seat]<=tick && r.empty && r.visible && r.button!=null && r.distance>=0
                && r.distance<=(r.button==Button.NET?3:r.button==Button.EXTENDED?Math.max(3,reach):reach) && targets.containsKey(r.target))
                .sorted(Comparator.comparingDouble(Request::distance)
                        .thenComparingInt(r->Math.floorMod(r.seat-priority,ready.length))
                        .thenComparing(Request::target)).toList();
        var events=new ArrayList<Contribution>();
        var used=new HashSet<UUID>();
        var accepted=new BitSet();
        int[] nets=new int[ready.length];
        for(Request r:sorted) {
            if(accepted.get(r.seat) && (r.button!=Button.NET || nets[r.seat]==0 || nets[r.seat]>=5))continue;
            if(!used.add(r.target))continue;
            Target target=targets.get(r.target);
            boolean done=target.hits+1==target.required;
            if(done && !remove.test(r.target)) continue;
            if(done) targets.remove(r.target);
            boolean contested=sorted.stream().anyMatch(other->other.seat!=r.seat
                    && !accepted.get(other.seat) && r.target.equals(other.target) && other.distance==r.distance);
            if(contested)priority=(r.seat+1)%ready.length;
            accepted.set(r.seat);
            if(r.button==Button.NET)nets[r.seat]++;
            ready[r.seat]=tick+cooldown;
            events.add(new Contribution(r.seat,r.target,++target.hits,done));
        }
        return List.copyOf(events);
    }
}
