package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.BiPredicate;
import static io.github.jiaotianjian67.smallgame.TransferAim.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Room-local left click. A holder can only transfer, ordinary PvP bypasses this handler. */
final class Contact {
    private final Map<UUID,Long> attempts=new HashMap<>();
    private final Map<UUID,Long> nextPush=new HashMap<>();
    private final Set<Pair> overlap=new HashSet<>();

    private final Deque<Frame> history=new ArrayDeque<>();
    private final Map<UUID,Long> muted=new HashMap<>();
    private final Map<UUID,Long> pending=new LinkedHashMap<>();
    private final Map<UUID,Notice> notices=new HashMap<>();
    private final Map<String,Integer> counts=new TreeMap<>();
    private record Notice(String text,long end){}

    private void count(String key){counts.merge(key,1,Integer::sum);}
    void remove(UUID id){
        pending.remove(id);
        muted.remove(id);
        attempts.remove(id);
        nextPush.remove(id);
        notices.remove(id);
        overlap.removeIf(pair->pair.a.equals(id)||pair.b.equals(id));
        // Leave no prior geometry that could refer to a departing player.
        history.clear();
    }
    void close(){
        if(!counts.isEmpty())SmallGame.LOG.info("Transfer totals {}",counts);
        history.clear();
        attempts.clear();nextPush.clear();overlap.clear();recipient=-1;
        muted.clear();
        pending.clear();
        notices.clear();
        counts.clear();
    }
    String notice(UUID id,long tick){
        var n=notices.get(id);
        return n!=null&&tick<n.end?n.text:"";
    }
    private boolean reject(UUID id,long tick,Ownership state,String reason){
        count(reason.split(" ")[0]);
        if(notice(id,tick).isEmpty())notices.put(id,new Notice(reason,tick+state.assist.feedbackTicks()));
        return false;
    }

    void block(UUID id,long tick){
        pending.remove(id);
        muted.put(id,tick+1);
    }
    void swing(UUID id,long tick){
        count("swing");
        if(tick<=muted.getOrDefault(id,Long.MIN_VALUE)||pending.getOrDefault(id,Long.MIN_VALUE)>=tick){
            count("suppressed");return;
        }
        pending.put(id,tick);
    }
    // Compatibility for the existing single-frame offline checks.
    List<UUID> drain(){
        var inputs=List.copyOf(pending.keySet());
        pending.clear();
        return inputs;
    }
    List<UUID> drain(long tick){
        // A delayed swing must not target a different player after a pause or transition.
        var inputs=new ArrayList<UUID>();
        pending.entrySet().removeIf(e->{
            if(e.getValue()==tick)inputs.add(e.getKey());
            return e.getValue()<=tick;
        });
        return inputs;
    }

    private static Frame snapshot(Room r,long tick){
        var bodies=new LinkedHashMap<UUID,Body>();
        var bounds=MatchItems.bounds(r);
        for(var id:r.members.keySet()){
            var p=player(r,id);
            if(eligible(r,p,bounds))bodies.put(id,new Body(p.getId(),p.getEyePosition(),p.getLookAngle(),p.getBoundingBox()));
        }
        return new Frame(tick,r.game.ownership().round(),bodies);
    }

