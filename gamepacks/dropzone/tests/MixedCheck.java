package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.*;

// #174/#175. 原始核心基线，采用真实 LandingRound 和合成的穿面样本。
public final class MixedCheck {
    static Sample at(double x,double z) {
        return new Sample(new Feet(x,1,z),new Feet(x,0,z),false);
    }

    static LandingRound race() {
        return new LandingRound(11,40,3,100,0,1800,cells->true,1,true);
    }

    static void mixed(LandingRound r,boolean legacy) {
        r.step(1,List.of(new Input(0,1,new Jump())));
        r.step(2,List.of(new Input(0,1,at(.5,.5))));
        assert r.remaining()==120 && r.player(0).points==1;
        assert r.crossing(at(.5,.5)).error()==Reason.CLOSED;
        assert r.crossing(at(-.5,.5)).error()==Reason.OUTSIDE;
        assert r.crossing(at(1.3,.5)).cell()==1;
        for(double x:new double[]{1,1.1,1.299999}) {
            Hit hit=r.crossing(at(x,.5));
            assert legacy ? hit.error()==Reason.CLOSED : hit.cell()==1 : hit;
        }
        assert r.crossing(at(10.99,.5)).cell()==(legacy?-1:10);
        r.step(3,List.of(new Input(0,2,new Jump())));
        var result=r.step(4,List.of(new Input(0,2,at(1.1,.5))));
        assert result.get(0)==(legacy?Reason.CLOSED:Reason.SUCCESS);
        assert r.remaining()==(legacy?120:119);
        assert r.player(0).points==(legacy?0:2);
        assert r.crossing(at(1.5,.5)).cell()==(legacy?1:-1);
    }

    static void deadline(int scoring,List<Integer> winners) {
        var r=race();
        for(int tick=1;tick<=1798;tick++) r.step(tick,List.of());
        var jumps=new ArrayList<Input>();
        var landings=new ArrayList<Input>();
        for(int i=0;i<scoring;i++) {
            int attempt=r.player(i).attempt;
            jumps.add(new Input(i,attempt,new Jump()));
            landings.add(new Input(i,attempt,at(i+.5,.5)));
        }
        r.step(1799,jumps);
        assert r.winners().isEmpty();
        r.step(1800,landings);
        assert r.winners().equals(winners) : r.winners();
        assert r.remaining()==121-scoring;
        r.step(1801,landings);
        assert r.remaining()==121-scoring && r.winners().equals(winners);
    }

    public static void main(String[] args) {
        if(!MixedCheck.class.desiredAssertionStatus()) throw new IllegalStateException("use -ea");
        deadline(0,List.of(0,1,2));
        deadline(1,List.of(0));
        deadline(2,List.of(0,1));
        deadline(3,List.of(0,1,2));
        System.out.println("PASS deadline: zero tie, sole winner, two leaders, all leaders");
        if(args.length==1 && args[0].equals("expect-mixed")) { mixed(race(),false); return; }
        mixed(race(),true);
        System.out.println("PASS legacy mixed footprint reproduces CLOSED");
    }
}
