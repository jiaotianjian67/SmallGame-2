package io.github.jiaotianjian67.smallgame;

import java.util.Set;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** One viewer, one room. The empty display is sent only to the viewer and never added to a level. */
final class SpectatorView {
    static final int DURATION=60;
    static final int SETTLEMENT=15*20;

    record Shot(Vec3 eye,float yaw,float pitch){}
    private final long release;
    private final Shot shot;
    private int camera;
    private java.util.UUID following,focus;
    private int angle;
    private boolean autoFocus;
    static <T> T nearest(Iterable<T> ids,Vec3 origin,java.util.function.Function<T,Vec3> position){
        T result=null;
        double best=Double.POSITIVE_INFINITY;
        for(T id:ids){
            var at=position.apply(id);
            if(at==null)continue;
            double distance=origin.distanceToSqr(at);
            if(distance<best){result=id;best=distance;}
        }
        return result;
    }
    private void reacquire(ServerPlayer p,Room r){
        focus=nearest(r.members.keySet(),p.position(),id->eligible(r,id)?r.matchLevel.getPlayerByUUID(id).position():null);
        if(focus!=null)track(p,r);
        else if(p.getEyePosition().distanceToSqr(shot.eye)>.01)move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
    }

    static <T> T nextFocus(java.util.List<T> targets,T current,boolean free){
        if(targets.isEmpty())return null;
        int next=current==null?0:targets.indexOf(current)+1;
        if(next==targets.size()&&free)return null;
        return targets.get(next%targets.size());
    }
    private static boolean eligible(Room r,java.util.UUID id){
        if(!MatchItems.present(r,id)||!(r.matchLevel.getPlayerByUUID(id) instanceof ServerPlayer q)
                ||q.hasDisconnected()||q.level()!=r.matchLevel)return false;
        return r.search==null||r.search.round.seeking(r.search.match.index(id));
    }
    void rotate(ServerPlayer p,Room r){
        Social.require(r.observerBar(p.getUUID())&&p.level()==r.matchLevel,"当前不能切换视角");
        autoFocus=false;
        detach(p);
        if(p.getCamera()!=p)p.setCamera(p);
        if(r.returnAt!=0){
            angle=(angle+1)%4;
            move(p,r,p.position(),shot.yaw+angle*90,shot.pitch);
            return;
        }
        var targets=r.members.keySet().stream().filter(id->eligible(r,id)).toList();
        focus=nextFocus(targets,focus,r.search==null);
        if(focus==null){
            move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
        }else track(p,r);
        p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(focus==null?"自由旁观":"旁观 · "+r.members.get(focus)));
    }
    private void track(ServerPlayer p,Room r){
        var q=(ServerPlayer)r.matchLevel.getPlayerByUUID(focus);
        var aim=q.getEyePosition();
        double yaw=Math.toRadians(q.getYRot());
        var eye=aim.add(Math.sin(yaw)*3.5,1.3,-Math.cos(yaw)*3.5);
        var hit=r.matchLevel.clip(new net.minecraft.world.level.ClipContext(aim,eye,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,q));
        if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS)eye=hit.getLocation().lerp(aim,.12);
        if(p.getEyePosition().distanceToSqr(eye)>.01||Math.abs(p.getYRot()-q.getYRot())>1)
            move(p,r,eye.subtract(0,p.getEyeHeight(),0),q.getYRot(),20);
    }

    static boolean switchable(Room r){
        return r.liveMatch()&&r.game.roles==null&&r.game.search==null;
    }

    static <T> T cycle(java.util.List<T> ids,T current,String direction){
        Social.require(direction.equals("next")||direction.equals("prev"),"使用 next、prev 或 free");
        Social.require(!ids.isEmpty(),"没有可跟随的玩家");
        int i=current==null?-1:ids.indexOf(current);
        if(i<0)i=direction.equals("next")?-1:0;
        return ids.get(Math.floorMod(i+(direction.equals("next")?1:-1),ids.size()));
    }

    void select(ServerPlayer p,Room r,String direction){
        Social.require(!locked()&&p.isSpectator()&&p.level()==r.matchLevel&&switchable(r),"当前不能切换视角");
        autoFocus=false;focus=null;
        if(direction.equals("free")){
            following=null;p.setCamera(p);return;
        }
        var targets=r.members.keySet().stream().filter(id->MatchItems.present(r,id))
            .filter(id->r.matchLevel.getPlayerByUUID(id) instanceof ServerPlayer target&&!target.hasDisconnected()).toList();
        following=cycle(targets,following,direction);
        p.setCamera(r.matchLevel.getPlayerByUUID(following));
    }

    SpectatorView(long now,Shot shot){
        release=now+DURATION;
        this.shot=shot;
    }
    boolean held(long now){return now<release;}
    boolean locked(){return camera!=0;}

    static Shot overview(Room r,double focusHeight){
        var board=r.game.board();
        int layer=Math.clamp(Math.round((161-focusHeight)/board.spacing()),0,board.layers()-1);
        double height=161-layer*board.spacing();
        double back=Math.min(9,board.size()*.4);
        double rise=layer==0?Math.max(4,back*.8):Math.min(board.spacing()-2,4);
        return new Shot(new Vec3(r.centerX()+.5,height+rise,r.shiftZ+.5-back),0,
            (float)Math.toDegrees(Math.atan2(rise,back)));
    }

    static Vec3 constrain(Api.Board b,int slot,Vec3 point){
        double cx=512*slot+.5,cz=.5,x=point.x-cx,z=point.z-cz;
        double limit=128;
        double distance=Math.hypot(x,z);
        double low=32,high=b.pillars()?352:288;
        if(distance<=limit&&point.y>=low&&point.y<=high)return point;
        double scale=distance<=limit?1:(limit-2)/distance;
        return new Vec3(cx+x*scale,Math.clamp(point.y,low,high),cz+z*scale);
    }

    private static void move(ServerPlayer p,Room r,Vec3 feet,float yaw,float pitch){
        if(!p.teleportTo(r.matchLevel,feet.x,feet.y,feet.z,Set.of(),yaw,pitch,false))
            throw new IllegalStateException("旁观定位失败");
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void start(ServerPlayer p,Room r){
        p.setCamera(p);
        if(r.returnAt!=0){
            flight(p);
            var feet=shot.eye.subtract(0,p.getEyeHeight(),0);
            while(!r.matchLevel.noCollision(p,p.getBoundingBox().move(feet.subtract(p.position())))){
                if(feet.y>=287)throw new IllegalStateException("结算观景点无净空");
                feet=feet.add(0,1,0);
            }
            move(p,r,feet,shot.yaw,shot.pitch);
            r.matchLevel.getChunkSource().move(p);
            return;
        }
        p.setGameMode(GameType.SPECTATOR);
        if(!p.isSpectator())throw new IllegalStateException("无法切换旁观模式");
        autoFocus=r.observerBar(p.getUUID())&&r.game.roles!=null;
        if(autoFocus)reacquire(p,r);
        else move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
        if(r.observerBar(p.getUUID())){
            // Keep actual spectator permissions. Vanilla hides the entire hotbar in its spectator HUD.
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundGameEventPacket(
                net.minecraft.network.protocol.game.ClientboundGameEventPacket.CHANGE_GAME_MODE,GameType.ADVENTURE.getId()));
            p.onUpdateAbilities();
            if(r.search!=null)rotate(p,r);
        }
    }

    static void flight(ServerPlayer p){
        var abilities=p.getAbilities();
        if(p.gameMode()==GameType.ADVENTURE&&abilities.invulnerable&&abilities.mayfly&&abilities.flying)return;
        p.setGameMode(GameType.ADVENTURE);
        abilities.invulnerable=true;
        abilities.mayfly=true;
        abilities.flying=true;
        p.onUpdateAbilities();
    }

    void attach(ServerPlayer p){
        var anchor=EntityType.BLOCK_DISPLAY.create(p.level(),EntitySpawnReason.COMMAND);
        if(anchor==null)throw new IllegalStateException("无法创建观战视角");
        camera=anchor.getId();
        var eye=shot.eye;
        p.connection.send(new ClientboundAddEntityPacket(camera,anchor.getUUID(),eye.x,eye.y,eye.z,
            shot.pitch,shot.yaw,anchor.getType(),0,Vec3.ZERO,shot.yaw));
        p.connection.send(new ClientboundSetCameraPacket(anchor));
    }

    void detach(ServerPlayer p){
        if(following!=null&&p!=null&&!p.hasDisconnected())p.setCamera(p);
        following=null;
        if(camera==0)return;
        int old=camera;
        camera=0;
        if(p==null||p.hasDisconnected())return;
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundRemoveEntitiesPacket(old));
    }

    boolean tick(ServerPlayer p,Room r,long now){
        if(autoFocus&&r.liveMatch()&&(focus==null?now%20==0:!eligible(r,focus))){
            reacquire(p,r);
            return false;
        }
        if(focus!=null){
            if(!eligible(r,focus)||p.level()!=r.matchLevel){focus=null;}
            else{if(now%3==0)track(p,r);return false;}
        }
        if(following!=null){
            if(switchable(r)&&p.getCamera() instanceof ServerPlayer other&&following.equals(other.getUUID())
                &&!other.hasDisconnected()&&other.level()==r.matchLevel&&MatchItems.present(r,following))return false;
            following=null;
            p.setCamera(p);
            // Vanilla can move an attached spectator with a target returning to the game hall.
            if(r.liveMatch())move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
            return false;
        }
        if(p.getCamera()!=p){
            var target=p.getCamera();
            if(!r.guests.contains(p.getUUID())&&r.game.roles!=null&&!locked()&&r.returnAt==0&&target instanceof ServerPlayer other
                &&MatchItems.present(r,other.getUUID())&&other.level()==r.matchLevel)return false;
            p.setCamera(p);
        }
        if(locked()){
            var feet=shot.eye.subtract(0,p.getEyeHeight(),0);
            if(p.level()!=r.matchLevel||p.position().distanceToSqr(feet)>.001)
                move(p,r,feet,shot.yaw,shot.pitch);
            if(held(now))return false;
            detach(p);
            return true;
        }
        var here=p.position();
        Vec3 bounded;
        if(r.copy!=null&&r.copy.large()){
            var base=r.mapOrigin();
            var at=new Vec3(Math.clamp(here.x,base.getX()-384,base.getX()+384),Math.clamp(here.y,-32,318),
                Math.clamp(here.z,base.getZ()-384,base.getZ()+384));
            bounded=at.equals(here)?here:at;
        }else bounded=constrain(r.game.board(),r.slot,here);
        if(p.level()!=r.matchLevel||bounded!=here)move(p,r,bounded,p.getYRot(),p.getXRot());
        return false;
    }
}
