package io.github.jiaotianjian67.smallgame;

import java.util.*;

/** Each accepted batch is one final score sample per team. No intermediate order affects ties. */
final class EventScores {
    record Event(long key,int team,int amount) {}
    private final int duration;
    private final int[] score;
    private final List<Map<Integer,Integer>> first=new ArrayList<>();
    private final Set<Long> processed=new HashSet<>();
    private int last=-1;
    EventScores(int teams,int duration) {
        if(teams<1 || teams>32 || duration<1 || duration>1800)
            throw new IllegalArgumentException("scores 参数无效");
        this.duration=duration;
        score=new int[teams];
        for(int i=0;i<teams;i++) first.add(new HashMap<>(Map.of(0,0)));
    }
    int points(int team){return score[team];}
    boolean step(int tick,List<Event> events) {
        if(tick<=last || tick>=duration || events.size()>96) return false;
        int[] delta=new int[score.length];
        var batch=new HashSet<Long>();
        int penalties=0,rewards=0;
        for(Event e:events) {
            if(e.team<0 || e.team>=score.length || e.amount< -100 || e.amount>100) return false;
            if(processed.contains(e.key) || !batch.add(e.key)) continue;
            if(e.amount<0) penalties++; else rewards++;
            delta[e.team]+=e.amount;
        }
        if(penalties>16 || rewards>80) return false;
        processed.addAll(batch);
        return stepTotals(tick,delta);
    }
    // One bounded net amount per team from server-arbitrated captures only.
    boolean stepTotals(int tick,int[] delta){
        if(tick<=last||tick>=duration||delta.length!=score.length)return false;
        for(int value:delta)if(value< -9600||value>9600)return false;
        last=tick;
        for(int i=0;i<score.length;i++) {
            score[i]=Math.clamp(score[i]+delta[i],0,1_000_000);
            first.get(i).putIfAbsent(score[i],tick);
        }
        return true;
    }
    boolean ahead(int a,int b){
        return score[a]>score[b] || score[a]==score[b] && first.get(a).get(score[a])<first.get(b).get(score[b]);
    }
    List<Integer> winners(Set<Integer> active) {
        if(active.isEmpty() || score.length==1) return List.of();
        var rank=Comparator.<Integer>comparingInt(i->score[i]).reversed()
                .thenComparingInt(i->first.get(i).get(score[i]));
        int best=Collections.min(active,rank);
        return active.stream().filter(i->rank.compare(i,best)==0).sorted().toList();
    }
}
