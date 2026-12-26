package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;

/** Per-match timed ownership. All inputs and deadlines use the server tick. */
final class Ownership {
    SpecialEvents randomEvents;
    private final int initial,decrease,minimum,randomMin,range,cooldown,immunity,duelImmunity,speed;
    record Assist(double horizontal,double vertical,int rewind,int angle,boolean overlapLock,int feedbackTicks){
        Assist(JsonObject a){
            this(a.get("horizontal").getAsInt()/100d,a.get("vertical").getAsInt()/100d,
                a.get("rewind").getAsInt(),a.get("angle").getAsInt(),a.get("overlapLock").getAsBoolean(),
                a.get("feedbackTicks").getAsInt());
        }
    }
    final Assist assist;
    private final String item;
    private final boolean hidden;
    private final int[] warnings,counts;
    private final Random random;
    private final Set<UUID> active,expired=new HashSet<>();
    // Each token carries its own earliest next handoff, even after reassignment.
    private final Map<UUID,Long> tokens=new LinkedHashMap<>();
    private final Map<UUID,Long> protectedUntil=new HashMap<>();
    private long deadline,roundStart;
    private int round;

    Ownership(JsonObject config,List<UUID> players,long start,long seed){
        assist=config.has("assist")?new Assist(config.getAsJsonObject("assist")):null;
        initial=config.get("startTicks").getAsInt();
        minimum=config.get("minTicks").getAsInt();
        decrease=config.get("decreaseTicks").getAsInt();
        randomMin=config.get("randomMinPercent").getAsInt();
        range=config.get("rangeTenths").getAsInt();
        cooldown=config.get("cooldownTicks").getAsInt();
        immunity=config.get("immunityTicks").getAsInt();
        duelImmunity=config.get("duelImmunityTicks").getAsInt();
        speed=config.has("speedPercent")?config.get("speedPercent").getAsInt():0;
        hidden=config.get("hidden").getAsBoolean();
        item=config.get("item").getAsString();
        warnings=config.getAsJsonArray("warningTicks").asList().stream().mapToInt(v->v.getAsInt()).toArray();
        counts=new int[players.size()+1];
        for(var entry:config.getAsJsonArray("counts")){
            var step=entry.getAsJsonObject();
            int from=step.get("from").getAsInt();
            if(from<counts.length)Arrays.fill(counts,from,counts.length,step.get("count").getAsInt());
        }
        random=new Random(new SplittableRandom(seed).nextLong());
        active=new LinkedHashSet<>(players);
        begin(start);
    }

    Set<UUID> holders(){return Collections.unmodifiableSet(new LinkedHashSet<>(tokens.keySet()));}
    boolean holds(UUID id){return tokens.containsKey(id);}
    boolean expired(UUID id){return expired.contains(id);}
    int round(){return round;}
    int rangeTenths(){return randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.LONG)?Math.min(60,range+10):range;}
    int speedPercent(){return speed;}
    String item(){return item;}
    boolean hidden(){return hidden||randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.HIDE);}
    long visibleDeadline(){return hidden()?0:deadline;}
    int danger(long now){
        if(tokens.isEmpty())return 0;
        int level=0;
        for(int threshold:warnings)if(deadline-now<=threshold)level++;
        return level;
    }

    // Anchor the beat to the current warning band, never to a change of ownership.
    boolean warningBeat(long now){
        int level=danger(now);
        if(level==0||now<roundStart||now>=deadline)return false;
        long since=now-Math.max(roundStart,deadline-warnings[level-1]);
        return since%(level==1?10:5)==0;
    }

    void rebase(long delay){
        roundStart=Math.addExact(roundStart,delay);
        deadline=Math.addExact(deadline,delay);
        tokens.replaceAll((id,next)->Math.addExact(next,delay));
    }

    private void begin(long tick){
        if(active.size()<2){
            deadline=0;
            return;
        }
        int high=Math.max(minimum,initial-round*decrease);
        int low=Math.max(minimum,(high*randomMin+99)/100);
        int duration=high==low?high:low+random.nextInt(high-low+1);
        deadline=Math.addExact(tick,duration);
        roundStart=tick;
        round++;
        var candidates=new ArrayList<>(active);
        Collections.shuffle(candidates,random);
        int count=Math.min(active.size()-1,counts[active.size()]);
        for(int i=0;i<count;i++)tokens.put(candidates.get(i),tick);
    }

    String refusal(UUID from,UUID to,long tick){
        if(!holds(from))return "未持有标记";
        if(tick<roundStart||tick>=deadline)return "本轮不可传递";
        if(tick<tokens.get(from))return "冷却剩余 "+(tokens.get(from)-tick)+" 刻";
        if(to==null)return "";
        if(!active.contains(to)||holds(to))return "目标不可接收";
        long until=protectedUntil.getOrDefault(to,Long.MIN_VALUE);
        return tick<until?"保护剩余 "+(until-tick)+" 刻":"";
    }
    boolean transferable(UUID from,long tick){return refusal(from,null,tick).isEmpty();}
    final Map<UUID,Integer> passes=new HashMap<>(),clutch=new HashMap<>();
    boolean transfer(UUID from,UUID to,long tick){
        if(to==null||!refusal(from,to,tick).isEmpty())return false;
        tokens.remove(from);
        tokens.put(to,tick+Math.max(1,randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.PASS)?cooldown/2:cooldown));
        passes.merge(from,1,Integer::sum);
        if(deadline-tick<=20)clutch.merge(from,1,Integer::sum);
        protectedUntil.put(from,tick+(active.size()==2?duelImmunity:immunity));
        return true;
    }

    void leave(UUID id,long tick){
        if(!active.remove(id))return;
        Long next=tokens.remove(id);
        protectedUntil.remove(id);
        if(tick>=deadline){
            if(next!=null)expired.add(id);
            return; // Never replace an already expired token.
        }
        if(tokens.size()>=active.size()&&!tokens.isEmpty()){
            // A non-owner left. Keep one recipient free.
            var owners=new ArrayList<>(tokens.keySet());
            tokens.remove(owners.get(random.nextInt(owners.size())));
        }
        if(next!=null && tokens.size()<active.size()-1){
            var candidates=new ArrayList<>(active);
            candidates.removeAll(tokens.keySet());
            tokens.put(candidates.get(random.nextInt(candidates.size())),next);
        }
    }

    List<UUID> advance(long tick){
        if(deadline==0||tick<deadline)return List.of();
        var victims=List.copyOf(tokens.keySet());
        expired.addAll(victims);
        active.removeAll(victims);
        tokens.clear();
        begin(tick);
        return victims;
    }

    void finish(){
        deadline=0;
        tokens.clear();
        protectedUntil.clear();
        active.clear();
    }
}
