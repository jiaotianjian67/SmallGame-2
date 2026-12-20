package io.github.jiaotianjian67.smallgame;

import java.util.*;

/** One instance per match. Server-thread only. Keys identify immutable approved item variants. */
final class MatchStorage {
    static final int MENU=8, OFFHAND=36, HEAD=37, CHEST=38, LEGS=39, FEET=40, CURSOR=41;
    record Item(int limit,int armorSlot) {
        Item {
            if (limit<1 || limit>64 || armorSlot!=0 && (armorSlot<HEAD || armorSlot>FEET || limit!=1))
                throw new IllegalArgumentException("物品堆叠或装备槽非法");
        }
    }
    record Stack(String key,int count,int wear) {
        Stack(String key,int count){this(key,count,0);}
        Stack withCount(int next){return new Stack(key,next,wear);}
        Stack {
            if (wear<0 || key==null || key.isBlank() || count<1 || count>64) throw new IllegalArgumentException("物品非法");
        }
    }
    interface Backup {
        // Persist original player state before changes. Restore is idempotent across retries.
        boolean save(UUID player);
        boolean restore(UUID player);
    }
    private static final class Bag {
        final Stack[] slots = new Stack[CURSOR+1];
        final Deque<Reward> pending = new ArrayDeque<>();
        long lastSerial=-1;
        long revision;
        long tick=-1;
        int actions;
        boolean restoring;
        boolean accept(long now) {
            if (restoring || now<0 || now<tick) return false;
            if (now!=tick) { tick=now; actions=0; }
            if (actions>=8) return false;
            actions++;
            return true;
        }
    }
    private record Drop(Stack stack,long expiry) {}
    private record Reward(long serial,List<Stack> groups) {}
    enum Result { REJECTED, APPLIED, QUEUED, NOTICE_REQUIRED }
    private long sequence;
    private final Map<String,Item> allowed;
    private final Map<UUID,Bag> bags = new HashMap<>();
    private final Map<UUID,Drop> drops = new HashMap<>();
    private final Backup backup;

