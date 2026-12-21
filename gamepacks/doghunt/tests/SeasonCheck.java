package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureRound.Request;
import io.github.jiaotianjian67.smallgame.EventScores.Event;

/** Synthetic valid hits and fixed rewards; production arbitration and score ledger. */
final class SeasonCheck {
    enum Mode { CLASSIC, PARTY, TEAM, GOLD, SOLO }
    record Dog(int end, int value, int hits) {}
    static final int END=1800;
    static int games, claims, expired, goals;

    static void tieCadence() {
        for(int interval : List.of(6,7)) {
            var round=new CaptureRound(2,END,6,2);
            int[] wins=new int[2];
            for(int i=0;i<30;i++) {
                round.register(HuntCheck.id(i),1,END);
                var events=round.step(i*interval,Set.of(0,1),
                        List.of(HuntCheck.hit(i%2,i,1),HuntCheck.hit(1-i%2,i,1)),id->true);
                assert events.size()==1;
                wins[events.getFirst().seat()]++;
            }
            System.out.printf("OFFLINE equal distance every %d ticks: %s%n",interval,Arrays.toString(wins));
        }
    }

    static void fullGold() {
        var round=new CaptureRound(16,END,6,2);
        for(int i=0;i<64;i++) round.register(HuntCheck.id(i),1,200+i/4);
        // At tick 200 all 64 slots are still held until step prunes the first four.
        boolean blocked=false;
        try { round.register(HuntCheck.id(64),1,400); }
        catch(IllegalArgumentException expected) { blocked=true; }
        System.out.println("OFFLINE full gold before step blocked="+blocked);
        for(int tick=200;tick<1800;tick++) {
            int base=(tick/200-1)*64 + tick%200*4;
            var stale=List.of(HuntCheck.hit(0,base,1));
            var events=round.step(tick,Set.of(0),tick%200<16?stale:List.of(),
                    id->{throw new AssertionError("expired capture");});
            assert events.isEmpty();
            if(tick%200<16) for(int k=0;k<4;k++) {
                round.register(HuntCheck.id(base+64+k),1,Math.min(END,tick+200));
                goals++;
            }
        }
    }

    static void play(int n,Mode mode) {
        var round=new CaptureRound(n,END,6,2);
        int teams=mode==Mode.TEAM?2:n;
        var score=new EventScores(teams,END);
        var active=new HashSet<Integer>();
        var entrants=new HashSet<Integer>();
        var expected=new int[teams];
        var first=new int[teams];
        for(int i=0;i<n;i++) { active.add(i); entrants.add(i%teams); }
        var live=new LinkedHashMap<UUID,Dog>();
        var progress=new HashMap<UUID,Integer>();
        int serial=0;
        for(int tick=0;tick<END;tick++) {
            var iter=live.entrySet().iterator();
            while(iter.hasNext()) {
                var entry=iter.next();
                if(entry.getValue().end()<=tick) {
                    progress.remove(entry.getKey());
                    iter.remove();
                    expired++;
                }
            }
            var requests=new ArrayList<Request>();
            if(!live.isEmpty() && tick%250>=100) {
                var ids=new ArrayList<>(live.keySet());
                for(int p=0;p<n;p++) {
                    UUID target=ids.get((p/2+tick)%ids.size());
                    for(var button:CaptureRound.Button.values())
                        requests.add(new Request(p,target,button,true,true,1.5));
                }
            }
            var removed=new HashMap<UUID,Dog>();
            var hits=round.step(tick,active,requests,id->{
                Dog dog=live.remove(id);
                if(dog==null) return false;
                removed.put(id,dog);
                return true;
            });
            var batch=new ArrayList<Event>();
            var seen=new HashSet<UUID>();
            for(var hit:hits) {
                assert seen.add(hit.target());
                Dog dog=hit.complete()?removed.remove(hit.target()):live.get(hit.target());
                assert dog!=null && dog.end()>tick;
                int count=progress.merge(hit.target(),1,Integer::sum);
                assert hit.ordinal()==count && hit.complete()==(count==dog.hits());
                if(hit.complete()) progress.remove(hit.target());
                int team=hit.seat()%teams;
                long key=16L*hit.target().getLeastSignificantBits()+count;
                var event=new Event(key,team,dog.value());
                batch.add(event);
                batch.add(event);
                expected[team]+=dog.value();
                first[team]=tick;
                claims++;
            }
            assert removed.isEmpty() && score.step(tick,batch);
            for(int i=0;i<teams;i++) assert score.points(i)==expected[i];
            // Spawn after arbitration, so new targets first accept input on the next tick.
            if(tick<16 || tick%(tick<1500?20:10)==0) {
                for(int k=0;k<4 && live.size()<n*4;k++) {
                    int type=mode==Mode.GOLD?3:serial%(mode==Mode.PARTY?5:4);
                    Dog dog=new Dog(type==3?Math.min(END,tick+200):END,
                        switch(type){case 0->1; case 2->3; case 3->10; default->2;},type==4?5:1);
                    UUID id=HuntCheck.id(serial++);
                    round.register(id,dog.hits(),dog.end());
                    live.put(id,dog);
                }
            }
            assert live.size()<=64;
        }
        var winners=new ArrayList<Integer>();
        int best=Arrays.stream(expected).max().orElseThrow();
        int earliest=END;
        for(int i=0;i<teams;i++) if(expected[i]==best) earliest=Math.min(earliest,first[i]);
        if(teams>1) for(int i=0;i<teams;i++)
            if(expected[i]==best && first[i]==earliest) winners.add(i);
        assert best>0 && score.winners(entrants).equals(winners);
        assert !score.step(END,List.of(new Event(-1,0,10)));
        games++;
    }

    public static void main(String[] args) {
        if(!SeasonCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        tieCadence();
        fullGold();
        for(var mode:Mode.values()) for(int n=1;n<=16;n++) {
            if(mode==Mode.SOLO && n!=1 || mode==Mode.TEAM && n==1) continue;
            play(n,mode);
        }
        assert games==64 && goals==512;
        System.out.printf("OFFLINE games=%d contributions=%d expired=%d gold-refills=%d%n",
                games,claims,expired,goals);
    }
}
