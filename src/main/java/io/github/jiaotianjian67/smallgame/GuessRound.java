package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** One server-thread instance per match. Bind inputs to that instance and its prompt token.
 * The host consumes the original chat event unconditionally and sends only returned deliveries. */
public final class GuessRound {
    public enum Phase { PICK, BUILD, LOCK, REVEAL, CLEAN, READY, DONE, CANCELLED }
    public enum Channel { PRIVATE, ROOM, SOLVED }
    public record Delivery(Channel channel,Set<UUID> recipients,String message){}
    public record Prompt(long token,List<String> titles,boolean reroll,String answer){}
    public record Board(Phase phase,int round,UUID builder,long remaining,boolean frozen,int hits,int eligible,
                        List<String> hints,String revealed,List<Result> scores){}
    public record Result(UUID id,int rank,int total,int first,int hits,long elapsed,int builds,int solvedBuilds,
                         int guessPoints,int buildPoints){}
    private static final class Stats {
        int first,hits,builds,solvedBuilds,guess,build;
        long elapsed;
        int total(){return guess+build;}
        int compare(Stats b){
            int v=Integer.compare(b.total(),total());
            if(v==0)v=Integer.compare(b.first,first);
            if(v==0)v=Integer.compare(b.hits,hits);
            return v==0?Long.compare(elapsed,b.elapsed):v;
        }
    }
    private final GuessPlan plan;
    private final GuessPlan.Mode mode;
    private final Random random;
    private final List<UUID> order;
    private final Map<UUID,Stats> stats=new LinkedHashMap<>();
    private final Set<UUID> online=new LinkedHashSet<>(),left=new HashSet<>(),eligible=new HashSet<>(),hits=new HashSet<>();
    private final Set<String> used=new HashSet<>();
    private final Map<UUID,Long> nextChat=new HashMap<>();
    private Phase phase;
    private int round,index,rank;
    private long token,now,end,started,lastHit=-1,frozen=-1;
    private final Map<UUID,Long> lost=new HashMap<>();
    private UUID builder;
    private GuessPlan.Card topic;
    private List<GuessPlan.Card> options=List.of();
    private boolean rerolled;
    /** lastBuild contains historical sequence numbers (older first). */
    public GuessRound(GuessPlan plan,int modeIndex,Collection<UUID> seats,Map<UUID,Long> lastBuild,UUID previousFirst,long seed,long tick){
        this.plan=plan;mode=plan.modes.get(modeIndex);random=new Random(seed);
        check(tick>=0&&seats.size()>=3&&seats.size()<=32,"参赛人数或时间无效");
        for(var id:seats){check(id!=null&&online.add(id),"重复席位");stats.put(id,new Stats());}
        order=new ArrayList<>(online);Collections.shuffle(order,random);
        order.sort(Comparator.comparingLong(id->lastBuild.getOrDefault(id,Long.MIN_VALUE)));
        if(order.getFirst().equals(previousFirst))Collections.swap(order,0,1);
        now=tick;next();
    }
    private void next(){
        while(index<order.size()&&!online.contains(order.get(index)))index++;
        if(index==order.size()||round>=8||online.size()<2){phase=Phase.DONE;builder=null;return;}
        builder=order.get(index++);round++;
        hits.clear();eligible.clear();nextChat.clear();lastHit=-1;
        phase=Phase.PICK;end=now+300;rerolled=false;draw();
    }
    private void draw(){
        var blocked=new HashSet<>(used);
        for(var c:options)blocked.add(c.group());
        var pool=new ArrayList<>(plan.pool(mode));Collections.shuffle(pool,random);
        options=pool.stream().filter(c->blocked.add(c.group())).limit(5).toList();
        check(options.size()==5,"题库余量不足");token++;
    }
    boolean isAnswerItem(UUID id,String item){
        return topic!=null&&phase==Phase.BUILD&&id.equals(builder)&&
            (item.equals(topic.key())||item.equals(topic.key()+"_spawn_egg")||item.endsWith("_"+topic.key()));
    }
    public Prompt prompt(UUID id){
        if(!online.contains(id)||!id.equals(builder)||frozen>=0)return null;
        if(phase==Phase.PICK)return new Prompt(token,options.stream().map(GuessPlan.Card::title).toList(),!rerolled,"");
        return phase==Phase.BUILD?new Prompt(token,List.of(),false,topic.title()):null;
    }
    public boolean pick(UUID id,long expected,int slot,long tick){
        advance(tick);
        if(phase!=Phase.PICK||prompt(id)==null||expected!=token||slot< -1||slot>=5)return false;
        if(slot==-1){if(rerolled)return false;rerolled=true;draw();return true;}
        begin(slot);return true;
    }
    private void begin(int slot){
        topic=options.get(slot);used.add(topic.group());options=List.of();token++;
        eligible.addAll(online);eligible.remove(builder);
        started=now;end=now+mode.seconds()*20L;phase=Phase.BUILD;
        if(eligible.isEmpty())reveal();
    }
    public boolean canBuild(UUID id){return phase==Phase.BUILD&&frozen<0&&online.contains(id)&&id.equals(builder);}
    public static int award(int h,int n){
        check(h>=0&&h<=n&&n<=31,"命中数无效");
        return h==0?0:h==n?12:h*4>=3*n?10:h*2>=n?8:h*4>=n?5:3;
    }
    private void reveal(){
        frozen=-1;options=List.of();token++;
        if(topic!=null){
            var s=stats.get(builder);s.builds++;
            if(!hits.isEmpty())s.solvedBuilds++;
            s.build+=award(hits.size(),eligible.size());
        }
        phase=Phase.REVEAL;end=now+120;
    }
    public void advance(long tick){
        check(tick>=now,"时钟倒退");now=tick;
        lost.entrySet().removeIf(e->{
            if(now-e.getValue()<300)return false;
            left.add(e.getKey());return true;
        });
        if(frozen>=0){
            if(now-frozen>=300){left.add(builder);reveal();}
            return;
        }
        if(now<end)return;
        switch(phase){
            case PICK -> begin(random.nextInt(5));
            case BUILD,LOCK -> reveal();
            case REVEAL -> {phase=Phase.CLEAN;topic=null;builder=null;token++;}
            case READY -> next();
            default -> {}
        }
    }
    public boolean cleaned(int expectedRound,long tick){
        advance(tick);
        if(phase!=Phase.CLEAN||expectedRound!=round)return false;
        phase=Phase.READY;end=now+100;return true;
    }
    public void disconnect(UUID id,boolean quit,long tick){
        advance(tick);
        if(!stats.containsKey(id))return;
        online.remove(id);
        if(quit){left.add(id);lost.remove(id);}else lost.putIfAbsent(id,now);
        if(online.isEmpty()&&left.size()==stats.size()){cancel();return;}
        if(Objects.equals(id,builder)&&(phase==Phase.PICK||phase==Phase.BUILD)){
            if(quit)reveal();else if(frozen<0)frozen=now;
        }
    }
    public boolean resume(UUID id,long tick){
        advance(tick);
        if(phase==Phase.DONE||phase==Phase.CANCELLED||left.contains(id)||!stats.containsKey(id)||!online.add(id))return false;
        lost.remove(id);
        if(frozen>=0&&id.equals(builder)){
            long delta=now-frozen;end+=delta;started+=delta;frozen=-1;
        }
        return true;
    }
    public void cancel(){
        phase=Phase.CANCELLED;topic=null;options=List.of();builder=null;frozen=-1;token++;online.clear();
    }
    private static Delivery personal(UUID id,String message){return new Delivery(Channel.PRIVATE,Set.of(id),message);}
    public List<Delivery> chat(UUID id,int expectedRound,String raw,long tick){
        advance(tick);
        if(phase!=Phase.BUILD||frozen>=0||expectedRound!=round||!online.contains(id)
                ||now<nextChat.getOrDefault(id,0L))return List.of();
        nextChat.put(id,now+15);
        var outcome=plan.classify(topic.key(),raw);
        if(outcome==GuessPlan.Verdict.PRIVATE)return List.of(personal(id,"消息已隐藏"));
        if(id.equals(builder)||hits.contains(id)){
            if(outcome!=GuessPlan.Verdict.WRONG)return List.of(personal(id,"消息已隐藏"));
            var group=new HashSet<>(hits);group.add(builder);group.retainAll(online);
            return List.of(new Delivery(Channel.SOLVED,Set.copyOf(group),raw));
        }
        if(!eligible.contains(id))return List.of();
        if(outcome==GuessPlan.Verdict.NEAR)return List.of(personal(id,"很接近"));
        if(outcome==GuessPlan.Verdict.WRONG)return List.of(new Delivery(Channel.ROOM,Set.copyOf(online),raw));
        if(now!=lastHit){rank=hits.size()+1;lastHit=now;}
        hits.add(id);int score=rank==1?10:rank==2?8:rank==3?6:4;
        var s=stats.get(id);s.hits++;s.guess+=score;s.elapsed+=now-started;
        if(rank==1)s.first++;
        if(hits.size()==eligible.size()){phase=Phase.LOCK;end=now+60;}
        return List.of(personal(id,"猜对了"),new Delivery(Channel.ROOM,Set.copyOf(online),"第 "+rank+" 名猜中，+"+score+" 分"));
    }
    public List<Result> results(){
        var ids=new ArrayList<>(stats.keySet());ids.sort((a,b)->stats.get(a).compare(stats.get(b)));
        var result=new ArrayList<Result>();int place=0;Stats prev=null;
        for(var id:ids){
            var s=stats.get(id);if(prev==null||prev.compare(s)!=0)place=result.size()+1;
            result.add(new Result(id,place,s.total(),s.first,s.hits,s.elapsed,s.builds,s.solvedBuilds,s.guess,s.build));
            prev=s;
        }
        return List.copyOf(result);
    }
    void waitForPlot(){if(phase==Phase.PICK)end++;}
    public Board board(){
        long remaining=Math.max(0,end-(frozen>=0?frozen:now));
        var hints=new ArrayList<String>();
        if(phase==Phase.BUILD){
            var thresholds=mode.remaining();int n=topic.title().codePointCount(0,topic.title().length());
            if(remaining<=20L*thresholds.get(0))hints.add(n+" 字");
            if(remaining<=20L*thresholds.get(1))hints.add(topic.category());
            if(remaining<=20L*thresholds.get(2)&&n>1){
                int mid=Math.floorMod(topic.key().hashCode()+round,n);
                hints.add("□".repeat(mid)+Character.toString(topic.title().codePointAt(topic.title().offsetByCodePoints(0,mid)))+"□".repeat(n-mid-1));
            }
            if(remaining<=20L*thresholds.get(3))hints.add(topic.direction());
            if(remaining<=20L*thresholds.get(4))hints.add(topic.clue());
        }
        return new Board(phase,round,builder,remaining,frozen>=0,hits.size(),eligible.size(),List.copyOf(hints),
            phase==Phase.REVEAL&&topic!=null?topic.title():"",results());
    }
}
