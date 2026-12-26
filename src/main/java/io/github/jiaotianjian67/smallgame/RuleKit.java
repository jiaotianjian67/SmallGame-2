package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import java.util.function.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Fixed-cost match-local rules. No scripts, commands, nested triggers or world access. */
final class RuleKit {
    private static final Set<String> ITEMS=Set.of("knockback_snowball","double_jump_feather");
    private static final int SCORE_LIMIT=1_000_000;
    private record Event(String on,String mode,String id,int first,int repeatFrom,int every,
                         int cooldown,int points,String grant){
        boolean applies(String selected){return mode.isEmpty()||mode.equals(selected);}
        boolean due(long tick,long previous,int round,int previousRound){
            return switch(on){
                case "start" -> previous<0;
                case "round" -> round>previousRound&&scheduled(round,first,repeatFrom,every);
                // A delayed tick can fire once, never replay a backlog of grants.
                case "survive","timer" -> tick>=first&&(previous<first||
                    every>0&&(tick-first)/every>(previous-first)/every);
                default -> false;
            };
        }
    }
    record Plan(List<Event> events,boolean scoreWin,Set<String> grants){
        Plan{events=List.copyOf(events);grants=Set.copyOf(grants);}
        boolean hasGrants(){return !grants.isEmpty();}
        boolean hasScores(){return events.stream().anyMatch(e->e.points!=0);}
        boolean hasRounds(){return events.stream().anyMatch(e->e.on.equals("round"));}
    }
    static boolean scheduled(int round,int from,int repeatFrom,int every){
        if(from<=0||round<from)return false;
        int base=repeatFrom==0?from:repeatFrom;
        return round==from||every>0&&round>=base&&(round-base)%every==0;
    }
    static boolean scoreWin(JsonObject rules){
        var kit=rules==null?null:rules.getAsJsonObject("kit");
        return kit!=null&&kit.has("scoreWin")&&kit.get("scoreWin").getAsBoolean();
    }
    static Plan read(JsonObject rules){
        if(!rules.has("kit"))return null;
        check(rules.get("kit").isJsonObject(),"rules.kit 须为对象");
        var kit=rules.getAsJsonObject("kit");
        keys(kit,"events scoreWin");
        check(!kit.has("scoreWin")||kit.get("scoreWin") instanceof JsonPrimitive b&&b.isBoolean(),"scoreWin 须为布尔");
        boolean scoreWin=kit.has("scoreWin")&&kit.get("scoreWin").getAsBoolean();
        check(kit.has("events")&&kit.get("events").isJsonArray(),"kit.events 须为数组");
        var rows=kit.getAsJsonArray("events");
        check(!rows.isEmpty()&&rows.size()<=16,"kit.events 需 1–16 条");
        var modes=new HashSet<String>();
        if(rules.has("modes")){
            check(rules.get("modes").isJsonArray(),"modes 须为数组");
            for(var raw:rules.getAsJsonArray("modes")){
                check(raw.isJsonObject()&&modes.add(str(raw.getAsJsonObject(),"id")),"模式无效或重复");
            }
        }
        var ids=new HashSet<String>();
        var grants=new HashSet<String>();
        var events=new ArrayList<Event>();
        for(var raw:rows){
            check(raw.isJsonObject(),"kit.events 每项须为对象");
            var o=raw.getAsJsonObject();
            String on=str(o,"on"),mode=o.has("mode")?str(o,"mode"):"";
            check(mode.isEmpty()||modes.contains(mode),"kit 未知模式 "+mode);
            String id="",grant=o.has("grant")?str(o,"grant"):"";
            if(!grant.isEmpty()){
                check(ITEMS.contains(grant),"kit 不支持的道具 "+grant);
                grants.add(grant);
            }
            int points=o.has("points")?exact(o,"points",-100,100):0;
            check(!o.has("points")||points!=0,"kit 积分不能为 0");
            check(points!=0||!grant.isEmpty(),"kit 需要积分或道具");
            int first=0,repeat=0,every=0,cooldown=0;
            String common="on mode points grant";
            switch(on){
                case "start" -> keys(o,common);
                case "eliminate" -> keys(o,"on mode points");
                case "timer" -> {
                    keys(o,common+" after every");
                    first=exact(o,"after",1,72000);
                    if(o.has("every"))every=exact(o,"every",20,72000);
                }
                case "survive" -> {
                    keys(o,common+" every");
                    first=every=exact(o,"every",20,72000);
                }
                case "round" -> {
                    keys(o,common+" from every repeatFrom");
                    first=exact(o,"from",1,1_000_000);
                    every=exact(o,"every",1,1_000_000);
                    if(o.has("repeatFrom"))repeat=exact(o,"repeatFrom",first+1,1_000_000);
                }
                case "skill" -> {
                    keys(o,common+" id cooldown");
                    id=str(o,"id");
                    check(id.matches("[a-z][a-z0-9_]{0,23}")&&ids.add(id)&&ids.size()<=8,"技能 ID 无效、重复或超过 8 项");
                    cooldown=exact(o,"cooldown",20,72000);
                }
                default -> throw new IllegalArgumentException("kit 不支持的事件 "+on);
            }
            events.add(new Event(on,mode,id,first,repeat,every,cooldown,points,grant));
        }
        if(scoreWin){
            if(modes.isEmpty())modes.add("");
            for(String mode:modes)check(events.stream().anyMatch(e->e.applies(mode)&&e.points!=0),
                "积分判胜需每种模式均有积分事件");
        }
        return new Plan(events,scoreWin,grants);
    }

