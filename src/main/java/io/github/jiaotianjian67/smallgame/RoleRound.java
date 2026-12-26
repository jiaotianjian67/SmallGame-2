package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.random.RandomGenerator;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** One immutable roster. Resolve all hits before choosing a winning faction. */
final class RoleRound {
    SpecialEvents randomEvents;
    enum Role { ATTACKER, INVESTIGATOR, CIVILIAN }
    enum Outcome { OPEN, ATTACKERS, DEFENDERS, DRAW }
    record Weight(int attack,int investigate){
        Weight{check(attack>=1&&attack<=10&&investigate>=1&&investigate<=10,"身份权重越界");}
        Weight next(Role role){return new Weight(role==Role.ATTACKER?1:Math.min(10,attack+1),
            role==Role.INVESTIGATOR?1:Math.min(10,investigate+1));}
    }
    static final Weight DEFAULT=new Weight(1,1);
    // The actual match item moves between the inventory and the floor. Only its owner changes.
    private static final class Bow {
        final boolean detective;
        int arrows=1;
        long refillAt,refilledAt=-1;
        Bow(boolean detective){this.detective=detective;}
        void supply(){arrows++;refillAt=0;}
        void shoot(long now){if(--arrows==0&&detective)refillAt=now+100;}
        void update(long now){
            if(refillAt>0&&now>=refillAt){
                supply();refilledAt=now;
            }
        }
    }
    private static final class Seat {
        Role role;
        boolean inherited,bladeUnlocked;
        int gold,collected,hitsLanded;
        Bow bow;
        boolean dead,left;
        long melee,throwAt,charge=-1;
        Seat(Role role){this.role=role;if(role==Role.INVESTIGATOR)bow=new Bow(true);}
    }
    private final Map<UUID,Seat> roster=new LinkedHashMap<>();
    private final Set<UUID> hits=new LinkedHashSet<>();
    private final Map<UUID,Bow> dropped=new HashMap<>();
    private final Set<UUID> flying=new HashSet<>();
    private final Set<UUID> projectiles=new HashSet<>();
    final RolePlan.Clock clock;
    private final RolePlan.Pursuit pursuit;
    final RolePlan.Counts counts;
    final RoleShop shop;
    private final Map<UUID,List<RoleShop.Good>> bags=new HashMap<>();
    List<RoleShop.Good> bag(UUID id){return bags.getOrDefault(id,List.of());}
    boolean buy(UUID id,RoleShop.Good good){
        if(shop==null||!shop.prices().containsKey(good)||!active()||hits.contains(id)||bag(id).size()>=3)return false;
        return spend(id,shop.prices().get(good),()->{
            var items=new ArrayList<>(bag(id));
            items.add(good);bags.put(id,List.copyOf(items));return true;
        });
    }
    boolean consume(UUID id,int index,java.util.function.Predicate<RoleShop.Good> action){
        if(!active()||!alive(id)||hits.contains(id)||index<0||index>=bag(id).size())return false;
        var items=new ArrayList<>(bag(id));
        var good=items.remove(index);
        if(good==RoleShop.Good.BOX)items.add(index,shop.draw(java.util.concurrent.ThreadLocalRandom.current()));
        else if(good==RoleShop.Good.CHARM||!action.test(good))return false;
        bags.put(id,List.copyOf(items));return true;
    }
    int collected(UUID id){return roster.get(id).collected;}
    int landed(UUID id){return roster.get(id).hitsLanded;}
    private void strike(UUID from,UUID id){
        var items=bag(id);
        if(!hits.contains(id)&&items.contains(RoleShop.Good.CHARM)){
            var rest=new ArrayList<>(items);rest.remove(RoleShop.Good.CHARM);
            bags.put(id,List.copyOf(rest));return;
        }
        if(hits.add(id))roster.get(from).hitsLanded++;
    }
    Outcome outcome=Outcome.OPEN;
    long tick;
    RoleRound(RolePlan plan,String mode,List<UUID> ids,RandomGenerator random,Map<UUID,Weight> history){
        clock=plan.clock();pursuit=plan.pursuit();
        counts=plan.counts(mode,ids.size());
        shop=plan.shops().get(mode);
        check(counts!=null&&ids.size()>=counts.minimum()&&ids.size()<=32&&Set.copyOf(ids).size()==ids.size(),"身份席位不符");
        var pool=new ArrayList<>(ids);
        for(var role:List.of(Role.ATTACKER,Role.INVESTIGATOR)){
            int count=role==Role.ATTACKER?counts.attackers():counts.investigators();
            for(int n=0;n<count;n++){
                int total=0;
                for(var id:pool)total+=weight(history,id,role);
                int roll=random.nextInt(total);
                for(var it=pool.iterator();it.hasNext();){
                    UUID id=it.next();
                    roll-=weight(history,id,role);
                    if(roll<0){roster.put(id,new Seat(role));it.remove();break;}
                }
            }
        }
        for(var id:pool)roster.put(id,new Seat(Role.CIVILIAN));
    }
    private static int weight(Map<UUID,Weight> history,UUID id,Role role){
        var w=history.getOrDefault(id,DEFAULT);
        return role==Role.ATTACKER?w.attack:w.investigate;
    }
    Role role(UUID id){return roster.get(id).role;}
    boolean alive(UUID id){return roster.containsKey(id)&&!roster.get(id).dead&&!roster.get(id).left;}
    boolean visible(UUID viewer,UUID subject){
        return roster.containsKey(viewer)&&roster.containsKey(subject)&&(outcome!=Outcome.OPEN||viewer.equals(subject)
            ||role(viewer)==Role.ATTACKER&&role(subject)==Role.ATTACKER);
    }
    long combatStart(){return clock.reveal()+clock.protect();}
    long end(){return combatStart()+clock.play();}
    void bonusArrow(UUID id){if(detectiveBow(id))roster.get(id).bow.supply();}
    private boolean locked(){return randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.LOCK);}
    boolean active(){return outcome==Outcome.OPEN&&tick>=combatStart()&&tick<=end();}
    boolean sword(UUID id){
        return outcome==Outcome.OPEN&&alive(id)&&role(id)==Role.ATTACKER&&tick>=pursuit.swordDelay();
    }
    boolean tracking(UUID id){
        // 身份揭晓为第 0 刻；追踪窗口不授予使用武器的权限。
        return outcome==Outcome.OPEN&&alive(id)&&role(id)==Role.ATTACKER
            &&tick>=0&&tick<end()&&end()-tick<=pursuit.compassTicks();
    }
    UUID nearest(UUID id,java.util.function.ToDoubleFunction<UUID> distanceSquared){
        if(!tracking(id))return null;
        UUID best=null;
        double min=Double.POSITIVE_INFINITY;
        for(var other:roster.keySet()){
            if(!alive(other)||role(other)==Role.ATTACKER)continue;
            double d=distanceSquared.applyAsDouble(other);
            if(d<min){min=d;best=other;}
        }
        return best;
    }
    boolean guide(){return active()&&end()-tick<=600&&tick<end()&&(end()-tick)%100==0;}
    int gold(UUID id){return roster.get(id).gold;}
    boolean bow(UUID id){return alive(id)&&roster.get(id).bow!=null;}
    boolean detectiveBow(UUID id){return bow(id)&&roster.get(id).bow.detective;}
    int arrows(UUID id){var item=roster.get(id).bow;return item==null?0:item.arrows;}
    static final String ARROW_HELP="侦探弓射空后 5 秒补 1 支箭，普通弓不自动补箭";
    boolean refilled(UUID id){return bow(id)&&roster.get(id).bow.refilledAt==tick;}
    String arrowStatus(UUID id){
        if(!bow(id)||outcome!=Outcome.OPEN)return ARROW_HELP;
        var item=roster.get(id).bow;
        if(!item.detective)return "普通弓 · 箭矢 "+item.arrows+" 支 · 十金补箭，无自动补箭";
        return "侦探弓 · 箭矢 "+item.arrows+" 支 · "+(item.refillAt>tick?((item.refillAt-tick+19)/20)+" 秒后补 1 支":"射空后 5 秒补 1 支");
    }
    private void exchange(Seat s){
        if(s.role!=Role.ATTACKER&&s.gold>=10){
            s.gold-=10;
            if(s.bow==null)s.bow=new Bow(false);
            else s.bow.supply();
        }
    }
    String pickupNotice(UUID id,boolean inherited,boolean hadBow){
        String message=inherited?"已继承侦探弓 · 射空后 5 秒补箭 · /sg arrows":"金锭 +1";
        if(!inherited&&bow(id)&&gold(id)==0)message+=hadBow?" · 已用 10 金补箭 +1":" · 已用 10 金兑换弓箭";
        if(bow(id))message+=" · 箭矢 "+arrows(id);
        return message+" · 余额 "+gold(id);
    }
    boolean canCollect(UUID id){
        if(!alive(id)||outcome!=Outcome.OPEN||tick<clock.reveal())return false;
        var s=roster.get(id);
        return s.gold<999;
    }
    boolean collect(UUID id){
        if(!canCollect(id))return false;
        var s=roster.get(id);
        s.collected++;s.gold++;exchange(s);
        if(pursuit.bladeUnlock()&&s.role==Role.ATTACKER&&!s.bladeUnlocked&&s.gold>=pursuit.bladeCost()){
            s.gold-=pursuit.bladeCost();s.bladeUnlocked=true;
        }
        return true;
    }
    boolean spend(UUID id,int cost,java.util.function.BooleanSupplier activate){
        if(!alive(id)||outcome!=Outcome.OPEN||tick<clock.reveal()||cost<0||cost>99||gold(id)<cost)return false;
        if(!activate.getAsBoolean())return false;
        roster.get(id).gold-=cost;return true;
    }
    boolean droppedBow(UUID id){return dropped.containsKey(id);}
    boolean inherit(UUID id,UUID token){
        if(outcome!=Outcome.OPEN||!alive(id)||hits.contains(id)||role(id)==Role.ATTACKER)return false;
        var item=dropped.remove(token);
        if(item==null)return false;
        Seat s=roster.get(id);
        item.update(tick);
        item.arrows+=arrows(id);
        s.bow=item;
        s.role=Role.INVESTIGATOR;s.inherited=true;return true;
    }
    String reveal(Map<UUID,String> names){
        if(outcome==Outcome.OPEN)return "";
        var groups=new StringJoiner(" · ");
        for(String label:List.of("杀手","侦探","继承者")){
            var list=new StringJoiner("、");
            roster.forEach((id,s)->{
                String kind=s.inherited?"继承者":s.role==Role.ATTACKER?"杀手":s.role==Role.INVESTIGATOR?"侦探":"";
                if(kind.equals(label))list.add(names.getOrDefault(id,"已离场"));
            });
            groups.add(label+" "+(list.length()==0?"无":list));
        }
        return groups.toString();
    }
    boolean melee(UUID from,UUID to,double distance){return melee(from,to,distance,20);}
    boolean melee(UUID from,UUID to,double distance,int delay){
        if(locked()||delay<1||delay>200)return false;
        if(!active()||!alive(from)||!alive(to)||role(from)!=Role.ATTACKER||role(to)==Role.ATTACKER
            ||!pursuit.bladeUnlock()&&flying.contains(from)||!(distance>=0&&distance<=3))return false;
        var s=roster.get(from);
        if(s.melee>tick)return false;
        s.melee=tick+delay;s.charge=-1;strike(from,to);return true;
    }
    boolean unlockMode(){return pursuit.bladeUnlock();}
    boolean unlocked(UUID id){return roster.containsKey(id)&&roster.get(id).bladeUnlocked;}
    long bladeRemaining(UUID id){return Math.max(0,roster.get(id).throwAt-tick);}
    private boolean canPay(Seat s){return unlockMode()?s.bladeUnlocked:s.gold>=pursuit.bladeCost();}
    boolean charge(UUID id){
        if(locked()||!active()||!alive(id)||role(id)!=Role.ATTACKER||flying.contains(id))return false;
        var s=roster.get(id);
        if(!sword(id)||tick<s.throwAt||s.charge>=0||!canPay(s))return false;
        s.charge=tick;return true;
    }
    boolean launch(UUID id){
        if(locked()||!active()||!alive(id)||projectiles.contains(id))return false;
        var s=roster.get(id);
        if(s.role==Role.ATTACKER){
            if(s.charge<0||tick-s.charge<20||!canPay(s)||!flying.add(id))return false;
            if(!unlockMode())s.gold-=pursuit.bladeCost();
            s.charge=-1;s.throwAt=tick+(unlockMode()?300:160);projectiles.add(id);return true;
        }
        if(s.bow==null||s.bow.arrows<=0)return false;
        s.bow.shoot(tick);
        projectiles.add(id);return true;
    }
    void failedArrow(UUID id){
        if(role(id)!=Role.ATTACKER&&projectiles.remove(id)){
            var item=roster.get(id).bow;
            if(item!=null)item.supply();
        }
    }
    void impact(UUID from,UUID to){
        if(!projectiles.remove(from))return;
        flying.remove(from);
        if(!active()||!alive(from)||!alive(to)||from.equals(to))return;
        boolean attacker=role(from)==Role.ATTACKER;
        if(attacker&&role(to)==Role.ATTACKER)return;
        if(!attacker&&role(to)!=Role.ATTACKER){hits.add(to);hits.add(from);}
        else strike(from,to);
    }
    void cancelCharge(UUID id){if(roster.containsKey(id))roster.get(id).charge=-1;}
    boolean drown(UUID id){
        return outcome==Outcome.OPEN&&alive(id)&&hits.add(id);
    }
    void hazard(UUID id){if(active()&&alive(id))hits.add(id);}
    void leave(UUID id){
        var s=roster.get(id);
        if(s==null||outcome!=Outcome.OPEN)return;
        if(alive(id))hits.add(id);
        s.left=true;
        clearBlade(s);
    }
    private void clearBlade(Seat seat){
        seat.bladeUnlocked=false;seat.charge=-1;seat.throwAt=0;
    }
    void begin(long elapsed){
        check(elapsed>=tick&&outcome==Outcome.OPEN,"时钟倒退或已结算");
        tick=Math.min(elapsed,end());
    }
    List<UUID> settle(){
        var down=new ArrayList<UUID>();
        for(var id:hits){
            var s=roster.get(id);
            if(s.dead)continue;
            s.dead=true;clearBlade(s);bags.remove(id);down.add(id);
            if(s.bow!=null&&s.bow.detective&&!s.left)dropped.put(id,s.bow);
            s.bow=null;
        }
        hits.clear();
        int attackers=0,defenders=0;
        for(var id:roster.keySet())if(alive(id)){
            if(role(id)==Role.ATTACKER)attackers++;else defenders++;
        }
        if(defenders==0)outcome=attackers==0?Outcome.DRAW:Outcome.ATTACKERS;
        else if(attackers==0||tick>=end())outcome=Outcome.DEFENDERS;
        // Resolve deaths and gold exchanges before awarding a free arrow.
        else for(var s:roster.values())if(s.bow!=null&&!s.left)s.bow.update(tick);
        return down;
    }
    boolean won(UUID id){
        return roster.containsKey(id)&&!roster.get(id).left&&outcome!=Outcome.OPEN&&outcome!=Outcome.DRAW
            &&(role(id)==Role.ATTACKER)==(outcome==Outcome.ATTACKERS);
    }
}
