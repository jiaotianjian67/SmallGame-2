package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.ToLongFunction;

/** Local to the finished match. Ties never depend on seat order. */
final class Honors {
    static final class Motion {
        private Api.Foot last;
        private long at,streak;
        long distance,longest,jumps,air,climb;
        void step(Api.Foot f,long now){
            if(last!=null&&now-at==5){
                double x=f.x()-last.x(),z=f.z()-last.z(),y=f.y()-last.y(),d=x*x+z*z;
                if(d<=16&&Math.abs(y)<=4){
                    distance+=Math.round(Math.sqrt(d)*100);
                    if(!f.grounded())air++;
                    if(y>0&&last.grounded()&&!f.grounded())jumps++;
                    if(y>0)climb+=Math.round(y*100);
                    streak=d>.09?streak+1:0;longest=Math.max(longest,streak);
                }else streak=0;
            }else streak=0;
            at=now;last=f;
        }
    }
    private final Map<UUID,String> names;
    final List<UUID> winners;
    final Map<UUID,Integer> places=new LinkedHashMap<>();
    void place(UUID id,int rank){
        if(names.containsKey(id)&&rank>=1&&rank<=3)places.put(id,rank);
    }
    final List<String> lines=new ArrayList<>();
    Honors(Map<UUID,String> names,List<UUID> winners){
        this.names=names;
        this.winners=winners.stream().filter(names::containsKey).toList();
    }
    void best(String label,ToLongFunction<UUID> metric){
        if(lines.size()>=5||winners.isEmpty())return;
        long high=0;UUID first=null;
        for(UUID id:names.keySet()){
            long v=metric.applyAsLong(id);
            if(v>high){high=v;first=id;}
            else if(v==high)first=null;
        }
        if(first!=null)lines.add(label+" · "+names.get(first));
    }
    static Honors match(Room r,Map<UUID,MatchReport> reports){
        var h=new Honors(r.members,reports.entrySet().stream().filter(e->e.getValue().result()==MatchReport.Result.WIN)
            .map(Map.Entry::getKey).toList());
        var g=r.game;
        if(r.teams==null&&g.roles==null&&g.search==null&&!h.winners.isEmpty()){
            var rank=g.snapshotRanks();
            reports.keySet().forEach(id->h.place(id,rank.applyAsInt(id)));
        }
        if(g.roles!=null){
            h.best("本局 MVP",id->g.roles.landed(id)*1000L+g.roles.collected(id));
            h.best("黄金收藏家",g.roles::collected);
            h.best("暗夜杀手",id->g.roles.role(id)==RoleRound.Role.ATTACKER?g.roles.landed(id):0);
            h.best("最佳侦探",id->g.roles.role(id)==RoleRound.Role.INVESTIGATOR?g.roles.landed(id):0);
        }else{
            var cut=IntroShot.Cut.of(r.pack);
            h.best("本局 MVP",g.scoreWin||g.targets!=null||g.landing!=null||g.territory!=null||g.search!=null?g::rankingPoints:g::score);
            if(g.search!=null){
                var s=g.search;
                h.best("王牌猎人",id->s.round.stats(s.index(id)).found());
                h.best("胆量担当",id->s.round.stats(s.index(id)).bells());
                h.best("伪装大师",id->s.round.stats(s.index(id)).survived());
            }else if(g.targets!=null){
                h.best("捕捉达人",id->g.targets.captures[g.targets.seats.indexOf(id)]);
                h.best("连续捕捉",g.targets::combo);
                h.best("多面猎手",g.targets::variety);
            }
            else if(g.territory!=null){
                h.best("领地争夺者",g.territory::points);
                h.best("色彩大师",id->g.territory.contributions[g.territory.seats.indexOf(id)]);
            }
            else if(g.landing!=null){
                h.best("跳水冠军",g::rankingPoints);
                h.best("连续入水",id->g.landing.player(id).best);
                h.best("极限落点",id->g.landing.player(id).highest);
                h.best("完美入水",id->g.landing.player(id).failures==0?g.landing.player(id).hits:0);
            }
            else if(g.ownership()!=null){
                h.best("传递大师",id->g.ownership().passes.getOrDefault(id,0));
                h.best("极限脱手",id->g.ownership().clutch.getOrDefault(id,0));
            }else h.best(switch(cut){
                case RUN->"跑酷大师";case SNOW->"雪地霸主";case RISE->"云端幸存者";
                case COLOR->"色彩专家";case PASS->"极限脱手";case RAIN->"闪避大师";default->"最终幸存者";
            },g::score);
        }
        if(!g.supplyStats.isEmpty()){
            String[] titles={"搭建能手","地形破坏者","道具达人","中心争夺者","遗物收藏家","救援之星"};
            for(int i=0;i<titles.length;i++){
                int index=5+i;
                h.best(titles[i],id->g.supplyStats.containsKey(id)?g.supplyStats.get(id)[index]:0);
            }
        }
        if(!r.motion.isEmpty()){
            Motion zero=new Motion();
            h.best("远行者",id->r.motion.getOrDefault(id,zero).distance/100);
            h.best("疾行不息",id->r.motion.getOrDefault(id,zero).longest/4);
            h.best("腾跃高手",id->r.motion.getOrDefault(id,zero).jumps);
            h.best("滞空达人",id->r.motion.getOrDefault(id,zero).air/4);
            h.best("攀登能手",id->r.motion.getOrDefault(id,zero).climb/100);
        }
        return h;
    }
}
