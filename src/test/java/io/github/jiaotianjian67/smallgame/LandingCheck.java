package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;
import static io.github.jiaotianjian67.smallgame.LandingArena.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.Reason.*;

public final class LandingCheck {
    static final class Field implements Site {
        boolean loaded=true;
        Set<Pos> cells=new HashSet<>();
        public boolean ready(LandingArena plan){return loaded;}
        public boolean reset(int seat,Spawn s) {
            return cells.contains(new Pos((int)Math.floor(s.x()),(int)s.y()-1,(int)Math.floor(s.z())));
        }
        public boolean place(Pos p,boolean target){return cells.add(p);}
        public boolean undo(Pos p){return cells.remove(p);}
    }
    static void arena() {
        Field site=new Field();
        LandingArena a=new LandingArena(11,40,site);
        assert a.step(0)==State.BUILDING && site.cells.size()==128;
        a.cancel();
        assert a.step(1)==State.CLEARED && site.cells.isEmpty();
        a=new LandingArena(11,40,site);
        assert a.step(0)==State.BUILDING && a.step(1)==State.READY;
        for(int i=0;i<16;i++) assert a.reset(i,Side.values()[i%4],1);
        assert !a.reset(0,Side.W,1) && !a.reset(16,Side.N,1);
        site.loaded=false;
        for(int i=2;i<=100;i++) assert a.step(i)==State.BUILDING;
        assert a.step(101)==State.CLEARING && a.step(102)==State.CLEARED;
        assert site.cells.isEmpty();
    }
    static Sample at(double x,double z) {
        return new Sample(new Feet(x,1,z),new Feet(x,-1,z),false);
    }
    static Input jump(int id,int n){return new Input(id,n,new Jump());}
    static void penalty(){
        var timed=new LandingRound(11,40,3,100,0,20,c->true,1,false,true,4,2);
        timed.step(1,List.of(jump(0,1),jump(1,1)));
        timed.step(2,List.of(new Input(0,1,at(-1,0)),new Input(1,1,at(-1,0))));
        assert timed.player(1).lives==2;
        timed.step(3,List.of(jump(0,2),jump(1,2)));
        timed.step(4,List.of(new Input(0,2,at(-1,0)),new Input(1,2,at(-.1,.5))));
        assert timed.player(0).lives==0&&timed.player(1).lives==2;
        for(int tick=5;tick<20;tick++)timed.step(tick,List.of());
        assert !timed.ended();
        timed.step(20,List.of());
        assert timed.winners().equals(List.of(1,2));
        var dead=new LandingRound(11,40,2,100,0,20,c->true,1,false,true,2,2);
        dead.step(1,List.of(jump(0,1)));
        dead.step(2,List.of(new Input(0,1,at(-1,0))));
        assert !dead.ended();
        dead.step(3,List.of(jump(1,1)));
        dead.step(4,List.of(new Input(1,1,at(-1,0))));
        assert dead.ended()&&dead.winners().isEmpty();
        var mixed=new LandingRound(11,40,1,100,3,0,c->true,1,false,true);
        mixed.step(1,List.of(jump(0,1)));
        assert mixed.step(2,List.of(new Input(0,1,at(.5,.5)))).get(0)==SUCCESS;
        assert mixed.crossing(at(1.1,.5)).cell()==1;
        assert mixed.crossing(at(10.99,.5)).cell()==10;
        assert mixed.crossing(at(11.3,.5)).error()==OUTSIDE;
        assert mixed.crossing(at(11.299999,.5)).error()==RETRY;
        assert mixed.crossing(at(-.1,1.5)).error()==RETRY;
        assert mixed.crossing(at(.7,.5)).error()==CLOSED;
        mixed.step(3,List.of(jump(0,2)));
        assert mixed.step(4,List.of(new Input(0,2,at(.700001,.5)))).get(0)==RETRY;
        assert mixed.remaining()==120&&mixed.player(0).points==1&&mixed.player(0).lives==3&&mixed.player(0).retries==1;
        for(int lives:new int[]{0,1,3})for(boolean keep:new boolean[]{false,true}){
            var g=new LandingRound(11,40,1,100,lives,lives==0?1800:0,c->true,1,keep);
            g.step(1,List.of(jump(0,1)));
            assert g.step(2,List.of(new Input(0,1,at(2,2)))).get(0)==SUCCESS;
            g.step(3,List.of(jump(0,2)));
            assert g.step(4,List.of(new Input(0,2,at(2,2)))).get(0)==CLOSED;
            assert g.player(0).points==0;
            assert g.player(0).lives==(lives==0?-1:keep?lives:lives-1);
            if(!keep)continue;
            g.step(5,List.of(jump(0,3)));
            var fast=new Sample(new Feet(-1,1,2),new Feet(-1,-4,2),false);
            assert g.step(6,List.of(new Input(0,3,fast))).get(0)==OUTSIDE;
            assert g.player(0).points==0&&g.player(0).lives==(lives==0?-1:lives);
            g.step(7,List.of(jump(0,4)));
            assert g.step(8,List.of(new Input(0,4,new Miss()))).get(0)==MISSED;
            assert g.player(0).lives==(lives==0?-1:lives-1);
        }
    }
    static void contest(boolean reverse) {
        Set<Integer> changes=new HashSet<>();
        var game=new LandingRound(11,40,3,100,3,0,changes::addAll);
        assert game.crossing(new Sample(new Feet(-1,1,1),new Feet(3,-1,1),false)).cell()==12;
        assert game.crossing(at(0.3,10.7)).cell()==110;
        assert game.crossing(at(0.299999,1)).error()==OUTSIDE;
        assert game.crossing(new Sample(new Feet(1,1,1),new Feet(1,0,1),true))==null;
        game.step(1,List.of(jump(0,1),jump(1,1),jump(2,1)));
        var land=List.of(new Input(0,1,at(0.4,0.5)),new Input(1,1,at(0.6,0.5)),new Input(2,1,at(0.8,0.5)));
        assert game.step(2,reverse?land.reversed():land).equals(Map.of(0,SUCCESS,1,SUCCESS,2,RETRY));
        assert game.owners.equals(Map.of(0,0));
        assert changes.equals(Set.of(0)) && game.remaining()==120;
        assert game.crossing(at(1.3,0.5)).error()==null;
        assert game.crossing(at(1.299999,1.299999)).error()==CLOSED;
        assert game.step(2,land).isEmpty() && game.step(3,land).isEmpty();
        assert game.player(2).lives==3 && game.player(2).failures==0;
    }
    static void clocks() {
        var g=new LandingRound(11,40,2,100,1,0,c->true);
        for(int t=1;t<100;t++) g.step(t,List.of(new Input(0,1,new Turn(Side.W))));
        assert g.player(0).due==100 && g.player(0).side==Side.W;
        assert g.step(100,List.of(jump(0,1))).equals(Map.of(1,TIMEOUT));
        assert g.winners().equals(List.of(0)) && g.player(0).failures==0;
        var race=new LandingRound(11,40,2,100,0,1800,c->true);
        race.step(1,List.of(jump(0,1),jump(1,1)));
        for(int t=2;t<1800;t++) race.step(t,List.of());
        assert !race.ended();
        assert race.step(1800,List.of(new Input(0,1,at(1,1)))).get(0)==SUCCESS;
        assert race.winners().equals(List.of(0)) && race.player(1).failures==0;
        var all=new LandingRound(11,40,2,100,1,0,c->true);
        all.step(1,List.of(jump(0,1),jump(1,1)));
        all.step(2,List.of(new Input(1,1,at(2,2))));
        all.step(3,List.of(jump(1,2)));
        all.step(4,List.of(new Input(0,1,new Miss()),new Input(1,2,new Miss())));
        assert all.ended() && all.winners().equals(List.of(1));
        var fail=new LandingRound(11,40,1,100,3,0,c->false);
        fail.step(1,List.of(jump(0,1)));
        assert fail.step(2,List.of(new Input(0,1,at(1,1)))).isEmpty();
        assert fail.aborted() && fail.player(0).points==0 && fail.remaining()==121;
    }
    static void exhaust(int players) {
        var g=new LandingRound(11,40,players,100,3,0,c->true);
        for(int n=1;n<=121;n++) {
            var events=new ArrayList<Input>();
            events.add(jump(0,n));
            if(n==1) for(int i=1;i<players;i++) events.add(jump(i,1));
            g.step(2*n-1,events);
            assert g.step(2*n,List.of(new Input(0,n,at((n-1)%11+0.5,(n-1)/11+0.5)))).get(0)==SUCCESS;
        }
        assert g.ended() && g.remaining()==0 && g.player(0).best==121;
        for(int i=1;i<players;i++) assert g.player(i).failures==0;
        assert g.winners().equals(players==1?List.of():List.of(0));
    }
    static void capture(){
        var changes=new ArrayList<Set<Integer>>();
        var game=new LandingRound(3,30,2,20,0,1800,changes::add,0,false,true,0,0,true);
        for(int i=1;i<=9;i++){
            game.step(2*i-1,List.of(jump(0,i)));
            game.step(2*i,List.of(new Input(0,i,at((i-1)%3+.5,(i-1)/3+.5))));
        }
        assert !game.ended()&&game.remaining()==0&&game.player(0).points==9;
        game.step(19,List.of(jump(0,10),jump(1,1)));
        game.step(20,List.of(new Input(0,10,at(.25,.5)),new Input(1,1,at(.75,.5))));
        assert game.owners.get(0)==0&&changes.size()==9;
        game.step(21,List.of(jump(0,11),jump(1,2)));
        game.step(22,List.of(new Input(0,11,at(.25,.5)),new Input(1,2,at(.5,.5))));
        assert game.owners.get(0)==1&&game.player(0).points==8&&game.player(1).points==1;
        game.step(23,List.of(jump(0,12),jump(1,3)));
        game.step(24,List.of(new Input(0,12,at(-.1,.5)),new Input(1,3,at(.5,.5))));
        assert changes.size()==10;
        for(int i=25;i<1799;i++)game.step(i,List.of());
        assert game.player(0).points==8&&game.player(1).points==1;
        int n=game.player(0).attempt;
        game.step(1799,List.of(jump(0,n)));
        game.step(1800,List.of(new Input(0,n,at(.5,.5))));
        assert game.ended()&&game.winners().equals(List.of(0));
        assert game.player(0).points==9&&game.player(1).points==0;
        var duel=new LandingRound(3,30,2,20,0,20,s->true,0,false,true,0,0,true);
        duel.step(1,List.of(jump(0,1),jump(1,1)));
        duel.step(2,List.of(new Input(0,1,at(.25,.5)),new Input(1,1,at(.75,.5))));
        assert duel.owners.isEmpty();
        duel.step(3,List.of(jump(0,2),jump(1,2)));
        duel.step(4,List.of(new Input(0,2,at(.5,.5)),new Input(1,2,at(1.5,.5))));
        for(int i=5;i<19;i++)duel.step(i,List.of());
        duel.step(19,List.of(jump(0,3),jump(1,3)));
        duel.step(20,List.of(new Input(0,3,at(1.5,.5)),new Input(1,3,at(.5,.5))));
        assert duel.owners.equals(Map.of(0,1,1,0))&&duel.winners().equals(List.of(0,1));
        assert duel.player(0).points==1&&duel.player(1).points==1;
        var abort=new LandingRound(3,30,2,20,0,20,s->false,0,false,true,0,0,true);
        abort.step(1,List.of(jump(0,1)));
        abort.step(2,List.of(new Input(0,1,at(.5,.5))));
        assert abort.aborted()&&abort.owners.isEmpty()&&abort.player(0).points==0;
    }
    public static void main(String[] args) {
        for(int lives:List.of(0,3)){
            var match=new LandingRound(11,40,1,100,lives,lives==0?1800:0,cells->true,2);
            match.player(0).points=4;
            for(int i=1;i<=3;i++){
                match.step(2*i-1,List.of(jump(0,i)));
                match.step(2*i,List.of(new Input(0,i,at(i==3?-1:.5,.5))));
            }
            assert match.player(0).points==1&&match.player(0).failures==2;
            assert match.player(0).lives==(lives==0?-1:1);
        }
        if(!LandingCheck.class.desiredAssertionStatus()) throw new AssertionError("需要 -ea");
        capture();
        arena();
        penalty();
        contest(true);
        contest(false);
        clocks();
        for(int n=1;n<=16;n++) exhaust(n);
        System.out.println("OFFLINE landing 1–16, 121 cells, arbitration and clocks passed");
    }
}
