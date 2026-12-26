package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.*;
import static io.github.jiaotianjian67.smallgame.RetainedPool.Kind;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** One room, server thread only. Virtual items have no world entity, drops, damage or saved state. */
final class MatchItems {
    private static final int CAP=8;
    private final List<Flight> active=new ArrayList<>(CAP);
    private final Set<UUID> jumped=new HashSet<>();

    interface Projection {
        void move(Room room,Vec3 point);
        void impact(Vec3 point,boolean player);
        void detach(UUID id);
        void clear();
    }
    record Flight(UUID owner,Vec3 pos,Vec3 velocity,long born,Projection display,boolean impact,Kind kind){
        Flight(UUID owner,Vec3 pos,Vec3 velocity,long born,Projection display,boolean impact){
            this(owner,pos,velocity,born,display,impact,Kind.knockback_snowball);
        }
        Flight(UUID owner,Vec3 pos,Vec3 velocity,long born,Projection display){this(owner,pos,velocity,born,display,false);}
        Flight(UUID owner,Vec3 pos,Vec3 velocity,long born){this(owner,pos,velocity,born,null);}
        void clear(){if(display!=null)display.clear();}
        void finish(Vec3 end,boolean player,boolean block){
            if(display==null)return;
            if(player||block)display.impact(end,player);
            display.clear();
        }
        boolean expired(long now){return now-born>=30;}
        Flight step(){return new Flight(owner,pos.add(velocity),velocity.scale(.99).add(0,-.03,0),born,display,impact,kind);}
    }

    static AABB bounds(Room room){
        if(room.copy!=null){
            var bounds=room.copy.blocks().bounds;
            var origin=room.mapOrigin();
            var min=origin.offset(bounds.low());var max=origin.offset(bounds.high());
            return new AABB(min.getX(),min.getY()-2,min.getZ(),max.getX()+1,max.getY()+10,max.getZ()+1);
        }
        return bounds(room.slot,room.game.board()).move(room.shiftX,0,room.shiftZ);
    }
    static AABB bounds(int slot,Api.Board board){
        int x=slot*512, radius=board.size()/2+board.outerMargin();
        if(board.islandBoundary()>0){
            int r=board.islandBoundary();
            return new AABB(x-r,board.pillars()?135:136,-r,x+r+1,board.pillars()?323:200,r+1);
        }
        int bottom=160-(board.layers()-1)*board.spacing()-2;
        return new AABB(x-radius,bottom,-radius,x+radius+1,board.underlay().equals("minecraft:snow_block")?174:166,radius+1);
    }

    static boolean present(Room r,UUID id){
        return !r.finished&&!r.building&&r.game!=null&&!r.game.done()&&r.members.containsKey(id)
            &&!r.offline.containsKey(id)&&!r.spectators.containsKey(id)&&r.game.alive(id);
    }

    private static boolean eligible(Room r,ServerPlayer p,AABB area){
        return p!=null&&p.level()==r.matchLevel&&present(r,p.getUUID())&&!p.hasDisconnected()
            &&p.isAlive()&&!p.isSpectator()&&inside(r,area,p.position());
    }

    static boolean inside(Room r,AABB area,Vec3 point){
        if(r.copy!=null)return area.contains(point)&&r.copy.allowsFoot(net.minecraft.core.BlockPos.containing(point).below().subtract(r.mapOrigin()));
        return area.contains(point)&&ArenaGeometry.inside(r.game.board(),point.x-r.centerX(),point.z-r.shiftZ);
    }

    static Vec3 clipExit(Room r,AABB area,Vec3 from,Vec3 to){
        // Both supported shapes are convex. Keep the last valid point to within 0.002 blocks.
        for(int i=0;i<10;i++){
            Vec3 mid=from.lerp(to,.5);
            if(inside(r,area,mid))from=mid;else to=mid;
        }
        return from;
    }

    private boolean supported(ServerPlayer p){
        return !p.level().noCollision(p,p.getBoundingBox().move(0,-.01,0));
    }

    static final double FEATHER_SPEED=.776125;
    boolean jump(Room r,UUID id,long now,boolean airborne){
        if(!airborne||jumped.contains(id)||!r.item(id).equals("double_jump_feather")||!r.consumeItem(id,now))return false;
        jumped.add(id);
        return true;
    }
    void landed(UUID id){jumped.remove(id);}

