package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Foot;

final class SurvivalProbe {
    static final UUID A=new UUID(0,1),B=new UUID(0,2);
    static Foot foot(double x,double y){return new Foot(.5+x,y,.5,false);}
    static void equipment(SupplyPlan plan){
        var bag=new MatchStorage(plan.allowed,new FoundationProbe.Snapshot());
        assert bag.enter(A);
        var sword=new MatchStorage.Stack("wooden_sword",1);
        var hat=new MatchStorage.Stack("leather_helmet",1);
        if(!plan.survival.damage()){
            assert !bag.grant(A,sword) && !bag.grant(A,hat);
            return;
        }
        assert bag.grant(A,sword)&&bag.grant(A,hat);
        assert bag.move(A,1,MatchStorage.HEAD,1,1,bag.revision(A));
        for(int slot:new int[]{0,MatchStorage.HEAD}){
            long rev=bag.revision(A);
            bag.damage(A,slot,2);
            assert bag.get(A,slot).wear()==1 && bag.revision(A)!=rev;
            assert !bag.move(A,slot,1,1,2,rev);
            bag.damage(A,slot,2);
            assert bag.get(A,slot)==null;
        }
        assert bag.leave(A);
    }
    static void check(Api.Pack pack,Room.Mode mode,Api.Effects fx){
        int scale=mode.id().equals("speed")?2:1;
        int duration=4800/scale,end=5400/scale;
        int start=79;
        var duel=List.of(A,B);
        var solo=new Game(pack,List.of(A),start,17,mode);
        equipment(solo.supply);
        var plan=solo.supply.survival;
        assert plan.push()==mode.id().equals("build");
        assert plan.damage()!=mode.id().equals("build") && plan.protection()==200/scale;
        assert plan.duration()==duration && plan.overtime()==end-duration && plan.finalRadius()==2;
        assert plan.warning(2400/scale-100) && plan.warning(duration-100);
        int[] ticks={0,2400,3000,3600,4200,4800,5400},heights={-24,-24,-12,-4,0,10,16};
        for(int i=0;i<ticks.length-1;i++){
            for(int t=ticks[i]/scale;t<=ticks[i+1]/scale;t++){
                double value=heights[i]+(heights[i+1]-heights[i])*(double)(t*scale-ticks[i])/(ticks[i+1]-ticks[i]);
                assert Math.abs(plan.bottom(t)-value)<1e-9;
                assert plan.danger(t,foot(0,value),20).isEmpty();
                assert !plan.danger(t,foot(0,value-.001),20).isEmpty();
            }
        }
        solo.tick(start+duration-1,Map.of(A,foot(0,10)),fx);
        assert !solo.done();
        solo.tick(start+duration,Map.of(A,foot(0,10)),fx);
        assert solo.done()&&A.equals(solo.winner());
        var fail=new Game(pack,List.of(A),start,17,mode);
        fail.tick(start+duration,Map.of(A,foot(0,9.99)),fx);
        assert fail.done()&&fail.winner()==null&&fail.reason(A).equals("虚空");
        var tied=new Game(pack,duel,start,17,mode);
        var safe=Map.of(A,foot(2,16),B,foot(-2,16));
        tied.tick(start+duration,safe,fx);
        assert !tied.done();
        tied.tick(start+end-1,safe,fx);
        assert !tied.done();
        tied.tick(start+end,safe,fx);
        assert tied.done()&&tied.winner()==null&&tied.alive(A)&&tied.alive(B);
        var winner=new Game(pack,duel,start,17,mode);
        winner.tick(start+end,Map.of(A,foot(2,16),B,foot(2.01,16)),fx);
        assert winner.done()&&A.equals(winner.winner())&&winner.reason(B).equals("越界");
        var wipe=new Game(pack,duel,start,17,mode);
        wipe.tick(start+end,Map.of(A,foot(-2,15.99),B,foot(2.01,16)),fx);
        assert wipe.reason(A).equals("虚空")&&wipe.reason(B).equals("越界");
        assert wipe.done()&&wipe.winner()==null&&!wipe.alive(A)&&!wipe.alive(B);
    }
}
