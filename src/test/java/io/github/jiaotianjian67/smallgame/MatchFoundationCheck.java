package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;
import static io.github.jiaotianjian67.smallgame.IslandPlan.*;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;

public final class MatchFoundationCheck {
    static final class Field implements Site {
        final Set<Pos> used=new HashSet<>();
        boolean loaded=true;
        int failAt=-1;
        public boolean loaded(Pos p){return loaded;}
        public boolean empty(Pos p){return !used.contains(p);}
        public boolean owns(Cell c){return used.contains(c.pos());}
        public boolean place(Cell c){return used.size()!=failAt && used.add(c.pos());}
        public boolean undo(Cell c){return used.remove(c.pos());}
    }

    static void reject(int n,List<Pos> seats) {
        try { new IslandPlan(n,8,5,seats); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { assert expected.getMessage().startsWith("arena.islands"); }
    }

    static void checkPlan(int n,int r,int width,List<Pos> seats) {
        var plan=new IslandPlan(n,r,width,seats);
        assert plan.cells.size()==180*n+width*width && plan.boundary<=37;
        var field=new Field();
        var job=plan.new Build(field);
        field.loaded=false;
        assert job.step(0)==State.BUILDING && field.used.isEmpty();
        field.loaded=true;
        long tick=1;
        while (job.step(tick)==State.BUILDING) {
            assert tick<26 && field.used.size()==tick*128;
            job.step(tick);
            assert field.used.size()==tick*128;
            tick++;
        }
        assert job.canSpawn() && field.used.size()==plan.cells.size();
        var first=seats.getFirst();
        field.used.remove(first);
        assert !job.canSpawn();
        field.used.add(first);
        var obstruction=new Pos(first.x(),2,first.z());
        field.used.add(obstruction);
        assert !job.canSpawn();
        job.cancel();
        while (job.step(++tick)!=State.CLEARED) assert tick<60;
        assert field.used.equals(Set.of(obstruction));
        field.used.clear();
        field.failAt=135;
        job=plan.new Build(field);
        assert job.step(1)==State.BUILDING && job.step(2)==State.CLEARING;
        assert job.step(3)==State.CLEARING && field.used.size()==7;
        assert job.step(4)==State.CLEARED && field.used.isEmpty();
    }

    static final class Snapshot implements Backup {
        boolean enabled;
        final Set<UUID> saved=new HashSet<>();
        public boolean save(UUID p){return enabled && saved.add(p);}
        public boolean restore(UUID p){return enabled && saved.remove(p);}
    }

    static void inventory() {
        var snapshot=new Snapshot();
        var types=Map.of("a",new Item(64,0),"b",new Item(1,HEAD));
        var one=new MatchStorage(types,snapshot);
        var other=new MatchStorage(types,snapshot);
        UUID p=UUID.randomUUID(), q=UUID.randomUUID();
        assert !one.enter(p);
        snapshot.enabled=true;
        assert one.enter(p) && !other.enter(p) && other.enter(q);
        var helmet=new MatchStorage.Stack("b",1);
        assert other.grant(q,helmet);
        assert other.click(q,0,false,1,other.revision(q));
        long carrying=other.revision(q);
        var blocks=new MatchStorage.Stack("a",5);
        assert other.issue(q,1,List.of(blocks),-1)==Result.QUEUED;
        assert other.revision(q)==carrying&&other.get(q,CURSOR).equals(helmet);
        assert other.click(q,HEAD,false,2,carrying);
        assert other.get(q,CURSOR)==null&&other.get(q,HEAD).equals(helmet)&&other.get(q,0).equals(blocks);
        assert !other.click(q,HEAD,false,3,carrying);
        assert !other.spend(q,0,blocks,()->false)&&other.get(q,0).count()==5;
        assert other.spend(q,0,blocks,()->true)&&other.get(q,0).count()==4;
        assert !other.spend(q,0,blocks,()->true)&&other.get(q,0).count()==4;
        assert other.take(q,HEAD).equals(helmet)&&other.take(q,0).count()==4;
        var a=new MatchStorage.Stack("a",64);
        assert !one.grant(p,new MatchStorage.Stack("unknown",1));
        assert one.grant(p,a) && !one.swap(p,0,MENU,0) && !one.swap(p,0,HEAD,0);
        assert one.quickMove(p,0,0) && one.get(p,9).equals(a) && one.quickMove(p,9,0);
        assert one.swap(p,0,CURSOR,0) && one.swap(p,CURSOR,OFFHAND,0);
        assert one.grant(p,new MatchStorage.Stack("b",1)) && one.swap(p,0,HEAD,0);
        var id=one.drop(p,OFFHAND,1).orElseThrow();
        assert !other.pickup(q,id,1) && one.pickup(p,id,1) && !one.pickup(p,id,1);
        id=one.drop(p,0,2).orElseThrow();
        assert !one.pickup(p,id,302);
        for(int i=0;i<8;i++) assert one.swap(p,0,1,303);
        assert !one.swap(p,0,1,303);
        for(int i=0;i<64;i++) {
            assert one.grant(p,a);
            assert one.drop(p,0,304+i).isPresent();
        }
        for(int i=0;i<35;i++) assert one.grant(p,a);
        assert !one.grant(p,a) && one.get(p,MENU)==null;
        assert !one.quickMove(p,0,370) && one.get(p,0).equals(a);
        assert one.drop(p,0,370).isEmpty() && one.get(p,0).equals(a);
        snapshot.enabled=false;
        assert !one.leave(p) && !one.swap(p,0,1,371) && !one.grant(p,a);
        snapshot.enabled=true;
        assert one.leave(p) && one.leave(p) && other.leave(q) && snapshot.saved.isEmpty();
    }

    static void rewards() {
        Snapshot backup=new Snapshot();
        backup.enabled=true;
        UUID p=UUID.randomUUID();
        var bag=new MatchStorage(Map.of("a",new Item(64,0),"b",new Item(1,0)),backup);
        var unit=new MatchStorage.Stack("b",1);
        var five=new MatchStorage.Stack("a",5);
        assert bag.enter(p);
        assert bag.grant(p,new MatchStorage.Stack("a",59));
        for(int i=1;i<34;i++) assert bag.grant(p,unit);
        long before=bag.revision(p);
        var gift=List.of(five,unit,unit);
        assert bag.issue(p,1,gift,-1)==Result.QUEUED;
        assert bag.get(p,0).count()==59 && bag.get(p,35)==null && bag.revision(p)==before;
        assert bag.issue(p,1,gift,-1)==Result.REJECTED;
        assert bag.move(p,1,OFFHAND,1,1,before);
        assert bag.oldest(p)==-1 && bag.get(p,0).count()==64 && bag.get(p,35).equals(unit);
        assert bag.get(p,1).equals(unit) && bag.issue(p,1,gift,-1)==Result.REJECTED;
        assert !bag.move(p,0,CURSOR,10,1,before);
        assert !bag.swap(p,0,CURSOR,1,before) && !bag.quickMove(p,1,1,before);
        assert bag.drop(p,0,1,before).isEmpty();
        assert bag.move(p,0,CURSOR,10,1,bag.revision(p));
        assert bag.get(p,0).count()==54 && bag.get(p,CURSOR).count()==10;
        assert !bag.move(p,CURSOR,0,11,1,bag.revision(p));
        assert !bag.move(p,CURSOR,0,10,0,bag.revision(p));
        assert bag.move(p,CURSOR,0,10,2,bag.revision(p));
        assert bag.get(p,0).count()==64 && bag.get(p,CURSOR)==null;
        for(int i=2;i<=4;i++) assert bag.issue(p,i,List.of(unit,unit),-1)==Result.QUEUED;
        assert bag.issue(p,5,gift,-1)==Result.NOTICE_REQUIRED && bag.oldest(p)==2;
        assert bag.issue(p,5,gift,2)==Result.QUEUED && bag.oldest(p)==3;
        assert bag.drop(p,1,3).isPresent() && bag.get(p,1)==null && bag.oldest(p)==3;
        assert bag.drop(p,2,3).isPresent() && bag.get(p,1).equals(unit) && bag.oldest(p)==4;
        assert bag.issue(p,6,List.of(unit,unit,unit,unit),-1)==Result.REJECTED;
        assert bag.leave(p);
    }

    public static void main(String[] args) throws Exception {
        if (!MatchFoundationCheck.class.desiredAssertionStatus()) throw new AssertionError("需要 -ea");
        for (int n=1;n<=16;n++) {
            var seats=new ArrayList<Pos>();
            for(int i=0;i<n;i++) {
                double angle=2*Math.PI*i/n;
                seats.add(new Pos((int)Math.round(25*Math.cos(angle)),0,(int)Math.round(25*Math.sin(angle))));
            }
            checkPlan(n,25,9,seats);
        }
        reject(17,Collections.nCopies(17,new Pos(8,0,0)));
        reject(2,List.of(new Pos(8,0,0),new Pos(8,0,1)));
        reject(1,List.of(new Pos(Integer.MIN_VALUE,0,0)));
        if(args.length>0) {
            int n=0;
            for(String line:Files.readAllLines(Path.of(args[0]))) {
                var ints=Arrays.stream(line.trim().split(" +")).mapToInt(Integer::parseInt).toArray();
                var seats=new ArrayList<Pos>();
                for(int i=2;i<ints.length;i+=2) seats.add(new Pos(ints[i],0,ints[i+1]));
                checkPlan(++n,ints[0],ints[1],seats);
            }
            assert n==16;
        }
        inventory();
        rewards();
        System.out.println("OFFLINE geometry + storage passed");
    }
}
