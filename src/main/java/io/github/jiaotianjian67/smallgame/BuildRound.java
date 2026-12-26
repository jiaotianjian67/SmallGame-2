package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** 由服务器线程逐刻驱动。仅 Screen 可直接发给该观察者。 */
public final class BuildRound {
    public enum Phase { VOTE, PREPARE, BUILD, TRANSFER, OBSERVE, REVIEW, STATS, REVEAL, END, CANCELLED }
    public record Result(UUID owner,int number,List<Integer> counts,int defaults,int raw,boolean penalty,int score,int rank,int points){}
    public record Screen(Phase phase,int remaining,String theme,int number,int total,boolean canRate,
                         List<String> options,List<Integer> votes,UUID revealed,int rank){}
    public interface Host extends PlotField.Host {
        boolean reviewReady(PlotField.Plot target);
        void alert(int seconds,boolean title);
        // 按 match + owner 幂等持久化；异常可重试
        void award(UUID match,String topic,int players,Result result);
    }
    private static final int[] GRADES={1,4,8,16,18};
    private final UUID match;
    private final Host host;
    private final BuildPlan plan;
    private final List<UUID> seats;
    private final Random rng;
    public final PlotField field;
    public final List<ThemeBank.Topic> options;
    private final Map<UUID,Integer> votes=new HashMap<>(),offline=new HashMap<>();
    private final Set<UUID> left=new HashSet<>(),jury=new HashSet<>(),paid=new HashSet<>();
    private final List<UUID> works=new ArrayList<>();
    private final List<Map<UUID,Integer>> ballots=new ArrayList<>();
    private ThemeBank.Topic topic;
    private Phase phase=Phase.VOTE;
    private List<String> lastLines=List.of();
    private int ticks,lastUpdate=-5;
    /** 每房每刻调用一次。返回空表示沿用上一帧。 */
    public Optional<List<String>> pollDisplay(){
        if(ticks-lastUpdate<5)return Optional.empty();
        var lines=new ArrayList<String>();
        lines.add(switch(phase){
            case VOTE->"投票选择主题";case PREPARE->"等待地皮就绪";case BUILD->"自由建造";
            case TRANSFER->"前往下一件作品";case OBSERVE->"观察作品 "+(index+1)+" / "+works.size();case REVIEW->"匿名评审 "+(index+1)+" / "+works.size();
            case STATS->"统计中";case REVEAL->"第 "+podium+" 名 · 作品 "+results.get(podium-1).number();
            case END->"比赛结束";case CANCELLED->"已取消";
        });
        if(phase==Phase.VOTE){
            var totals=counts();
            for(int i=0;i<5;i++)lines.add(options.get(i).title()+" · "+totals.get(i)+" 票");
        }else if(topic!=null)lines.add(theme());
        if(remaining>0)lines.add("剩余 "+((remaining+19)/20)+" 秒");
        if(lines.equals(lastLines))return Optional.empty();
        lastUpdate=ticks;lastLines=List.copyOf(lines);
        return Optional.of(lastLines);
    }
    public boolean restore(){
        check(phase==Phase.END||phase==Phase.CANCELLED,"比赛尚未结束");
        return field.restore();
    }
    SpecialEvents.Kind challenge;
    private int remaining,index,podium;
    private List<Result> results=List.of();

