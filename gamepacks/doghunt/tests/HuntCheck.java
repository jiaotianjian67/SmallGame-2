package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.CaptureRound.Request;
import io.github.jiaotianjian67.smallgame.EventScores.Event;
import static io.github.jiaotianjian67.smallgame.CaptureRound.Button.*;

final class HuntCheck {
    static UUID id(int i) { return new UUID(113,i); }
    static Request hit(int p,int i,double d) { return new Request(p,id(i),ATTACK,true,true,d); }

    static void crowd(int n, boolean fixed) {
        var round = new CaptureRound(n,1800,6,2);
        var seats = new HashSet<Integer>();
        var live = new HashSet<UUID>();
        for(int i=0;i<n;i++) seats.add(i);
        for(int i=0;i<4*n;i++) {
            live.add(id(i));
            round.register(id(i),1,1800);
        }
        for(int t=0;t<n;t++) {
            int tick=7*t;
            var inputs=new ArrayList<Request>();
            for(int p=n-1;p>=0;p--) for(var button:List.of(INTERACT_AT,ATTACK,INTERACT))
                inputs.add(new Request(p,id(t),button,true,true,2));
            var events=round.step(tick,seats,inputs,live::remove);
            assert events.size()==1 && events.getFirst().seat()==(fixed?t:tick)%n;
            assert events.getFirst().complete() && !live.contains(id(t));
            assert round.step(tick+1,seats,inputs,u->{throw new AssertionError();}).isEmpty();
        }
        assert live.size()==3*n;
    }

    static void limits() {
        var r=new CaptureRound(2,1800,6,2);
        r.register(id(0),1,200);
        r.register(id(1),1,1800);
        var active=Set.of(0);
        var bad=List.of(hit(0,0,Math.nextUp(2d)),hit(0,0,Double.NaN),hit(1,0,1),
                hit(0,99,1), new Request(0,id(0),INTERACT,true,false,1),
                new Request(0,id(0),ATTACK,false,true,1));
        assert r.step(0,active,bad,u->{throw new AssertionError();}).isEmpty();
        assert r.step(1,active,List.of(hit(0,1,1)),u->false).isEmpty();
        assert r.step(2,active,List.of(hit(0,1,1)),u->true).size()==1;
        assert r.step(7,active,List.of(hit(0,0,1)),u->true).isEmpty();
        assert r.step(8,active,List.of(hit(0,0,1)),u->true).size()==1;
        r.register(id(2),1,200);
        assert r.step(200,active,List.of(hit(0,2,1)),u->true).isEmpty();
        r.register(id(3),1,1800);
        assert r.step(1800,active,List.of(hit(0,3,1)),u->true).isEmpty();
    }

    static void giant() {
        var present=Set.of(0,1);
        var r=new CaptureRound(2,1800,6,2);
        var ledger=new EventScores(2,1800);
        var live=new HashSet<>(Set.of(id(0)));
        r.register(id(0),5,1800);
        for(int i=0;i<5;i++) {
            int p=i%2;
            var events=r.step(6*i,present,List.of(hit(1-p,0,2),hit(p,0,1)),live::remove);
            assert events.size()==1;
            var e=events.getFirst();
            assert e.seat()==p && e.ordinal()==i+1 && e.complete()==(i==4);
            assert live.isEmpty()==e.complete();
            var reward=new Event(e.ordinal(),p,2);
            assert ledger.step(6*i,List.of(reward,reward));
        }
        assert ledger.points(0)==6 && ledger.points(1)==4;
        assert ledger.step(30,List.of(new Event(6,1,2)));
        assert ledger.step(31,List.of(new Event(7,0,-1)));
        assert ledger.step(32,List.of(new Event(8,0,1)));
        assert ledger.winners(present).equals(List.of(0));
        assert !ledger.step(33,List.of(new Event(9,1,2),new Event(10,2,2)));
        assert ledger.points(1)==6;
        assert ledger.step(33,List.of(new Event(9,1,2)));
        assert ledger.points(1)==8;
        assert ledger.step(34,List.of(new Event(9,1,2))) && ledger.points(1)==8;
        assert !ledger.step(1800,List.of(new Event(11,0,10)));
        var solo=new EventScores(1,1800);
        assert solo.step(1,List.of(new Event(0,0,10))) && solo.points(0)==10;
        assert solo.winners(Set.of(0)).isEmpty();
    }

    static void streets() {
        var town=new EnclosedLayout(11,3,TownCheck.HOUSES,List.of(TownCheck.point(10)));
        var center=new Pos(0,0,0);
        for(var start:town.roads) {
            var choices=new HashSet<Pos>();
            for(var p:town.roads)
                if(Math.abs(p.x()-start.x())+Math.abs(p.z()-start.z())==1) choices.add(p);
            var step=TargetRules.escape(town,start,Set.of(),List.of(center));
            assert choices.contains(step);
            for(var q:choices) assert q.x()*q.x()+q.z()*q.z() <= step.x()*step.x()+step.z()*step.z();
            assert TargetRules.escape(town,start,choices,List.of(center)).equals(start);
        }
        var budget=new TargetRules.Budget();
        for(int i=0;i<4;i++) budget.reserve(64);
        try {budget.reserve(1);throw new AssertionError();}
        catch(IllegalStateException expected) { /* global limit */ }
        budget.release(64);
        budget.reserve(64);
    }

    public static void main(String[] args) {
        if(!HuntCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        for(int n=1;n<=16;n++) crowd(n,args[0].equals("fixed"));
        limits();
        giant();
        streets();
        System.out.println("OFFLINE 136 claims, 429 streets, cooldown, giant, ledger and budget PASS");
    }
}
