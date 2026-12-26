package io.github.jiaotianjian67.smallgame;

import java.util.*;

/** 服务器线程内的一场连续派对。外层按实际人数、地图和空房筛选可用游戏，并控制投票截止。 */
final class Series {
    record Result(UUID match,String game,Map<UUID,Integer> points){
        Result{points=Map.copyOf(points);}
    }

    final int rounds;
    final boolean vote;
    final Set<String> pool;
    private final LinkedHashSet<UUID> roster=new LinkedHashSet<>();
    private final Set<UUID> departed=new HashSet<>();
    private final Set<String> played=new HashSet<>();
    private final Map<UUID,String> ballots=new HashMap<>();
    private final List<Result> results=new ArrayList<>();
    private List<String> choices=List.of();
    private Set<UUID> starters=Set.of();
    private String active;
    private long waitingSince=-1;
    private boolean ended;

    Series(UUID host,int rounds,boolean vote,Collection<String> pool){
        if(rounds!=3&&rounds!=5&&rounds!=10)throw new IllegalArgumentException("派对局数须为 3、5 或 10");
        if(host==null||pool==null||pool.isEmpty()||pool.size()>64)
            throw new IllegalArgumentException("需要房主和 1 至 64 款游戏");
        for(String id:pool)if(id==null||!id.matches("[a-z][a-z0-9_]{0,23}"))
            throw new IllegalArgumentException("游戏标识无效");
        this.rounds=rounds;
        this.vote=vote;
        this.pool=Collections.unmodifiableSet(new TreeSet<>(pool));
        roster.add(host);
    }

    UUID host(){return roster.isEmpty()?null:roster.getFirst();}
    Set<UUID> members(){return Collections.unmodifiableSet(roster);}
    boolean canJoin(UUID id){
        return id!=null&&!done()&&active==null&&roster.size()<32&&!roster.contains(id)&&!departed.contains(id);
    }
    boolean join(UUID id){return canJoin(id)&&roster.add(id);}
    boolean leave(UUID id){
        if(!roster.remove(id))return false;
        departed.add(id);
        ballots.remove(id);
        if(roster.isEmpty()){
            ended=true;
            abort();
        }
        return true;
    }

    int completed(){return results.size();}
    boolean done(){return ended||completed()>=rounds;}
    String active(){return active;}
    List<String> choices(){return choices;}

    /** 反复刷新时保留仍可用的候选和选票，避免玩家靠刷新重抽。连续 1200 刻无选项则提前结束。 */
    List<String> offer(Collection<String> available,long tick,Random random){
        if(done()||active!=null)return List.of();
        if(!choices.isEmpty()){
            if(available.containsAll(choices))return choices;
            choices=choices.stream().filter(available::contains).toList();
            ballots.values().removeIf(id->!choices.contains(id));
            if(!choices.isEmpty())return choices;
        }
        var options=new ArrayList<>(pool);
        options.retainAll(available);
        if(options.isEmpty()){
            if(waitingSince<0)waitingSince=tick;
            if(tick-waitingSince>=1200)ended=true;
            return List.of();
        }
        waitingSince=-1;
        if(played.containsAll(options))played.clear();
        options.removeAll(played);
        Collections.shuffle(options,random);
        choices=List.copyOf(options.subList(0,Math.min(vote?3:1,options.size())));
        return choices;
    }

    boolean vote(UUID id,String game){
        if(!vote||!roster.contains(id)||game==null||!choices.contains(game))return false;
        ballots.put(id,game);
        return true;
    }
    int votes(String game){return Collections.frequency(ballots.values(),game);}

    /** 锁定本局名单。零票等同全员平票。只有成功结算后才消耗轮换名额。 */
    String pick(Random random){
        if(choices.isEmpty())return null;
        var leaders=new ArrayList<String>();
        int best=-1;
        for(String game:choices){
            int count=votes(game);
            if(count>best){leaders.clear();best=count;}
            if(count==best)leaders.add(game);
        }
        active=leaders.get(random.nextInt(leaders.size()));
        starters=Set.copyOf(roster);
        choices=List.of();
        ballots.clear();
        return active;
    }

    void abort(){
        active=null;
        starters=Set.of();
        choices=List.of();
        ballots.clear();
    }

    /** 接入层传入本局真实比赛 ID 和归一化积分。非法批次不修改状态，可修正后重试。 */
    boolean settle(UUID match,Map<UUID,Integer> points){
        if(active==null||match==null||points==null||results.stream().anyMatch(r->r.match().equals(match)))return false;
        for(var e:points.entrySet()){
            Integer score=e.getValue();
            if(e.getKey()==null||!starters.contains(e.getKey())||score==null||score<0||score>100)return false;
        }
        var credited=new HashMap<UUID,Integer>();
        for(UUID id:starters)credited.put(id,roster.contains(id)?points.getOrDefault(id,0):0);
        results.add(new Result(match,active,credited));
        played.add(active);
        abort();
        return true;
    }

    static int rankPoints(int rank,int players){
        if(players<1||players>32||rank<1||rank>players)throw new IllegalArgumentException("派对名次或人数无效");
        return players==1?100:(int)Math.round(100.0*(players-rank)/(players-1));
    }
    static int outcome(boolean win,boolean draw){return draw?50:win?100:0;}

    List<Result> history(){return List.copyOf(results);}
    int points(UUID id){
        int sum=0;
        for(var result:results)sum+=result.points().getOrDefault(id,0);
        return sum;
    }
    List<UUID> standings(){
        return roster.stream().sorted(Comparator.comparingInt(this::points).reversed()).toList();
    }
    int rank(UUID id){
        if(!roster.contains(id))return 0;
        int score=points(id),rank=1;
        for(var who:roster)if(points(who)>score)rank++;
        return rank;
    }
}