    public BuildRound(UUID match,BuildPlan plan,List<UUID> seats,Random rng,Host host,Set<String> recent,List<String> winners){
        check(seats.size()>=plan.min()&&seats.size()<=plan.max()&&new HashSet<>(seats).size()==seats.size(),"参赛席位错误");
        this.match=Objects.requireNonNull(match);this.plan=plan;this.seats=List.copyOf(seats);this.rng=rng;this.host=host;
        options=plan.topics().draw(rng,recent,winners);
        field=new PlotField(plan,this.seats,host);remaining=plan.voteTicks();
    }
    public Phase phase(){return phase;}
    public UUID match(){return match;}
    public String theme(){return topic==null?"":topic.title();}
    public int days(){return plan.archiveDays();}
    private boolean active(UUID p){return seats.contains(p)&&!left.contains(p)&&!offline.containsKey(p);}
    public void disconnect(UUID p,boolean voluntary){
        if(!seats.contains(p)||phase==Phase.END||phase==Phase.CANCELLED)return;
        field.revoke(p);
        offline.putIfAbsent(p,0);
        if(voluntary||plan.grace()==0)left.add(p);
    }
    public boolean reconnect(UUID p){
        if(left.contains(p)||phase==Phase.END||phase==Phase.CANCELLED||offline.remove(p)==null)return false;
        if(phase==Phase.BUILD)field.grant(p);
        return true;
    }
    public boolean vote(UUID p,int slot){
        if(phase!=Phase.VOTE||!active(p)||slot<0||slot>=5)return false;
        votes.put(p,slot);return true;
    }
    private List<Integer> counts(){
        int[] n=new int[5];for(int i:votes.values())n[i]++;
        return Arrays.stream(n).boxed().toList();
    }
    private boolean eligible(UUID p){
        return phase==Phase.REVIEW&&active(p)&&jury.contains(p)&&!works.get(index).equals(p);
    }
    public boolean rate(UUID p,int number,int grade){
        if(!eligible(p)||number!=index+1||grade<0||grade>=5)return false;
        ballots.get(index).put(p,grade);return true;
    }
    public Screen screen(UUID viewer){
        boolean voting=phase==Phase.VOTE;
        Result shown=phase==Phase.REVEAL?results.get(podium-1):null;
        return new Screen(phase,remaining,theme(),shown!=null?shown.number():phase==Phase.REVIEW||phase==Phase.OBSERVE?index+1:0,
            works.size(),eligible(viewer),voting?options.stream().map(ThemeBank.Topic::title).toList():List.of(),
            voting?counts():List.of(),shown==null?null:shown.owner(),shown==null?0:shown.rank());
    }
    public void cancel(){
        if(phase==Phase.END)return;
        phase=Phase.CANCELLED;remaining=0;field.freeze();
    }
    private void start(Phase next,int ticks){phase=next;remaining=ticks;}
    public void tick(){
        if(phase==Phase.END||phase==Phase.CANCELLED)return;
        ticks++;
        try{advance();}catch(RuntimeException ex){
            try{cancel();}catch(RuntimeException cleanup){ex.addSuppressed(cleanup);}
            throw ex;
        }
    }
    private void advance(){
        offline.replaceAll((p,t)->Math.min(plan.grace(),t+1));
        offline.forEach((p,t)->{if(t>=plan.grace())left.add(p);});
        if(left.size()==seats.size()&&phase.ordinal()<=Phase.BUILD.ordinal()){cancel();return;}
        switch(phase){
            case VOTE->{
                if(--remaining>0)return;
                var counts=counts();int best=Collections.max(counts);
                var ties=new ArrayList<ThemeBank.Topic>();
                for(int i=0;i<5;i++)if(counts.get(i)==best)ties.add(options.get(i));
                topic=ties.get(rng.nextInt(ties.size()));start(Phase.PREPARE,0);
            }
            case PREPARE->{
                if(!field.prepared())return;
                for(var p:seats)if(active(p))field.grant(p);
                start(Phase.BUILD,challenge==SpecialEvents.Kind.RUSH?plan.buildTicks()*3/4:challenge==SpecialEvents.Kind.LEISURE?plan.buildTicks()+600:plan.buildTicks());field.timeLeft(remaining);
            }
            case BUILD->{
                remaining--;
                field.timeLeft(remaining);
                if(remaining==0){
                    if(field.pendingFloor()){
                        cancel();
                        for(var p:seats)if(active(p))host.floorNotice(p,"底板写入失败，本局取消并恢复场地");
                        return;
                    }
                    field.freeze();
                }else field.tick();
                if(remaining%20==0&&(remaining==1200||remaining==600||remaining<=200))host.alert(remaining/20,remaining!=600);
                if(remaining!=0)return;
                for(var p:seats)if(!left.contains(p)){
                    jury.add(p);
                    if(field.blocks(p)>=plan.minimumBlocks()){works.add(p);ballots.add(new HashMap<>());}
                }
                Collections.shuffle(works,rng);
                if(works.isEmpty())start(Phase.END,0);else start(Phase.TRANSFER,0);
            }
            case TRANSFER->{
                if(host.reviewReady(field.plot(works.get(index)))){
                    if(field.side==64)start(Phase.REVIEW,plan.reviewTicks());
                    else start(Phase.OBSERVE,200);
                }
            }
            case OBSERVE->{if(--remaining==0)start(Phase.REVIEW,plan.reviewTicks());}
            case REVIEW->{
                if(--remaining==0){
                    if(++index==works.size())start(Phase.STATS,plan.statsTicks());else start(Phase.TRANSFER,0);
                }
            }
            case STATS->{
                if(--remaining==0){
                    results=rank();podium=Math.min(3,results.size());start(Phase.REVEAL,plan.revealTicks());
                }
            }
            case REVEAL->{
                if(--remaining!=0)return;
                if(--podium>0){remaining=plan.revealTicks();return;}
                var finals=new ArrayList<Result>();
                for(var r:results){
                    int points=left.contains(r.owner())?0:switch(r.rank()){case 1->25;case 2->20;case 3->15;default->10;};
                    finals.add(new Result(r.owner,r.number,r.counts,r.defaults,r.raw,r.penalty,r.score,r.rank,points));
                }
                results=List.copyOf(finals);start(Phase.END,0);
            }
            default->{}
        }
    }
    public static boolean penalized(int low,int possible){return possible>=5&&4*low>3*possible;}
    private List<Result> rank(){
        var rows=new ArrayList<Result>();
        for(int i=0;i<works.size();i++){
            UUID owner=works.get(i);var ballot=ballots.get(i);
            int[] n=new int[5];int raw=0,defaults=0,low=0;
            for(UUID p:jury)if(!p.equals(owner)){
                int grade=ballot.getOrDefault(p,1);
                if(!ballot.containsKey(p))defaults++;
                raw+=GRADES[grade];n[grade]++;
            }
            for(var b:ballots)if(b.getOrDefault(owner,-1)==0)low++;
            boolean penalty=penalized(low,works.size()-1);
            rows.add(new Result(owner,i+1,Arrays.stream(n).boxed().toList(),defaults,raw,penalty,(raw*(penalty?85:100)+50)/100,0,0));
        }
        Collections.shuffle(rows,rng);
        rows.sort(Comparator.comparingInt(Result::score).thenComparingInt(r->r.counts.get(4))
            .thenComparingInt(r->r.counts.get(3)).thenComparingInt(r->r.counts.get(2)).reversed());
        var ranked=new ArrayList<Result>();
        for(var r:rows)ranked.add(new Result(r.owner,r.number,r.counts,r.defaults,r.raw,r.penalty,r.score,ranked.size()+1,0));
        return List.copyOf(ranked);
    }
    List<Result> announced(){
        return phase==Phase.REVEAL?results.subList(podium-1,Math.min(3,results.size())):List.of();
    }
    public List<Result> results(){check(phase==Phase.END,"未完成揭晓");return results;}
    public void settle(){
        for(var r:results())if(r.points()>0&&!paid.contains(r.owner())){
            host.award(match,theme(),seats.size(),r);paid.add(r.owner());
        }
    }
}