    private static final class Seat {
        int points;
        boolean out;
        final long[] ready;
        Seat(int skills){ready=new long[skills];}
        void add(int value){points=Math.clamp(points+value,-SCORE_LIMIT,SCORE_LIMIT);}
    }
    private record Skill(int slot,Event event){}
    private final Map<UUID,Seat> seats=new LinkedHashMap<>();
    private final Map<String,Skill> skills=new LinkedHashMap<>();
    private final Event[] automatic;
    private final int elimination;
    private long previous=-1;
    private int previousRound;
    RuleKit(Plan plan,Collection<UUID> roster,String mode){
        check(!roster.isEmpty()&&roster.size()<=128,"kit 席位须为 1–128");
        var triggers=new ArrayList<Event>();
        int penalty=0;
        for(var e:plan.events)if(e.applies(mode)){
            switch(e.on){
                case "skill" -> skills.put(e.id,new Skill(skills.size(),e));
                case "eliminate" -> penalty+=e.points;
                default -> triggers.add(e);
            }
        }
        automatic=triggers.toArray(Event[]::new);
        elimination=penalty;
        for(var id:roster)check(id!=null&&seats.put(id,new Seat(skills.size()))==null,"kit 席位重复或无效");
    }
    Set<String> skills(){return Collections.unmodifiableSet(skills.keySet());}
    int points(UUID id){
        var seat=seats.get(id);
        return seat==null?0:seat.points;
    }
    void eliminate(UUID id){
        var seat=seats.get(id);
        if(seat==null||seat.out)return;
        seat.out=true;
        seat.add(elimination);
    }

    /** Elapsed match ticks, excluding preparation. One virtual slot: the last simultaneous grant wins. */
    boolean tick(long elapsed,int round,Predicate<UUID> eligible,BiConsumer<UUID,String> grant){
        if(elapsed<0||elapsed<previous||elapsed==previous&&round<=previousRound)return false;
        int points=0;
        String item="";
        for(var e:automatic)if(e.due(elapsed,previous,round,previousRound)){
            points+=e.points;
            if(!e.grant.isEmpty())item=e.grant;
        }
        previous=elapsed;
        previousRound=Math.max(round,previousRound);
        if(points==0&&item.isEmpty())return false;
        boolean issued=false;
        for(var entry:seats.entrySet()){
            var seat=entry.getValue();
            if(seat.out||!eligible.test(entry.getKey()))continue;
            seat.add(points);
            if(!item.isEmpty()){
                grant.accept(entry.getKey(),item);
                issued=true;
            }
        }
        return issued;
    }
    long remaining(UUID id,String skill,long elapsed){
        var seat=seats.get(id);
        var s=skills.get(skill);
        return seat==null||s==null||seat.out||elapsed<0?0:Math.max(0,seat.ready[s.slot]-elapsed);
    }
    boolean use(UUID id,String skill,long elapsed,BiConsumer<UUID,String> grant){
        var seat=seats.get(id);
        var s=skills.get(skill);
        if(seat==null||seat.out||s==null||elapsed<previous||elapsed<seat.ready[s.slot]
                ||elapsed>Long.MAX_VALUE-s.event.cooldown)return false;
        seat.ready[s.slot]=elapsed+s.event.cooldown;
        seat.add(s.event.points);
        if(!s.event.grant.isEmpty())grant.accept(id,s.event.grant);
        return true;
    }
    List<UUID> winners(Predicate<UUID> eligible){
        var winners=new ArrayList<UUID>();
        int best=Integer.MIN_VALUE;
        for(var entry:seats.entrySet())if(eligible.test(entry.getKey())){
            int score=entry.getValue().points;
            if(score>best){winners.clear();best=score;}
            if(score==best)winners.add(entry.getKey());
        }
        return List.copyOf(winners);
    }
}
