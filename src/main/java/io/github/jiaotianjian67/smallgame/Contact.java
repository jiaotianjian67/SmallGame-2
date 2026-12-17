package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Room-local left click. A holder can only transfer, ordinary PvP bypasses this handler. */
final class Contact {
    private final Map<UUID,Long> attempts=new HashMap<>();
    private final Map<UUID,Long> nextPush=new HashMap<>();
    private final Set<Pair> overlap=new HashSet<>();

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
        boolean holder=state!=null&&state.holds(from);
        if(!MatchItems.present(r,from)||!first(from,tick))return false;
        if(holder ? !state.transferable(from,tick) : r.pvp()||r.supplies==null)return false;
        int range=holder?state.rangeTenths():30;
        var bounds=MatchItems.bounds(r.slot,r.game.board());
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
        var pair=Pair.of(from,to);
        if(!touching)overlap.remove(pair);
        if(overlap.contains(pair)||!state.transfer(from,to,tick))return false;
        if(touching)overlap.add(pair);
        return true;
    }

    void tick(Room r){
        if(r.finished||r.game==null||r.game.done()||r.matchLevel==null){
            overlap.clear();
            attempts.clear();
            nextPush.clear();
            return;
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
