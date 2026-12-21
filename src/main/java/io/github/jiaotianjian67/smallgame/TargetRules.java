package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

final class TargetRules {
    static final class Budget {
        private int reserved;
        void reserve(int count) {
            if(count<1 || count>64 || reserved+count>256) throw new IllegalStateException("目标数量超限");
            reserved+=count;
        }
        void release(int count) { reserved-=count; }
    }
    // A separate random stream keeps the route and dodge rolls independent of pace changes.
    static final class Pace {
        final Random random;
        int next,started;
        double from=1,target=1;
        Pace(long seed){random=new Random(~seed);}
        double scale(int tick){
            if(tick>=next){
                from=target;
                target=(85+random.nextInt(36))/100.0;
                started=tick;
                next=tick+15+random.nextInt(21);
            }
            double t=Math.clamp((tick-started)/6.0,0,1);
            return from+(target-from)*t*t*(3-2*t);
        }
        static double progress(int age,double rise){
            if(rise==0)return age/6.0;
            return rise>0?Math.max(0,age-2)/4.0:Math.min(1,age/4.0);
        }
        static double elevation(int age,double rise){
            if(rise==0)return height(age);
            if(rise<0)return elevation(6-age,-rise)+rise;
            return age<=2?rise*age/2:rise+.025*(age-2)*(6-age);
        }
        static double height(int age){
            return age<=0||age>=6?0:.6*age*(6-age)/9;
        }
    }
    static final class Walk {
        final Random random;
        Pos goal,previous,blocked;
        int until,boost,nextRoll;
        Walk(long seed){random=new Random(seed);}
        boolean dodge(int tick,boolean aimed){
            if(!aimed||tick<nextRoll)return false;
            nextRoll=tick+40;
            if(random.nextInt(4)!=0)return false;
            boost=tick+5;
            return true;
        }
        Pos choose(Set<Pos> roads,Pos here,Set<Pos> busy,List<Pos> threats,Pos lure){
            return choose(roads,here,busy,threats,lure,false);
        }
        Pos choose(Set<Pos> roads,Pos here,Set<Pos> busy,List<Pos> threats,Pos lure,boolean wander){
            double best=-Double.MAX_VALUE;
            Pos result=here;
            for(int i=0;i<(wander?16:4);i++){
                int dx=i<4?(i==0?1:i==1?-1:0):random.nextInt(7)-3;
                int dz=i<4?(i==2?1:i==3?-1:0):random.nextInt(7)-3;
                if(dx==0&&dz==0)continue;
                var q=new Pos(here.x()+dx,0,here.z()+dz);
                if(!roads.contains(q))continue;
                if(i>=4){
                    boolean clear=true;
                    // Short segments only. Check both shoulders of diagonal turns.
                    for(int x=Math.min(0,dx);x<=Math.max(0,dx);x++)
                        for(int z=Math.min(0,dz);z<=Math.max(0,dz);z++)
                            if(!roads.contains(new Pos(here.x()+x,0,here.z()+z)))clear=false;
                    if(!clear)continue;
                }
                double score=random.nextDouble()*1.6;
                if(q.equals(blocked))score-=30;
                if(busy.contains(q))score-=10;
                if(lure!=null)score-=4*distance(q,lure);
                else{
                    double nearest=7;
                    for(var p:threats)nearest=Math.min(nearest,distance(p,q));
                    score+=nearest*2;
                    if(q.equals(previous))score-=6;
                    else if(previous!=null&&distance(previous,q)>1.9)score+=.6;
                }
                if(score>best){best=score;result=q;}
            }
            previous=here;blocked=null;
            return goal=result;
        }
        static double distance(Pos a,Pos b){return Math.hypot(a.x()-b.x(),a.z()-b.z());}
    }
    static Pos escape(EnclosedLayout layout,Pos here,Set<Pos> busy,List<Pos> threats) {
        Pos best=here;
        double score=-1;
        for(int i=0;i<4;i++) {
            Pos p=new Pos(here.x()+(i==0?1:i==1?-1:0),0,here.z()+(i==2?1:i==3?-1:0));
            if(!layout.roads.contains(p) || busy.contains(p)) continue;
            double nearest=Double.POSITIVE_INFINITY;
            for(Pos q:threats) nearest=Math.min(nearest,Math.hypot(p.x()-q.x(),p.z()-q.z()));
            if(nearest>score) { best=p; score=nearest; }
        }
        return best;
    }
}
