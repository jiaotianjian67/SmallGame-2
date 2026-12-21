package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.LandingArena.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.Reason.*;

// Only compiled against the offline contract JAR. No world, network or production ZIP.
public final class DropCheck {
    static class Field implements Site {
        Set<Api.Pos> cells=new HashSet<>();
        int resets;
        public boolean ready(LandingArena plan){return true;}
        public boolean place(Api.Pos p,boolean target){
            assert target==(p.y()==-1);
            return cells.add(p);
        }
        public boolean undo(Api.Pos p){return cells.remove(p);}
        public boolean reset(int id,Spawn s){
            resets++;
            return cells.contains(new Api.Pos((int)Math.floor(s.x()),39,(int)Math.floor(s.z()))) && s.y()==40;
        }
    }

    static void field() {
        Field site=new Field();
        for(int i=0;i<3;i++){
            var arena=new LandingArena(11,40,site);
            assert arena.step(1)==State.BUILDING && site.cells.size()==128;
            assert !arena.reset(0,Side.N,1);
            if(i>0){
                assert arena.step(2)==State.READY && site.cells.size()==145;
                for(int seat=0;seat<16;seat++){
                    assert arena.reset(seat,Side.values()[seat%4],2);
                    assert !arena.reset(seat,Side.S,2);
                }
            }
            arena.cancel();
            arena.step(3);
            assert arena.step(4)==State.CLEARED && site.cells.isEmpty();
        }
        assert site.resets==32;
    }

    static Input jump(int id,int a){return new Input(id,a,new Jump());}
    static Sample at(double x,double z){return new Sample(new Feet(x,1,z),new Feet(x,-1,z),false);}
    static Input land(int id,int a,double x,double z){return new Input(id,a,at(x,z));}

    static void pool(int n,int lives){
        var used=new HashSet<Integer>();
        var game=new LandingRound(11,40,n,100,lives,lives==0?1800:0,cells->{
            assert cells.size()==1 && Collections.disjoint(used,cells);
            return used.addAll(cells);
        });
        for(int i=0;i<121;i++){
            var up=new ArrayList<Input>();
            var down=new ArrayList<Input>();
            for(int id=n-1;id>=0;id--){
                up.add(jump(id,i+1));
                if(i==120 && n>=4 && id==n-1) continue; // still airborne
                double dx=id%2==0?.4:.6;
                if(i==120 && id==2) dx=.65;
                down.add(land(id,i+1,i%11+dx,i/11+.5));
            }
            assert game.step(i*2+1,up).isEmpty();
            var out=game.step(i*2+2,down);
            assert used.contains(i) && game.remaining()==120-i;
            for(Input e:down) assert out.get(e.seat())==(i==120 && e.seat()==2?RETRY:SUCCESS);
            assert game.ended()==(i==120);
        }
        for(int i=0;i<n;i++){
            var p=game.player(i);
            boolean top=i!=2 && !(n>=4 && i==n-1);
            assert p.points==(top?121:120) && p.streak==p.points && p.best==p.points && p.highest==40;
            assert p.failures==0 && p.jumps==121 && p.retries==(i==2?1:0);
            assert game.winners().contains(i)==(n>1 && top);
        }
    }

    static void edges(){
        var g=new LandingRound(11,40,2,100,1,0,c->true);
        assert g.crossing(at(1,1)).cell()==12;
        assert g.crossing(at(.299999,1)).error()==OUTSIDE;
        assert g.crossing(at(10.7,10.7)).cell()==120;
        g.step(1,List.of(jump(0,1),jump(1,1)));
        Sample moved=new Sample(new Feet(.5,40,.5),new Feet(.5,0,.5),true);
        assert g.step(2,List.of(new Input(0,1,moved))).isEmpty();
        assert g.step(3,List.of(land(0,1,.5,.5))).get(0)==SUCCESS;
        assert g.crossing(at(1.3,.5)).cell()==1;
        assert g.crossing(at(1.299999,.5)).error()==CLOSED;
        assert g.crossing(at(1,1)).error()==CLOSED;
        g.step(4,List.of(jump(0,2)));
        assert g.step(5,List.of(land(0,1,.5,.5))).isEmpty();
        assert g.step(6,List.of(land(0,2,.5,.5),land(1,1,.5,.5))).size()==2;
        assert g.winners().equals(List.of(0));

        var failed=new LandingRound(11,40,1,100,3,0,c->false);
        failed.step(1,List.of(jump(0,1)));
        assert failed.step(2,List.of(land(0,1,1,1))).isEmpty();
        assert failed.aborted() && failed.player(0).points==0 && failed.remaining()==121;
    }

    static void clock(){
        var g=new LandingRound(11,40,2,100,0,1800,c->true);
        for(int t=1;t<100;t++) g.step(t,List.of(new Input(0,1,new Turn(Side.values()[t%4]))));
        assert g.player(0).due==100;
        assert g.step(100,List.of(jump(1,1))).equals(Map.of(0,TIMEOUT));
        assert g.player(0).points==0;
        g.step(101,List.of(land(1,1,.5,.5)));
        g.step(102,List.of(jump(1,2)));
        g.step(103,List.of(land(1,2,.5,.5)));
        assert g.player(1).points==0;
        for(int t=104;t<1799;t++) g.step(t,List.of());
        int a=g.player(0).attempt;
        g.step(1799,List.of(jump(0,a)));
        assert g.step(1800,List.of(land(0,a,2.5,.5))).get(0)==SUCCESS;
        assert g.winners().equals(List.of(0));
    }

    public static void main(String[] args){
        if(!DropCheck.class.desiredAssertionStatus()) throw new IllegalStateException("require -ea");
        field(); edges(); clock();
        for(int n=1;n<=16;n++) for(int lives:new int[]{3,1,0}) pool(n,lives);
        System.out.println("PASS offline field, edges, clock, 48 pools / 5808 seals");
    }
}