    MatchStorage(Map<String,Item> allowed,Backup backup) {
        this.allowed=Map.copyOf(allowed);
        this.backup=Objects.requireNonNull(backup);
    }
    boolean enter(UUID player) {
        if (bags.containsKey(player) || !backup.save(player)) return false;
        Bag bag=new Bag();
        bag.revision=++sequence;
        bags.put(player,bag);
        return true;
    }
    boolean leave(UUID player) {
        Bag bag=bags.get(player);
        if (bag==null) return true;
        bag.restoring=true;
        if (!backup.restore(player)) return false;
        bags.remove(player);
        return true;
    }
    boolean active(UUID player){
        Bag bag=bags.get(player);
        return bag!=null&&!bag.restoring;
    }
    boolean click(UUID player,int slot,boolean right,long tick,long expected){
        if(!current(player,expected)||slot>=CURSOR||!fits(slot,null))return false;
        Stack hand=get(player,CURSOR), target=get(player,slot);
        if(hand==null)return target!=null&&move(player,slot,CURSOR,right?(target.count()+1)/2:target.count(),tick,expected);
        if(target!=null&&!target.key().equals(hand.key()))return swap(player,slot,CURSOR,tick,expected);
        int space=allowed.get(hand.key()).limit()-(target==null?0:target.count());
        return move(player,CURSOR,slot,right?1:Math.min(space,hand.count()),tick,expected);
    }
    Stack get(UUID player,int slot) {
        return bags.get(player).slots[slot];
    }
    private boolean fits(int slot,Stack stack) {
        if (slot<0 || slot>CURSOR || slot==MENU) return false;
        if (stack==null) return true;
        Item item=allowed.get(stack.key());
        return item!=null && stack.count()<=item.limit()
                && (slot<HEAD || slot==CURSOR || item.armorSlot()==slot);
    }
    Stack take(UUID id,int slot){
        var bag=bags.get(id);
        if(!active(id)||!fits(slot,null))return null;
        var old=bag.slots[slot];
        if(old!=null){bag.slots[slot]=null;changed(bag);}
        return old;
    }
    void damage(UUID id,int slot,int limit){
        var stack=get(id,slot);
        if(stack==null||stack.count()!=1||limit<=0)return;
        var bag=bags.get(id);
        bag.slots[slot]=stack.wear()+1>=limit?null:new Stack(stack.key(),1,stack.wear()+1);
        changed(bag);
    }
    boolean exchange(UUID id,int slot,Stack before,Stack after,java.util.function.BooleanSupplier operation){
        if(!active(id)||before==null||before.count()!=1||!fits(slot,after)
                ||!before.equals(get(id,slot))||!operation.getAsBoolean())return false;
        var bag=bags.get(id);
        bag.slots[slot]=after;
        changed(bag);
        return true;
    }
    static boolean sameTool(Stack a,Stack b){
        return a==b||a!=null&&b!=null&&a.key().equals(b.key())&&a.wear()==b.wear();
    }
    void cancelLoot(UUID key){drops.remove(key);}
    Optional<UUID> loot(Stack stack,long tick){
        expire(tick);
        if(!fits(0,stack)||drops.size()>=64)return Optional.empty();
        var key=UUID.randomUUID();
        drops.put(key,new Drop(stack,tick+300));
        return Optional.of(key);
    }
    boolean spend(UUID id,int slot,Stack expected,java.util.function.BooleanSupplier operation){
        if(!active(id)||!fits(slot,null)||expected==null||!expected.equals(get(id,slot))||!operation.getAsBoolean())return false;
        var bag=bags.get(id);
        bag.slots[slot]=expected.count()==1?null:expected.withCount(expected.count()-1);
        changed(bag);
        return true;
    }
    boolean grant(UUID player, Stack stack) {
        Bag bag=bags.get(player);
        if (bag==null || bag.restoring || !bag.pending.isEmpty() || !insert(bag,stack)) return false;
        bag.revision=++sequence;
        return true;
    }
    long revision(UUID player) { return bags.get(player).revision; }
    private boolean current(UUID player,long expected) {
        Bag bag=bags.get(player);
        return bag!=null && !bag.restoring && bag.revision==expected;
    }
    // Client-facing requests must include the last acknowledged inventory revision.
    boolean distribute(UUID id,Set<Integer> targets,boolean single,long tick,long revision){
        var bag=bags.get(id);
        if(!current(id,revision)||targets.isEmpty()||targets.size()>36||!bag.accept(tick))return false;
        var hand=bag.slots[CURSOR];
        if(hand==null||hand.count()<targets.size())return false;
        int share=single?1:hand.count()/targets.size(),left=hand.count();
        var next=bag.slots.clone();
        for(int slot:targets){
            if(slot>=CURSOR||!fits(slot,hand))return false;
            var old=next[slot];
            if(old!=null&&(!old.key().equals(hand.key())||old.wear()!=hand.wear()))return false;
            int count=old==null?0:old.count();
            int add=Math.min(share,allowed.get(hand.key()).limit()-count);
            if(add==0)return false;
            next[slot]=hand.withCount(count+add);left-=add;
        }
        next[CURSOR]=left==0?null:hand.withCount(left);
        System.arraycopy(next,0,bag.slots,0,next.length);
        changed(bag);
        return true;
    }
    boolean quickMove(UUID player,int slot,long tick,long expected) {
        return current(player,expected) && quickMove(player,slot,tick);
    }
    boolean swap(UUID player,int a,int b,long tick,long expected) {
        return current(player,expected) && swap(player,a,b,tick);
    }
    Optional<UUID> drop(UUID player,int slot,long tick,long expected) {
        return current(player,expected) ? drop(player,slot,tick) : Optional.empty();
    }
    boolean pickup(UUID player,UUID id,long tick,long expected) {
        return current(player,expected) && pickup(player,id,tick);
    }
    long oldest(UUID player) {
        Reward first=bags.get(player).pending.peek();
        return first==null ? -1 : first.serial();
    }
    // The server issues monotonically increasing serials per player. No client supplies rewards.
    Result issue(UUID player,long serial,List<Stack> groups,long notifiedSerial) {
        Bag bag=bags.get(player);
        if (bag==null || bag.restoring || serial<=bag.lastSerial || groups==null
                || groups.isEmpty() || groups.size()>3) return Result.REJECTED;
        for (Stack group:groups) if (group==null || !fits(0,group)) return Result.REJECTED;
        Reward reward=new Reward(serial,List.copyOf(groups));
        if (bag.pending.size()==3) {
            if (notifiedSerial!=bag.pending.getFirst().serial()) return Result.NOTICE_REQUIRED;
            bag.pending.removeFirst();
        }
        bag.lastSerial=serial;
        bag.pending.addLast(reward);
        flush(bag);
        return bag.pending.isEmpty() ? Result.APPLIED : Result.QUEUED;
    }
    private void flush(Bag bag) {
        // An award must not invalidate an in-flight cursor placement.
        if(bag.slots[CURSOR]!=null)return;
        while (!bag.pending.isEmpty()) {
            Stack[] next=bag.slots.clone();
            for (Stack stack:bag.pending.getFirst().groups()) {
                if (!stage(next,stack,0,OFFHAND)) return;
            }
            System.arraycopy(next,0,bag.slots,0,OFFHAND);
            bag.pending.removeFirst();
            bag.revision=++sequence;
        }
    }
    private void changed(Bag bag) {
        bag.revision=++sequence;
        flush(bag);
    }
    boolean move(UUID player,int from,int to,int amount,long tick,long expected) {
        Bag bag=bags.get(player);
        if (bag==null || !bag.accept(tick) || expected!=bag.revision || from==to
                || !fits(from,null) || !fits(to,null)) return false;
        Stack a=bag.slots[from], b=bag.slots[to];
        if (a==null || amount<1 || amount>a.count() || !fits(to,a)) return false;
        if (b!=null && !a.key().equals(b.key())) {
            if (amount!=a.count() || !fits(from,b)) return false;
            bag.slots[from]=b;
            bag.slots[to]=a;
        } else {
            int total=amount+(b==null?0:b.count());
            if (total>allowed.get(a.key()).limit()) return false;
            bag.slots[from]=amount==a.count()?null:a.withCount(a.count()-amount);
            bag.slots[to]=a.withCount(total);
        }
        changed(bag);
        return true;
    }
    private boolean insert(Bag bag,Stack stack) {
        return insert(bag,stack,0,OFFHAND);
    }
    boolean quickMove(UUID player,int slot,long tick) {
        Bag bag=bags.get(player);
        if (bag==null || !bag.accept(tick) || slot<0 || slot>=CURSOR || slot==MENU) return false;
        var source=bag.slots[slot];
        if(source!=null&&slot<OFFHAND){
            int armor=allowed.get(source.key()).armorSlot();
            if(armor!=0&&bag.slots[armor]==null){
                bag.slots[armor]=source;bag.slots[slot]=null;changed(bag);return true;
            }
        }
        int start=slot<MENU?MENU+1:0;
        int end=slot<MENU?OFFHAND:MENU;
        if (!insert(bag,bag.slots[slot],start,end)) return false;
        bag.slots[slot]=null;
        changed(bag);
        return true;
    }
    private boolean insert(Bag bag,Stack stack,int start,int end) {
        Stack[] next=bag.slots.clone();
        if (!stage(next,stack,start,end)) return false;
        System.arraycopy(next,0,bag.slots,0,OFFHAND);
        return true;
    }
    private boolean stage(Stack[] next,Stack stack,int start,int end) {
        if (stack==null || !fits(0,stack)) return false;
        int left=stack.count();
        for (int pass=0; pass<2; pass++) for (int i=start; i<end; i++) {
            Stack old=next[i];
            if (i==MENU || (old==null)!=(pass==1) || old!=null && !old.key().equals(stack.key())) continue;
            int count=old==null?0:old.count();
            int add=Math.min(left,allowed.get(stack.key()).limit()-count);
            if(add==0)continue;
            next[i]=stack.withCount(count+add);
            left-=add;
            if (left==0) return true;
        }
        return false;
    }
    boolean swap(UUID player,int a,int b,long tick) {
        Bag bag=bags.get(player);
        if (bag==null || !bag.accept(tick) || a==b || !fits(a,null) || !fits(b,null)) return false;
        Stack from=bag.slots[a], to=bag.slots[b];
        if (!fits(a,to) || !fits(b,from)) return false;
        bag.slots[a]=to;
        bag.slots[b]=from;
        changed(bag);
        return true;
    }
    boolean onGround(UUID key){return drops.containsKey(key);}
    void expire(long tick) { drops.values().removeIf(d->d.expiry()<=tick); }
    Optional<UUID> drop(UUID player,int slot,long tick) {
        return drop(player,slot,tick,true);
    }
    Optional<UUID> drop(UUID player,int slot,long tick,boolean whole) {
        Bag bag=bags.get(player);
        if (bag==null || !bag.accept(tick) || !fits(slot,null) || bag.slots[slot]==null) return Optional.empty();
        expire(tick);
        if (drops.size()>=64) return Optional.empty();
        UUID id=UUID.randomUUID();
        var old=bag.slots[slot];
        int amount=whole?old.count():1;
        drops.put(id,new Drop(old.withCount(amount),Math.addExact(tick,300)));
        bag.slots[slot]=old.count()==amount?null:old.withCount(old.count()-amount);
        changed(bag);
        return Optional.of(id);
    }
    boolean pickup(UUID player,UUID id,long tick) {
        Bag bag=bags.get(player);
        Drop drop=drops.get(id);
        if (bag==null || !bag.accept(tick) || drop==null || tick>=drop.expiry()
                || tick<drop.expiry()-300 || !insert(bag,drop.stack())) return false;
        drops.remove(id);
        changed(bag);
        return true;
    }
}