    private int recipient;
    int recipient(){return recipient;}
    private boolean assisted(Room r,ServerPlayer p,int target,long tick,Ownership state){
        var from=p.getUUID();
        var a=state.assist;
        String reason=state.refusal(from,null,tick);
        if(!reason.isEmpty())return reject(from,tick,state,reason);
        var current=snapshot(r,tick);
        var source=current.bodies().get(from);
        if(source==null||!p.connection.hasClientLoaded()||p.containerMenu!=p.inventoryMenu||p.isUsingItem())return false;
        double reach=state.rangeTenths()/10d;
        BiPredicate<Vec3,Vec3> wall=(eye,end)->r.matchLevel.clip(new ClipContext(eye,end,
            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS;
        if(target==-1&&a.angle()==0)return false;
        if(target==-1&&wall.test(source.eye(),source.eye().add(source.look().scale(p.blockInteractionRange()))))
            return reject(from,tick,state,"存在遮挡");
        var hit=aim(current,from,source,target,reach,a,wall);
        boolean rewind=false;
        if(hit==null&&target!=-1){
            var body=current.bodies().values().stream().filter(b->b.entity()==target).findFirst().orElse(null);
            if(body==null||body==source)return reject(from,tick,state,"目标不可接收");
            reason=blocked(current,source,body,closest(body.box(),source.eye()),reach,wall);
            if(!reason.isEmpty())return reject(from,tick,state,reason);
            int window=window(p.connection.latency(),a.rewind());
            for(var frame:history){
                if(frame.round()!=current.round()||tick-frame.tick()>window)break;
                var old=frame.bodies().get(from);
                if(old==null||old.entity()!=source.entity())break;
                hit=aim(frame,from,old,target,reach,a,wall);
                if(hit!=null){rewind=true;break;}
            }
        }
        if(hit==null)return reject(from,tick,state,"未瞄准目标");
        var to=hit.id();
        var other=current.bodies().get(to);
        if(other==null||other.entity()!=target&&target!=-1)return reject(from,tick,state,"目标不可接收");
        reason=state.refusal(from,to,tick);
        if(!reason.isEmpty())return reject(from,tick,state,reason);
        if(!handoff(state,from,to,tick,source.box().intersects(other.box())))return reject(from,tick,state,"请先分开");
        notices.remove(from);
        recipient=other.entity();
        count(rewind?"rewind":hit.kind());
        return true;
    }

    private record Pair(UUID a,UUID b){
        static Pair of(UUID a,UUID b){return a.compareTo(b)<0?new Pair(a,b):new Pair(b,a);}
    }

    boolean first(UUID id,long tick){
        if(attempts.getOrDefault(id,Long.MIN_VALUE)>=tick)return false;
        attempts.put(id,tick);
        return true;
    }

    /** Select the first physical hit, including players who cannot receive a token.
     *  Room membership order breaks equal-distance ties independently of the packet. */
    static final class Ray {
        private final Vec3 eye,end;
        private final double maxSqr;
        private double nearest;
        private int target=-1;

        Ray(Vec3 eye,Vec3 direction,int tenths,double wallSqr){
            this.eye=eye;
            double range=tenths/10.0;
            maxSqr=range*range;
            // AABB.clip excludes the far endpoint. Recheck the precise inclusive limit below.
            end=eye.add(direction.normalize().scale(range+1e-6));
            nearest=wallSqr;
        }
        void consider(int entity,AABB box){
            var hit=MatchItems.contact(box,eye,end);
            if(hit.isEmpty())return;
            double distance=eye.distanceToSqr(hit.get());
            if(distance<=maxSqr+1e-10&&distance<nearest){
                nearest=distance;
                target=entity;
            }
        }
        boolean matches(int id){return target!=-1&&target==id;}
    }

    private static ServerPlayer player(Room r,UUID id){
        return r.matchLevel.getServer().getPlayerList().getPlayer(id);
    }
    private static boolean eligible(Room r,ServerPlayer p,AABB bounds){
        return p!=null&&p.level()==r.matchLevel&&!p.hasDisconnected()&&p.isAlive()&&!p.isSpectator()
            &&MatchItems.present(r,p.getUUID())&&MatchItems.inside(r,bounds,p.position());
    }

    boolean pushReady(UUID id,long tick){
        if(tick<nextPush.getOrDefault(id,Long.MIN_VALUE))return false;
        nextPush.put(id,tick+10);
        return true;
    }
    static Vec3 knockback(Vec3 look){
        return look.horizontal().normalize().scale(.4).add(0,.22,0);
    }
    // true means a successful transfer, the only action that updates token displays.
    boolean attack(Room r,ServerPlayer p,int targetEntityId,long tick){
        if(r.matchLevel==null||r.game==null||r.opening!=null)return false;
        UUID from=p.getUUID();
        var state=r.game.ownership();
        if(state!=null&&state.assist!=null){
            if(targetEntityId!=-1){
                count("attack");
                block(from,tick);
            }
            if(!MatchItems.present(r,from)||!first(from,tick)){count("duplicate");return false;}
            return assisted(r,p,targetEntityId,tick,state);
        }
        boolean holder=state!=null&&state.holds(from);
        if(!MatchItems.present(r,from)||!first(from,tick))return false;
        if(holder ? !state.transferable(from,tick) : r.pvp()||r.supplies==null)return false;
        int range=holder?state.rangeTenths():30;
        var bounds=MatchItems.bounds(r);
        if(!eligible(r,p,bounds)||!p.connection.hasClientLoaded()
            ||p.containerMenu!=p.inventoryMenu||targetEntityId==p.getId())return false;
        Vec3 eye=p.getEyePosition(),look=p.getLookAngle();
        var wall=r.matchLevel.clip(new ClipContext(eye,eye.add(look.scale(range/10.0)),
            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        var ray=new Ray(eye,look,range,wall.getType()==HitResult.Type.MISS?
            Double.POSITIVE_INFINITY:eye.distanceToSqr(wall.getLocation()));
        ServerPlayer target=null;
        for(var id:r.members.keySet()){
            if(from.equals(id))continue;
            var candidate=player(r,id);
            if(!eligible(r,candidate,bounds))continue;
            ray.consider(candidate.getId(),candidate.getBoundingBox());
            if(candidate.getId()==targetEntityId)target=candidate;
        }
        if(target==null||!ray.matches(targetEntityId))return false;
        if(holder)return handoff(state,from,target.getUUID(),tick,
            p.getBoundingBox().intersects(target.getBoundingBox()));
        if(target.connection.hasClientLoaded()&&pushReady(from,tick)
            &&r.supplies.attack(p,target,tick)){
            target.push(knockback(look));
            target.hurtMarked=true;
        }
        return false;
    }

    boolean handoff(Ownership state,UUID from,UUID to,long tick,boolean touching){
        if(state.assist!=null&&!state.assist.overlapLock())return state.transfer(from,to,tick);
        var pair=Pair.of(from,to);
        if(!touching)overlap.remove(pair);
        if(overlap.contains(pair)||!state.transfer(from,to,tick))return false;
        if(touching)overlap.add(pair);
        return true;
    }

    void tick(Room r,long tick){
        if(r.finished||r.game==null||r.game.done()||r.matchLevel==null){
            overlap.clear();
            attempts.clear();
            nextPush.clear();
            return;
        }
        var assist=r.game.ownership().assist;
        if(assist!=null&&assist.rewind()>0){
            history.addFirst(snapshot(r,tick));
            while(history.size()>assist.rewind())history.removeLast();
        }
        if(overlap.isEmpty())return;
        overlap.removeIf(pair->{
            if(!MatchItems.present(r,pair.a)||!MatchItems.present(r,pair.b))return true;
            var a=player(r,pair.a);
            var b=player(r,pair.b);
            return a==null||b==null||!a.getBoundingBox().intersects(b.getBoundingBox());
        });
    }
}
