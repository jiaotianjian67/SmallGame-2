package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** One room, server thread only. Virtual items have no world entity, drops, damage or saved state. */
final class MatchItems {
    private static final int CAP=8;
    private final List<Flight> active=new ArrayList<>(CAP);

    record Flight(UUID owner,Vec3 pos,Vec3 velocity,long born){
        boolean expired(long now){return now-born>=30;}
        Flight step(){return new Flight(owner,pos.add(velocity),velocity.scale(.99).add(0,-.03,0),born);}
    }

    static AABB bounds(int slot,Api.Board board){
        int x=slot*512, radius=board.size()/2;
        int bottom=160-(board.layers()-1)*board.spacing()-2;
        return new AABB(x-radius,bottom,-radius,x+radius+1,166,radius+1);
    }

    static boolean present(Room r,UUID id){
        return !r.finished&&r.game!=null&&!r.game.done()&&r.members.containsKey(id)
            &&!r.offline.containsKey(id)&&!r.benched.contains(id)&&r.game.alive(id);
    }

    private static boolean eligible(Room r,ServerPlayer p,AABB area){
        return p!=null&&p.level()==r.matchLevel&&present(r,p.getUUID())&&!p.hasDisconnected()
            &&p.isAlive()&&!p.isSpectator()&&area.contains(p.position());
    }

    void use(Room r,ServerPlayer p,long now){
        if(r.game==null||active.size()>=CAP||!r.hasItem(p.getUUID()))return;
        AABB area=bounds(r.slot,r.game.board());
        Vec3 eye=p.getEyePosition();
        if(!eligible(r,p,area)||!area.contains(eye))return;
        Vec3 speed=p.getLookAngle().scale(1.3);
        if(!(speed.lengthSqr()>1&&speed.lengthSqr()<2))return;
        if(r.consumeItem(p.getUUID(),now))active.add(new Flight(p.getUUID(),eye,speed,now));
    }

    // The segment ends at the first solid obstacle. A target behind that point is never considered.
    static Optional<Vec3> contact(AABB box,Vec3 from,Vec3 end){
        return box.contains(from)?Optional.of(from):box.clip(from,end);
    }

    void tick(Room r,MinecraftServer server,long now){
        if(active.isEmpty())return;
        if(r.finished||r.game==null||r.game.done()||r.matchLevel==null){clear();return;}
        AABB area=bounds(r.slot,r.game.board());
        var players=new ArrayList<ServerPlayer>();
        for(UUID id:r.members.keySet()){
            var player=server.getPlayerList().getPlayer(id);
            if(eligible(r,player,area))players.add(player);
        }
        for(var it=active.listIterator();it.hasNext();){
            Flight f=it.next();
            ServerPlayer source=server.getPlayerList().getPlayer(f.owner);
            if(f.expired(now)||!players.contains(source)||!area.contains(f.pos)){it.remove();continue;}
            Flight next=f.step();
            boolean leaving=!area.contains(next.pos);
            Vec3 end=leaving?area.clip(next.pos,f.pos).orElse(f.pos):next.pos;
            var block=r.matchLevel.clip(new ClipContext(f.pos,end,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,source));
            boolean stopped=leaving||block.getType()!=HitResult.Type.MISS;
            end=block.getLocation();
            ServerPlayer hit=null;
            double nearest=Double.POSITIVE_INFINITY;
            for(var player:players){
                if(player==source)continue;
                var point=contact(player.getBoundingBox(),f.pos,end);
                if(point.isPresent()&&f.pos.distanceToSqr(point.get())<nearest){
                    hit=player;
                    nearest=f.pos.distanceToSqr(point.get());
                }
            }
            if(hit!=null){
                Vec3 push=f.velocity.horizontal().normalize().scale(.48).add(0,.22,0);
                hit.push(push);
                hit.hurtMarked=true;
                end=f.pos.add(f.velocity.normalize().scale(Math.sqrt(nearest)));
                stopped=true;
            }
            if(stopped||(now-f.born)%2==0){
                for(var p:players)r.matchLevel.sendParticles(p,ParticleTypes.ITEM_SNOWBALL,false,false,
                    end.x,end.y,end.z,stopped?8:3,.055,.055,.055,stopped?.08:.01);
            }
            if(stopped)it.remove();else it.set(next);
        }
    }

    void remove(UUID id){active.removeIf(f->f.owner.equals(id));}
    void clear(){active.clear();}
}
