package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/** Seat assignment is frozen before construction. Social changes never move a player mid-match. */
final class TeamRound {
    final int count;
    private final Map<UUID,Integer> team;

    TeamRound(Collection<UUID> seats,int count,Function<UUID,List<UUID>> party,long seed){
        if(count<2||count>4||seats.size()<count||seats.size()>128)
            throw new IllegalArgumentException("队伍数需为 2–4 且不能超过参赛人数");
        this.count=count;
        var pending=new LinkedHashSet<>(seats);
        var groups=new ArrayList<List<UUID>>();
        for(var id:seats)if(pending.contains(id)){
            var group=new ArrayList<UUID>();
            for(var member:party.apply(id))if(pending.remove(member))group.add(member);
            if(pending.remove(id))group.add(id);
            groups.add(group);
        }
        var rng=new Random(seed);
        Collections.shuffle(groups,rng);
        groups.sort(Comparator.comparingInt(g->-g.size()));
        var remaining=new int[count];
        for(int i=0;i<seats.size();i++)remaining[i%count]++;
        var placed=new HashMap<UUID,Integer>();
        for(var group:groups){
            int at=0;
            while(at<group.size()){
                int best=rng.nextInt(count);
                for(int i=0;i<count;i++)if(remaining[i]>remaining[best])best=i;
                int n=Math.min(remaining[best],group.size()-at);
                remaining[best]-=n;
                while(n-->0)placed.put(group.get(at++),best);
            }
        }
        team=Map.copyOf(placed);
    }
    int index(UUID id){return team.getOrDefault(id,-1);}
    boolean allies(UUID a,UUID b){return index(a)>=0&&index(a)==index(b);}
    String name(UUID id){return "第 "+(index(id)+1)+" 队";}

    record Score(long[] totals,boolean[] present){
        int rank(int side){
            int ahead=0;
            for(int i=0;i<totals.length;i++)if(present[i]&&totals[i]>totals[side])ahead++;
            return ahead+1;
        }
        String summary(){
            var text=new StringJoiner(" · ");
            for(int i=0;i<totals.length;i++)text.add((i+1)+"队 "+(present[i]?Long.toString(totals[i]):"退"));
            return text.toString();
        }
    }
    Score score(Collection<UUID> members,ToLongFunction<UUID> points){
        long[] totals=new long[count];
        boolean[] present=new boolean[count];
        for(var id:members){
            int side=index(id);
            if(side<0)continue;
            present[side]=true;
            totals[side]+=points.applyAsLong(id);
        }
        return new Score(totals,present);
    }
}
