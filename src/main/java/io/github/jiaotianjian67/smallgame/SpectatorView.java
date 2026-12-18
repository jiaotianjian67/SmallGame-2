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

    static Shot construction(Api.Board board,int slot){
        double radius=Math.max(7,Math.max(board.size()*.5,board.radius()+board.outerMargin()));
        double top=board.cells().keySet().stream().mapToInt(Api.Pos::y).max().orElse(0);
        double rise=Math.max(top+8,radius*2.1);
        double back=radius*1.25;
        return new Shot(new Vec3(512*slot+.5,161+rise,.5-back),0,
            (float)Math.toDegrees(Math.atan2(rise,back)));
    }
    record Shot(Vec3 eye,float yaw,float pitch){}
    private final long release;
    private final Shot shot;
    private int camera;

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
        return new Shot(new Vec3(512*r.slot+.5,height+rise,.5-back),0,
            (float)Math.toDegrees(Math.atan2(rise,back)));
    }

    static Vec3 constrain(Api.Board b,int slot,Vec3 point){
        double cx=512*slot+.5,cz=.5,x=point.x-cx,z=point.z-cz;
        double limit=128;
        double distance=Math.hypot(x,z);
        double low=32,high=288;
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
        move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
        attach(p);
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

    // Construction uses only the packet camera. Feet stay on the preparation platform.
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
        if(camera==0)return;
        int old=camera;
        camera=0;
        if(p==null||p.hasDisconnected())return;
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundRemoveEntitiesPacket(old));
    }

    boolean tick(ServerPlayer p,Room r,long now){
        if(p.getCamera()!=p)p.setCamera(p);
        if(locked()){
            var feet=shot.eye.subtract(0,p.getEyeHeight(),0);
            if(p.level()!=r.matchLevel||p.position().distanceToSqr(feet)>.001)
                move(p,r,feet,shot.yaw,shot.pitch);
            if(held(now))return false;
            detach(p);
            return true;
        }
        var here=p.position();
        var bounded=constrain(r.game.board(),r.slot,here);
        if(p.level()!=r.matchLevel||bounded!=here)move(p,r,bounded,p.getYRot(),p.getXRot());
        return false;
    }
}
