package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.mixin.RoleInfo;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

// A private, empty display carries only the local camera. No world entities or server mounts.
final class FollowRail {
    private Display.BlockDisplay anchor;
    private Vec3 lastAim,lastEye;
    private float yaw;
    boolean attached(){return anchor!=null;}

    static void controls(ServerPlayer p){
        // MouseHandler and Minecraft consult PlayerInfo, while Gui consults MultiPlayerGameMode.
        var info=new ClientboundPlayerInfoUpdatePacket(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE),List.of());
        ((RoleInfo)info).smallgameEntries(List.of(new ClientboundPlayerInfoUpdatePacket.Entry(p.getUUID(),p.getGameProfile(),
            false,0,GameType.ADVENTURE,null,true,0,null)));
        p.connection.send(info);
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE,GameType.ADVENTURE.getId()));
        p.onUpdateAbilities();
    }
    static ClientboundSetPassengersPacket seat(int vehicle,int passenger){
        var buf=new FriendlyByteBuf(Unpooled.buffer(12));
        try{
            buf.writeVarInt(vehicle);buf.writeVarInt(1);buf.writeVarInt(passenger);
            return ClientboundSetPassengersPacket.STREAM_CODEC.decode(buf);
        }finally{buf.release();}
    }
    static float turn(float from,float to){
        float d=net.minecraft.util.Mth.wrapDegrees(to-from);
        return from+(Math.abs(d)<.25f?d:Math.clamp(d*.45f,-22f,22f));
    }
    private static BlockHitResult ray(ServerPlayer subject,Vec3 a,Vec3 b){
        return subject.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,subject));
    }
    // Sample the centre and near-plane corners. Pull in immediately, ease out on clearance.
    static double range(double allowed,double previous){
        return allowed<=previous?allowed:Math.min(allowed,previous+Math.max(.075,(allowed-previous)*.24));
    }
    static double clearance(ServerPlayer q,Vec3 aim,Vec3 delta){
        double result=delta.length();
        for(int sample=0;sample<5;sample++){
            double x=sample==0?0:(sample%2==0?.16:-.16);
            double z=sample==0?0:(sample>2?.16:-.16);
            var a=aim.add(x,0,z);
            var hit=ray(q,a,a.add(delta));
            if(hit.getType()!=HitResult.Type.MISS)
                result=Math.min(result,Math.max(0,a.distanceTo(hit.getLocation())-.28));
        }
        return result;
    }
    void follow(ServerPlayer p,ServerPlayer q){
        var aim=q.getEyePosition();
        boolean jump=anchor==null||lastAim.distanceToSqr(aim)>64;
        float nextYaw=jump?q.getYRot():turn(yaw,q.getYRot());
        double a=Math.toRadians(nextYaw);
        var delta=new Vec3(Math.sin(a)*3.5,1.3,-Math.cos(a)*3.5);
        double limit=clearance(q,aim,delta);
        double range=jump?limit:range(limit,lastAim.distanceTo(lastEye));
        var eye=aim.add(delta.scale(range/delta.length()));
        if(!jump&&lastEye.distanceToSqr(eye)>.0001&&ray(q,lastEye,eye).getType()!=HitResult.Type.MISS)jump=true;
        boolean rotate=jump||Math.abs(nextYaw-yaw)>.01;
        yaw=nextYaw;
        lastAim=aim;
        if(!jump&&!rotate&&lastEye.distanceToSqr(eye)<.00001)return;
        var feet=eye.subtract(0,p.getEyeHeight(),0);
        if(jump){
            clear(p);
            if(!p.teleportTo(q.level(),feet.x,feet.y,feet.z,Set.of(),yaw,20,false))throw new IllegalStateException("跟拍定位失败");
            p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
            anchor=Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(p.level(),EntitySpawnReason.COMMAND));
            anchor.setPosRotInterpolationDuration(2);
        }
        var offset=anchor.getPassengerRidingPosition(p).subtract(anchor.position()).subtract(p.getVehicleAttachmentPoint(anchor));
        var pos=feet.subtract(offset);
        anchor.snapTo(pos.x,pos.y,pos.z,0,0);
        if(jump){
            p.connection.send(new ClientboundAddEntityPacket(anchor.getId(),anchor.getUUID(),pos.x,pos.y,pos.z,
                0,0,anchor.getType(),0,Vec3.ZERO,0));
            p.connection.send(new ClientboundSetEntityDataPacket(anchor.getId(),Objects.requireNonNull(anchor.getEntityData().getNonDefaultValues())));
            p.connection.send(seat(anchor.getId(),p.getId()));
        }else{
            p.snapTo(feet.x,feet.y,feet.z,yaw,20);
            p.connection.resetPosition();
            p.connection.send(ClientboundEntityPositionSyncPacket.of(anchor));
            if(rotate)p.connection.send(new ClientboundPlayerRotationPacket(yaw,false,20,false));
        }
        lastEye=eye;
        p.level().getChunkSource().move(p);
    }
    void clear(ServerPlayer p){
        if(anchor==null)return;
        if(p!=null&&!p.hasDisconnected()){
            p.connection.send(new ClientboundSetPassengersPacket(anchor));
            p.connection.send(new ClientboundRemoveEntitiesPacket(anchor.getId()));
        }
        anchor=null;
    }
}
