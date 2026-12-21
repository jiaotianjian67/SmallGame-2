package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureRound.Spawn;
import io.github.jiaotianjian67.smallgame.CaptureRound.Request;
import static io.github.jiaotianjian67.smallgame.CaptureRound.Button.*;

final class RefillCheck {
    static final Spawn GOLD=new Spawn(TownCheck.point(0),"黄金 NChacker",false,200,1);
    static final class Field implements CaptureRound.World {
        final Map<UUID,Integer> live=new LinkedHashMap<>();
        int created, removed, expired, now=-1;
        boolean duplicate;
        public void begin(int tick) {
            assert tick>now;
            now=tick;
            int before=live.size();
            live.values().removeIf(end->end<=tick);
            expired+=before-live.size();
        }
        public boolean present(UUID key) { return live.containsKey(key); }
        public boolean remove(UUID key) {
            if(live.remove(key)==null) return false;
            removed++;
            return true;
        }
        public UUID spawn(Spawn request,int expiry) {
            assert live.size()<64 && expiry==Math.min(1800,now+200);
            UUID id=HuntCheck.id(duplicate ? 0 : created++);
            live.put(id,expiry);
            return id;
        }
    }

    static void refills() {
        var field=new Field();
        var r=new CaptureRound(16,1800,6,2);
        var seats=Set.of(0);
        for(int t=0;t<=1800;t++) {
            var batch=new ArrayList<Spawn>();
            if(t%200<16) for(int i=0;i<4;i++)
                batch.add(new Spawn(TownCheck.point(4*(t%200)+i),GOLD.name(),false,200,1));
            var hits=new ArrayList<Request>();
            if(t>=200 && !batch.isEmpty()) hits.add(HuntCheck.hit(0,(t/200-1)*64+t%200*4,1));
            assert r.advance(t,seats,hits,field,batch).isEmpty();
            int expected=t==1800 ? 0 : Math.min(64,4*(t+1));
            assert r.count()==expected && field.live.size()==expected;
        }
        assert field.created==576 && field.expired==576 && field.removed==0;
    }

    static void rollback() {
        var field=new Field();
        var r=new CaptureRound(1,1800,6,2);
        var one=List.of(GOLD);
        r.advance(0,Set.of(0),List.of(),field,one);
        field.duplicate=true;
        try {
            r.advance(1,Set.of(0),List.of(),field,one);
            throw new AssertionError("duplicate ID");
        } catch(IllegalArgumentException expected) {
            assert r.count()==0 && field.live.isEmpty() && field.removed==1;
        }
        field.duplicate=false;
        r.advance(2,Set.of(0),List.of(),field,one);
        assert r.count()==1;
        assert r.advance(3,Set.of(0),List.of(HuntCheck.hit(0,1,2)),field,one).size()==1;
        assert r.count()==1 && field.live.keySet().equals(Set.of(HuntCheck.id(2)));
    }

    static void contest(int n,int interval) {
        var r=new CaptureRound(n,1800,6,2);
        var seats=new HashSet<Integer>();
        for(int p=0;p<n;p++) seats.add(p);
        var wins=new int[n];
        var world=new Field();
        r.advance(0,seats,List.of(),world,List.of(GOLD));
        var rng=new Random(n*interval);
        for(int i=0;i<15*n;i++) {
            var inputs=new ArrayList<Request>();
            for(int p:seats) for(var button:List.of(ATTACK,INTERACT,INTERACT_AT))
                inputs.add(new Request(p,HuntCheck.id(i),button,true,true,2));
            Collections.shuffle(inputs,rng);
            var events=r.advance(1+i*interval,seats,inputs,world,List.of(GOLD));
            assert events.size()==1 && events.getFirst().seat()==i%n;
            wins[events.getFirst().seat()]++;
        }
        for(int count:wins) assert count==15;
    }

    public static void main(String[] args) {
        if(!RefillCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        refills();
        rollback();
        for(int n=2;n<=16;n++) for(int interval:List.of(6,7)) contest(n,interval);
        System.out.println("OFFLINE advance: 512 refills, expiry, rollback, 4050 contests PASS");
    }
}
