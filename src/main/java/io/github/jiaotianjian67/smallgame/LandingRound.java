package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.LandingArena.Side;

/** One instance per match. Server supplies one authoritative event per seat per tick. */
final class LandingRound {
    SpecialEvents randomEvents;
    record Feet(double x,double y,double z) {
        Feet {
            if(!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))>1024)
                throw new IllegalArgumentException("landing.feet 局部位置无效");
        }
    }
    record Hit(int cell,long distance,Reason error) {}
    enum Reason { SUCCESS, RETRY, CLOSED, OUTSIDE, TIMEOUT, MISSED }
    sealed interface Action permits Turn,Jump,Miss,Sample {}
    record Turn(Side side) implements Action {
        Turn { Objects.requireNonNull(side); }
    }
    record Jump() implements Action {}
    record Miss() implements Action {}
    record Sample(Feet a,Feet b,boolean teleport) implements Action {
        Sample { Objects.requireNonNull(a); Objects.requireNonNull(b); }
    }
    record Input(int seat,int attempt,Action action) {}
    interface Commit {
        // Atomic world update. On failure the adapter must restore the room.
        boolean seal(Set<Integer> cells);
    }
    static final class Player {
        Side side;
        int lives,points,hits,failures,retries,streak,best,highest,jumps;
        int attempt=1,due;
        boolean air;
        Player(int seat,int lives,int due) {
            side=Side.values()[seat%4];
            this.lives=lives;
            this.due=due;
        }
    }
    private static final long UNIT=1_000_000;
    private final int size,height,window,limit;
    final Map<Integer,Integer> owners=new HashMap<>();
    private final int penalty,damage;
    final boolean capture;
    boolean healthMode(){return damage>0;}
    private final boolean keepLifeOnBadLanding,mixedLanding;
    private final Set<Integer> closed=new HashSet<>();
    private final Commit commit;
    private final List<Player> seats=new ArrayList<>();
    final BitSet departed=new BitSet();
    private boolean ended,aborted;
    private List<Integer> winners=List.of();
    private int now;

    // lives=0 means timed score mode. A positive life budget has no match deadline.
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit) {
        this(size,height,players,window,lives,limit,commit,limit>0?1:0);
    }
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit,int penalty) {
        this(size,height,players,window,lives,limit,commit,penalty,false);
    }
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit,int penalty,boolean keepLifeOnBadLanding) {
        this(size,height,players,window,lives,limit,commit,penalty,keepLifeOnBadLanding,false);
    }
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit,int penalty,
                 boolean keepLifeOnBadLanding,boolean mixedLanding) {
        this(size,height,players,window,lives,limit,commit,penalty,keepLifeOnBadLanding,mixedLanding,0,0);
    }
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit,int penalty,
                 boolean keepLifeOnBadLanding,boolean mixedLanding,int health,int damage) {
        this(size,height,players,window,lives,limit,commit,penalty,keepLifeOnBadLanding,mixedLanding,health,damage,false);
    }
    LandingRound(int size,int height,int players,int window,int lives,int limit,Commit commit,int penalty,
                 boolean keepLifeOnBadLanding,boolean mixedLanding,int health,int damage,boolean capture) {
        if(capture&&(lives!=0||penalty!=0||keepLifeOnBadLanding||!mixedLanding||health!=0))
            throw new IllegalArgumentException("覆盖参数冲突");
        this.capture=capture;
        if(health<0||health>100||damage<0||damage>health||health>0&&(lives!=0||keepLifeOnBadLanding||damage==0))
            throw new IllegalArgumentException("虚拟血量或扣血无效");
        this.damage=damage;
        this.mixedLanding=mixedLanding;
        this.keepLifeOnBadLanding=keepLifeOnBadLanding;
        if(penalty<0||penalty>100)throw new IllegalArgumentException("landing.penalty 范围 0–100");
        this.penalty=penalty;
        if(size<3 || size>15 || size%2==0 || height<30 || height>50 || players<1 || players>32
                || window<20 || window>600 || lives<0 || lives>16
                || (lives==0 ? limit<20 || limit>72000 : limit!=0))
            throw new IllegalArgumentException("rules.landing 场地、人数、时钟或次数非法");
        this.size=size;
        this.height=height;
        this.window=window;
        this.limit=limit;
        this.commit=Objects.requireNonNull(commit);
        for(int i=0;i<players;i++) seats.add(new Player(i,health>0?health:lives==0?-1:lives,window));
    }
    Player player(int id){return seats.get(id);}
    int remaining(){return size*size-closed.size();}
    int duration(){return limit;}
    boolean ended(){return ended;}
    boolean aborted(){return aborted;}
    List<Integer> winners(){return winners;}
    Hit crossing(Sample sample) {
        Feet a=sample.a,b=sample.b;
        if(sample.teleport || a.y<=0 || b.y>0) return null;
        double t=a.y/(a.y-b.y);
        long x=Math.round((a.x+(b.x-a.x)*t)*UNIT), z=Math.round((a.z+(b.z-a.z)*t)*UNIT);
        long half=300000;
        if(mixedLanding){
            boolean outside=x<0||z<0||x>=size*UNIT||z>=size*UNIT;
            if(!outside){
                int cell=(int)(x/UNIT+z/UNIT*size);
                if(capture||!closed.contains(cell)){
                    long dx=x%UNIT-UNIT/2,dz=z%UNIT-UNIT/2;
                    return new Hit(cell,dx*dx+dz*dz,null);
                }
            }
            if(capture)return new Hit(-1,0,Reason.OUTSIDE);
            // Half-open fixed point bounds. A tangent edge covers no water.
            if(x>-half&&z>-half&&x<size*UNIT+half&&z<size*UNIT+half){
                for(long i=Math.max(0,x-half)/UNIT;i<=Math.min(size-1,(x+half-1)/UNIT);i++)
                    for(long j=Math.max(0,z-half)/UNIT;j<=Math.min(size-1,(z+half-1)/UNIT);j++)
                        if(!closed.contains((int)(i+j*size)))return new Hit(-1,0,Reason.RETRY);
            }
            return new Hit(-1,0,outside?Reason.OUTSIDE:Reason.CLOSED);
        }
        if(x<half || z<half || x>size*UNIT-half || z>size*UNIT-half)
            return new Hit(-1,0,Reason.OUTSIDE);
        for(long i=(x-half)/UNIT;i<=(x+half-1)/UNIT;i++)
            for(long j=(z-half)/UNIT;j<=(z+half-1)/UNIT;j++)
                if(closed.contains((int)(i+j*size))) return new Hit(-1,0,Reason.CLOSED);
        long dx=x%UNIT-UNIT/2,dz=z%UNIT-UNIT/2;
        return new Hit((int)(x/UNIT+z/UNIT*size),dx*dx+dz*dz,null);
    }

    Map<Integer,Reason> step(int tick,List<Input> inputs) {
        if(ended || tick<=now) return Map.of();
        if(tick!=now+1 || inputs.size()>32) throw new IllegalArgumentException("landing.tick 须连续且最多 32 个输入");
        var actions=new TreeMap<Integer,Action>();
        for(Input in:inputs) {
            if(in.seat<0 || in.seat>=seats.size()) continue;
            Player p=player(in.seat);
            if(departed.get(in.seat)||p.lives==0 || p.attempt!=in.attempt) continue;
            if(p.air ? in.action instanceof Miss || in.action instanceof Sample :
                    in.action instanceof Turn || in.action instanceof Jump) actions.putIfAbsent(in.seat,in.action);
        }
        var results=new TreeMap<Integer,Reason>();
        var valid=new HashMap<Integer,Hit>();
        var nearest=new TreeMap<Integer,Long>();
        for(int id=0;id<seats.size();id++) {
            Player p=player(id);
            if(departed.get(id)||p.lives==0) continue;
            Action event=actions.get(id);
            if(event instanceof Sample sample) {
                Hit h=crossing(sample);
                if(h==null) continue;
                if(h.error!=null) results.put(id,h.error);
                else {
                    valid.put(id,h);
                    nearest.merge(h.cell,h.distance,Math::min);
                }
            } else if(event instanceof Miss) results.put(id,Reason.MISSED);
            else if(!p.air && !(event instanceof Jump) && tick>=p.due) results.put(id,Reason.TIMEOUT);
        }
        valid.forEach((id,h)->results.put(id,h.distance==nearest.get(h.cell)?Reason.SUCCESS:Reason.RETRY));
        if(capture){
            // Resolve against the pre-tick owners, committing only actual colour changes.
            var unique=new HashMap<Integer,Integer>();
            valid.forEach((id,h)->{
                if(results.get(id)==Reason.SUCCESS)unique.merge(h.cell,id,(a,b)->-1);
            });
            valid.forEach((id,h)->{
                if(unique.get(h.cell).intValue()!=id||id.equals(owners.get(h.cell)))results.put(id,Reason.RETRY);
            });
            nearest.keySet().removeIf(cell->unique.get(cell)<0||unique.get(cell).equals(owners.get(cell)));
        }
        if(!nearest.isEmpty()) {
            try {
                if(!commit.seal(Set.copyOf(nearest.keySet()))) {
                    ended=aborted=true;
                    return Map.of();
                }
            } catch(RuntimeException e) { ended=aborted=true; throw e; }
            closed.addAll(nearest.keySet());
            valid.forEach((id,h)->{
                if(results.get(id)!=Reason.SUCCESS)return;
                if(capture){
                    Integer old=owners.put(h.cell,id);
                    if(old!=null)player(old).points--;
                }else owners.merge(h.cell,id,Math::min);
            });
        }
        now=tick;
        actions.forEach((id,event)->{
            Player p=player(id);
            if(event instanceof Turn turn) p.side=turn.side;
            if(event instanceof Jump) { p.air=true; p.jumps++; }
        });
        results.forEach((id,reason)->{
            Player p=player(id);
            if(reason==Reason.SUCCESS) {
                p.hits++;
                p.points+=!capture&&randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.DOUBLE)?2:1;
                p.best=Math.max(p.best,++p.streak);
                p.highest=height;
            } else if(reason==Reason.RETRY||randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.RETRY)) p.retries++;
            else {
                p.failures++;
                p.streak=0;
                boolean badLanding=reason==Reason.CLOSED||reason==Reason.OUTSIDE;
                int loss=capture?0:badLanding?penalty:limit>0?1:0;
                p.points=Math.max(0,p.points-loss);
                if(badLanding&&healthMode())p.lives=Math.max(0,p.lives-damage);
                if(limit==0&&!(badLanding&&keepLifeOnBadLanding))p.lives--;
            }
            p.air=false;
            p.attempt++;
            p.due=now+window;
        });
        var live=new ArrayList<Integer>();
        for(int i=0;i<seats.size();i++) if(!departed.get(i)&&player(i).lives!=0) live.add(i);
        ended=live.isEmpty()||(!capture&&remaining()==0) || (limit>0 ? now>=limit : live.isEmpty() || live.size()==1 && seats.size()>1);
        if(ended && seats.size()>1 && departed.cardinality()<seats.size() && (!healthMode()||!live.isEmpty())) {
            if(live.isEmpty()) for(int i=0;i<seats.size();i++) if(!departed.get(i))live.add(i);
            var points=Comparator.<Integer>comparingInt(id->player(id).points);
            var rank=healthMode()?points:points.thenComparingInt(id->player(id).lives);
            int best=Collections.max(live,rank);
            winners=live.stream().filter(id->rank.compare(id,best)==0).toList();
        }
        return Map.copyOf(results);
    }
}
