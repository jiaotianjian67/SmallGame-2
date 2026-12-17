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
