package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;
import static io.github.jiaotianjian67.smallgame.CaptureRound.*;
import static io.github.jiaotianjian67.smallgame.EventScores.Event;

public final class CaptureCheck {
    static void selfEffects(){
        var sounds=new BitSet();
        assert WolfTargets.firstSound(sounds,0);
        for(int n=0;n<4;n++)assert !WolfTargets.firstSound(sounds,0);
        assert WolfTargets.firstSound(sounds,1);
        sounds.clear();
        assert WolfTargets.firstSound(sounds,0);
        var effects=new WolfTargets.Condition();
        var ice=new TargetMatch.Status("freeze",40,2,40);
        var fire=new TargetMatch.Status("fire",40,4,40);
        effects.add(10,ice);
        effects.add(10,fire);
        assert effects.drain(20)==14&&effects.drain(14)==14;
        assert effects.slow(49)==40&&effects.active(49);
        assert effects.slow(50)==0&&!effects.active(50);
        effects.add(50,fire);
        assert effects.drain(3)==1;
        effects.add(51,ice);
        assert effects.drain(1)==1&&effects.active(90)&&!effects.active(91);
        var scores=new EventScores(2,1800);
        assert scores.stepTotals(0,new int[]{5,1});
        assert scores.stepTotals(1,new int[]{-34,0});
        assert !scores.stepTotals(1,new int[]{34,0});
        assert scores.points(0)==0&&scores.points(1)==1;
        var tools=new CaptureTools(32);
        var calls=new ArrayList<Integer>();
        tools.area=new CaptureTools.Area(){
            public List<Request> near(int seat){return List.of();}
            public Set<Integer> victims(UUID id){throw new AssertionError("不应作用于旁人");}
            public void push(UUID id,int seat){calls.add(seat);}
            public void status(int seat,TargetMatch.Status status){calls.add(seat);}
            public void freeze(UUID id,int until){}
        };
        tools.event="double";
        var hit=new Contribution(2,UUID.randomUUID(),1,true);
        var blast=new TargetMatch.Template("test",1,100,1,-3,false,100,false,false,100,"blast","normal",false,-1,"bomb",false,fire);
        assert tools.reward(null,10,hit,blast,Set.of(1,2),new int[3],new Random(1))==-3;
        assert calls.equals(List.of(2,2));
        var lucky=new TargetMatch.Template("test",1,100,1,0,false,100,false,false,100,"lucky","normal",false,-1,"lucky",true,null);
        tools.event="";
        int amount=tools.reward(null,11,hit,lucky,Set.of(1,2),new int[3],new Random(1));
        assert amount>=2&&amount<=5&&tools.held[2]!=null;
    }
    static void targets() {
        var b=new TargetRules.Budget();
        for(int i=0;i<4;i++) b.reserve(64);
        try { b.reserve(1); throw new AssertionError(); } catch(IllegalStateException expected) {}
        b.release(64);
        b.reserve(64);
        var layout=new EnclosedLayout(11,3,List.of(new EnclosedLayout.Rect(3,3,7,7,4)),List.of(new Pos(0,0,0)));
        var wandering=new TargetRules.Walk(24);
        int angled=0;
        Pos here=new Pos(0,0,0);
        for(int k=0;k<200;k++){
            Pos goal=wandering.choose(layout.roads,here,Set.of(),List.of(),null,true);
            assert layout.roads.contains(goal);
            if(goal.x()!=here.x()&&goal.z()!=here.z())angled++;
            here=goal;
        }
        assert angled>20;
        var extended=new CaptureRound(1,1800,0,4);
        UUID target=UUID.randomUUID();
        extended.register(target,1,20);
        assert extended.step(0,Set.of(0),List.of(new Request(0,target,Button.ATTACK,true,true,4.001)),x->true).isEmpty();
        assert extended.step(1,Set.of(0),List.of(new Request(0,target,Button.EXTENDED,true,true,4)),x->true).size()==1;
        var walk=new TargetRules.Walk(42);
        var cell=new Pos(0,0,0);
        var visited=new java.util.HashSet<Pos>();
        int dodges=0;
        for(int i=0;i<128;i++){
            cell=walk.choose(layout.roads,cell,Set.of(),List.of(new Pos(0,0,0)),null);
            assert layout.roads.contains(cell);
            if(i>=96)visited.add(cell);
            if(walk.dodge(i*40,true))dodges++;
            assert !walk.dodge(i*40+1,true);
        }
        assert visited.size()>2&&dodges>0&&dodges<128;
        assert TargetRules.escape(layout,new Pos(0,0,0),Set.of(),List.of(new Pos(-1,0,0))).equals(new Pos(1,0,0));
        var g=new CaptureRound(2,1800,6,2);
        UUID id=UUID.randomUUID();
        g.register(id,5,1800);
        var a=new Request(0,id,Button.ATTACK,true,true,2);
        var other=new Request(1,id,Button.INTERACT,true,true,1);
        var both=Set.of(0,1);
        assert g.step(0,both,List.of(new Request(0,id,Button.ATTACK,true,false,1),
                new Request(1,id,Button.INTERACT_AT,true,true,2.0001),
                new Request(0,id,Button.INTERACT,false,true,1)),i->true).isEmpty();
        assert g.step(1,Set.of(),List.of(a),i->true).isEmpty();
        var removed=new HashSet<UUID>();
        for(int i=0;i<5;i++) {
            var events=g.step(2+i*6,both,List.of(a,other,other),removed::add);
            assert events.size()==1 && events.getFirst().seat()==1 && events.getFirst().ordinal()==i+1;
            assert events.getFirst().complete()==(i==4);
            assert g.step(3+i*6,both,List.of(other),removed::add).isEmpty();
        }
        assert removed.equals(Set.of(id));
        assert g.step(40,both,List.of(a),removed::add).isEmpty();
        assert g.step(1800,both,List.of(a),removed::add).isEmpty();
    }
    static void fairness() {
        for(int seats=2;seats<=32;seats++) for(int interval:new int[]{6,7}) {
            int duration=15*seats*interval;
            var g=new CaptureRound(seats,duration,6,2);
            var present=new HashSet<Integer>();
            var wins=new int[seats];
            for(int i=0;i<seats;i++) present.add(i);
            for(int n=0;n<15*seats;n++){
                UUID id=UUID.randomUUID();
                g.register(id,1,duration);
                var inputs=new ArrayList<Request>();
                for(int i=0;i<seats;i++) inputs.add(new Request(i,id,Button.ATTACK,true,true,2));
                var events=g.step(n*interval,present,n%2==0?inputs:inputs.reversed(),x->true);
                assert events.size()==1;
                wins[events.getFirst().seat()]++;
            }
            for(int value:wins) assert value==15;
        }
    }
    static void refill() {
        var live=new LinkedHashMap<UUID,Integer>();
        var world=new World(){
            public void begin(int now){live.values().removeIf(t->t<=now);}
            public boolean present(UUID id){return live.containsKey(id);}
            public boolean remove(UUID id){return live.remove(id)!=null;}
            public UUID spawn(Spawn s,int expiry){
                UUID id=UUID.randomUUID();
                live.put(id,expiry);
                return id;
            }
        };
        var g=new CaptureRound(16,1800,6,2);
        var spawn=new Spawn(new Pos(0,0,0),"test",false,200,1);
        int replacements=0;
        for(int tick=0;tick<1800;tick++) {
            var stale=live.keySet().stream().limit(1).map(id->new Request(0,id,Button.ATTACK,true,true,1)).toList();
            boolean batch=tick%200<16;
            var events=g.advance(tick,Set.of(0),batch&&tick>=200?stale:List.of(),world,
                    batch?Collections.nCopies(4,spawn):List.of());
            assert events.isEmpty() && live.size()==Math.min(64,4*(tick+1)) && g.count()==live.size();
            if(batch && tick>=200)replacements+=4;
            if(tick>=1600)assert live.values().stream().allMatch(t->t<=1800);
        }
        assert replacements==512;
        g.advance(1800,Set.of(),List.of(),world,List.of(spawn));
        assert g.count()==0 && live.isEmpty();

        // Inject a conflicting registration during spawn to exercise rollback.
        var conflict=new CaptureRound(2,1800,6,2);
        var failing=new World(){
            public void begin(int tick){world.begin(tick);}
            public boolean present(UUID id){return world.present(id);}
            public boolean remove(UUID id){return world.remove(id);}
            public UUID spawn(Spawn s,int expiry){
                UUID id=world.spawn(s,expiry);
                conflict.register(id,1,expiry);
                return id;
            }
        };
        try {
            conflict.advance(0,Set.of(),List.of(),failing,List.of(spawn));
            throw new AssertionError("duplicate target accepted");
        } catch(IllegalArgumentException expected) {
            assert live.isEmpty() && conflict.count()==0;
        }
    }
    static void scores() {
        var s=new EventScores(2,1800);
        var both=Set.of(0,1);
        var first=new Event(1,0,2);
        assert s.step(5,List.of(first,first)) && s.points(0)==2;
        assert s.step(6,List.of(first,new Event(2,1,2),new Event(3,0,-1)));
        assert s.winners(both).equals(List.of(1));
        assert s.step(7,List.of(new Event(4,0,1))) && s.winners(both).equals(List.of(0));
        assert s.step(8,List.of(new Event(5,0,-7),new Event(6,1,-5)));
        assert s.points(0)==0 && s.winners(both).equals(List.of(0,1));
        assert !s.step(1800,List.of(first));
    }
    static void agility(){
        for(int scale:new int[]{50,100,150,200}){
            for(boolean baby:new boolean[]{false,true}){
                var tile=new Api.Pos(0,0,0);
                var old=new CaptureRound.Spawn(tile,"测试",baby,100,1,100,scale);
                var dyed=new CaptureRound.Spawn(tile,"测试",baby,100,1,100,scale,true,0);
                assert old.nativeBaby()==baby&&!dyed.nativeBaby()&&dyed.baby()==baby;
                assert old.entityScale()*(baby?.5:1)==dyed.entityScale();
            }
        }
        for(int count:new int[]{4,8,64}){
            var paths=new HashSet<List<Double>>();
            for(int i=0;i<count;i++){
                var pace=new TargetRules.Pace(i);
                var replay=new TargetRules.Pace(i);
                var speeds=new ArrayList<Double>();
                double last=1;
                for(int tick=0;tick<1800;tick++){
                    double speed=pace.scale(tick);
                    assert speed==replay.scale(tick)&&speed>=.85&&speed<=1.2;
                    assert Math.abs(speed-last)<.09;
                    assert pace.next-pace.started>=15&&pace.next-pace.started<=35;
                    speeds.add(speed);
                    last=speed;
                }
                assert paths.add(speeds);
            }
        }
        assert TargetRules.Pace.height(0)==0&&TargetRules.Pace.height(6)==0;
        for(int i=1;i<=3;i++){
            double y=TargetRules.Pace.height(i);
            assert y>TargetRules.Pace.height(i-1)&&y==TargetRules.Pace.height(6-i);
        }
        assert Math.abs(TargetRules.Pace.height(3)-.6)<1e-8;
    }
    public static void main(String[] args) {
        selfEffects();
        agility();
        if(!CaptureCheck.class.desiredAssertionStatus()) throw new AssertionError("需要 -ea");
        targets();
        scores();
        fairness();
        refill();
        System.out.println("OFFLINE budget, flight, capture and scores passed");
    }
}