    private static final Identifier SPEED=Identifier.parse("smallgame:pool_speed");
    private static final Identifier FALL=Identifier.parse("smallgame:pool_fall");
    private final Map<UUID,ServerPlayer> modified=new HashMap<>();
    static void modifier(AttributeInstance attr,Identifier id,double amount){
        if(attr==null)return;
        var prev=attr.getModifier(id);
        if(prev==null?amount==0:prev.amount()==amount)return;
        attr.removeModifier(id);
        if(amount!=0)attr.addTransientModifier(new AttributeModifier(id,amount,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private void reset(UUID id){
        var p=modified.remove(id);
        if(p!=null){
            modifier(p.getAttribute(Attributes.MOVEMENT_SPEED),SPEED,0);
            modifier(p.getAttribute(Attributes.GRAVITY),FALL,0);
        }
    }
    private void effects(Room r,MinecraftServer server,long now){
        for(var id:List.copyOf(modified.keySet()))if(!present(r,id))reset(id);
        r.game.retained.bags.forEach((id,b)->{
            if(!present(r,id))return;
            var p=server.getPlayerList().getPlayer(id);
            if(p==null)return;
            double speed=now<b.slow?-.4:now<b.fast?.4:0;
            double gravity=now<b.fall&&p.getKnownMovement().y<=0?-.875:0;
            if(speed==0&&gravity==0){reset(id);return;}
            modified.put(id,p);
            modifier(p.getAttribute(Attributes.MOVEMENT_SPEED),SPEED,speed);
            modifier(p.getAttribute(Attributes.GRAVITY),FALL,gravity);
        });
    }
    private boolean retained(Room r,ServerPlayer p,int slot,long now){
        var id=p.getUUID();
        var b=r.game.retained.bags.get(id);
        if(b==null||b.used>=now||now<r.start||b.slots[slot]==null)return false;
        var k=b.slots[slot];
        switch(k){
            case double_jump_feather -> {
                if(p.onGround()||supported(p)||!jumped.add(id))return false;
                var v=p.getKnownMovement();
                p.setDeltaMovement(v.x,FEATHER_SPEED,v.z);
                p.hurtMarked=true;
            }
            case repair_block -> {
                int y=(int)Math.floor(p.getY()-160+.01)-1;
                if(!r.game.patch(new Api.Pos(p.getBlockX()-r.centerX(),y,p.getBlockZ()-r.shiftZ),false))return false;
            }
            case wind_charge,blast_charge,freeze_snowball,knockback_snowball -> {
                var eye=p.getEyePosition();
                if(!inside(r,bounds(r),eye)||active.size()>=16||active.stream().anyMatch(f->f.owner.equals(id)))return false;
                active.add(new Flight(id,eye,p.getLookAngle().scale(1.3),now,new FlightDisplay(r,eye,k.icon()),false,k));
            }
            case shield -> {if(now<b.guard)return false;}
            case speed_sugar -> {if(now<b.fast)return false;}
            case slow_fall_membrane -> {if(now<b.fall)return false;}
            case ghost_boots -> {if(now<b.ghost)return false;}
        }
        b.spend(slot,now);
        return true;
    }

    boolean use(Room r,ServerPlayer p,long now){
        UUID id=p.getUUID();
        int slot=p.getInventory().getSelectedSlot();
        if(slot<0||slot>=8||r.game.retained==null&&!r.hasItem(id))return false;
        AABB area=bounds(r);
        if(!eligible(r,p,area))return false;
        if(r.game.retained!=null)return retained(r,p,slot,now);
        if(r.item(id).equals("double_jump_feather")){
            if(!jump(r,id,now,!p.onGround()&&!supported(p)))return false;
            var motion=p.getKnownMovement();
            p.setDeltaMovement(motion.x,FEATHER_SPEED,motion.z);
            p.hurtMarked=true;
            return true;
        }
        Vec3 eye=p.getEyePosition();
        if(!inside(r,area,eye))return false;
        Vec3 speed=p.getLookAngle().scale(1.3);
        return speed.lengthSqr()>1&&speed.lengthSqr()<2&&launch(r,id,slot,now,eye,speed);
    }

    boolean swap(Room r,ServerPlayer p,long now){
        var pool=r.game.pickups;
        var id=p.getUUID();
        if(pool==null||now<r.start||!eligible(r,p,bounds(r)))return false;
        switch(pool.item(id)){
            case "guard" -> {if(pool.scale(id,now)<1)return false;}
            case "double_jump" -> {
                if(p.onGround()||supported(p)||!jumped.add(id))return false;
                var v=p.getKnownMovement();
                p.setDeltaMovement(v.x,FEATHER_SPEED,v.z);
                p.hurtMarked=true;
            }
            case "impact" -> {
                var eye=p.getEyePosition();
                if(!inside(r,bounds(r),eye)||active.size()>=32
                    ||active.stream().filter(f->f.owner.equals(id)).count()>=2)return false;
                active.add(new Flight(id,eye,p.getLookAngle().scale(1.3),now,new FlightDisplay(r,eye),true));
            }
            default -> {return false;}
        }
        pool.use(id,now);
        return true;
    }

    boolean launch(Room r,UUID id,int slot,long now,Vec3 eye,Vec3 speed){
        if(slot<0||slot>=8||!present(r,id)||now<r.start)return false;
        var belt=r.belt(id);
        if(belt!=null){
            // Per-owner shares reserve two flights for each of up to sixteen players.
            if(active.size()>=32)return false;
            int owned=0;
            for(var shot:active)if(shot.owner.equals(id)&&++owned>=2)return false;
            if(!belt.consume(slot,now))return false;
        }else{
            if(r.pack.max()>8||r.members.size()>8){
                if(active.size()>=16)return false;
                for(var shot:active)if(shot.owner.equals(id))return false;
            }else if(active.size()>=CAP)return false;
            if(!r.item(id).equals("knockback_snowball")||!r.consumeItem(id,now))return false;
        }
        active.add(new Flight(id,eye,speed,now,r.matchLevel==null?null:new FlightDisplay(r,eye)));
        return true;
    }
    // The segment ends at the first solid obstacle. A target behind that point is never considered.
    static Optional<Vec3> contact(AABB box,Vec3 from,Vec3 end){
        return box.contains(from)?Optional.of(from):box.clip(from,end);
    }

    static Vec3 impulse(Vec3 velocity){
        return velocity.horizontal().normalize().scale(1.44).add(0,.22,0);
    }

    // Vanilla projectile knockback uses the inverse horizontal flight vector as the source.
    static float hurtYaw(Vec3 velocity,float facing){
        if(velocity.horizontalDistanceSqr()<1e-12)return 0;
        return (float)(Math.toDegrees(Math.atan2(-velocity.z,-velocity.x))-facing);
    }

    private static void animateHit(Room room,ServerPlayer hit,Vec3 velocity){
        var packet=new ClientboundHurtAnimationPacket(hit.getId(),hurtYaw(velocity,hit.getYRot()));
        hit.connection.send(packet);
        for(var viewer:PlayerLookup.tracking(hit)){
            UUID id=viewer.getUUID();
            if(viewer!=hit && room.members.containsKey(id) && !room.offline.containsKey(id)
                && viewer.level()==room.matchLevel && !viewer.hasDisconnected())
                viewer.connection.send(packet);
        }
    }

    void tick(Room r,MinecraftServer server,long now){
        if(r.game!=null&&r.game.retained!=null&&!r.finished&&!r.game.done())effects(r,server,now);
        if(active.isEmpty()&&jumped.isEmpty())return;
        if(r.finished||r.game==null||r.game.done()||r.matchLevel==null){clear();return;}
        AABB area=bounds(r);
        for(UUID id:List.copyOf(jumped)){
            var p=server.getPlayerList().getPlayer(id);
            if(!r.game.alive(id)||!r.members.containsKey(id)||
                eligible(r,p,area)&&p.onGround()&&supported(p))landed(id);
        }
        if(active.isEmpty())return;
        var players=new ArrayList<ServerPlayer>();
        for(UUID id:r.members.keySet()){
            var player=server.getPlayerList().getPlayer(id);
            if(eligible(r,player,area))players.add(player);
        }
        // Limit trail fanout; rotate the visual budget without skipping any collision checks.
        int skip=active.size()>8?(int)((now/2*8)%active.size()):0;
        int index=0, total=active.size();
        for(var it=active.listIterator();it.hasNext();){
            int ordinal=index++;
            Flight f=it.next();
            ServerPlayer source=server.getPlayerList().getPlayer(f.owner);
            if(f.expired(now)||!players.contains(source)||!inside(r,area,f.pos)){f.clear();it.remove();continue;}
            Flight next=f.step();
            boolean leaving=!inside(r,area,next.pos);
            Vec3 end=leaving?clipExit(r,area,f.pos,next.pos):next.pos;
            var block=r.matchLevel.clip(new ClipContext(f.pos,end,
                r.hasLoadout()?ClipContext.Block.OUTLINE:ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,source));
            boolean stopped=leaving||block.getType()!=HitResult.Type.MISS;
            end=block.getLocation();
            if(f.kind==Kind.wind_charge){
                if(stopped){
                    if(block.getType()==HitResult.Type.BLOCK){
                        var face=new Vec3(block.getDirection().getStepX(),block.getDirection().getStepY(),block.getDirection().getStepZ());
                        var to=end.add(face.scale(.33));
                        if(face.y<0)to=to.add(0,-source.getBbHeight(),0);
                        if(inside(r,area,to)&&r.matchLevel.noCollision(source,source.getBoundingBox().move(to.subtract(source.position())))){
                            source.connection.teleport(to.x,to.y,to.z,source.getYRot(),source.getXRot());
                            source.resetFallDistance();
                        }
                    }
                    f.clear();it.remove();
                }else{if(f.display!=null)f.display.move(r,next.pos);it.set(next);}
                continue;
            }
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
                if(SmallGame.friendly(r,source,hit)){f.clear();it.remove();continue;}
                double shield=r.game.pickups==null?1:r.game.pickups.scale(hit.getUUID(),now);
                var bag=r.game.retained==null?null:r.game.retained.bags.get(hit.getUUID());
                if(f.kind==Kind.freeze_snowball){
                    if(bag!=null)bag.slow=now+60;
                }else if(f.kind!=Kind.blast_charge&&(bag==null||now>=bag.guard)){
                    hit.push(impulse(f.velocity).scale((f.impact?1.5:1)*shield*(r.game.cover()!=null?.8:1)));
                    hit.hurtMarked=true;
                    animateHit(r,hit,f.velocity);
                    Feel.personal(source,Feel.Event.HIT,"§a✓ 命中");
                }
                end=f.pos.add(f.velocity.normalize().scale(Math.sqrt(nearest)));
                stopped=true;
            }
            if(f.kind==Kind.blast_charge&&(hit!=null||block.getType()==HitResult.Type.BLOCK)){
                var at=hit==null?block.getBlockPos():hit.blockPosition().below();
                var tile=new Api.Pos(at.getX()-r.centerX(),at.getY()-160,at.getZ()-r.shiftZ);
                if(!r.game.solid(tile))tile=new Api.Pos(tile.x(),tile.y()+1,tile.z());
                if(r.game.solid(tile))r.game.patch(tile,true);
            }
            if(hit==null&&block.getType()==HitResult.Type.BLOCK&&r.game.cover()!=null&&r.game.cover().hasIce()){
                var b=block.getBlockPos();
                var p=new Api.Pos(b.getX()-r.slot*512,0,b.getZ());
                if(r.game.cover().frozen(p,b.getY()-160))SmallGame.live.shatter(r,p);
            }
            if((stopped||(now-f.born)%2==0) && (ordinal+total-skip)%total<8){
                for(var p:players)r.matchLevel.sendParticles(p,ParticleTypes.ITEM_SNOWBALL,false,false,
                    end.x,end.y,end.z,stopped?8:3,.055,.055,.055,stopped?.08:.01);
            }
            if(stopped){
                f.finish(end,hit!=null,block.getType()==HitResult.Type.BLOCK);
                it.remove();
            }else{
                if(f.display!=null)f.display.move(r,next.pos);
                it.set(next);
            }
        }
    }

    void remove(UUID id){
        reset(id);
        active.removeIf(f->{
            if(f.owner.equals(id)){f.clear();return true;}
            if(f.display!=null)f.display.detach(id);
            return false;
        });
    }
    void clear(){List.copyOf(modified.keySet()).forEach(this::reset);active.forEach(Flight::clear);active.clear();jumped.clear();}
}
