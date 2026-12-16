package io.github.jiaotianjian67.smallgame;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import java.util.Objects;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/** One shared trajectory, visible only to this room. The orbit never moves a player or adds a world entity. */
final class OpeningCamera {
    static final int ORBIT=120,HOLD=60;
    static final double LIFT=8.5;
    private static final int STEP=2;
    private final Map<ServerPlayer,Vec3> spawns=new HashMap<>();
    private final Map<ServerPlayer,Abilities.Packed> abilities=new HashMap<>();
    private boolean hover;
    boolean hovering(){return hover;}
    private final Display.BlockDisplay anchor;
    private final long start,end;
    private final List<ServerPlayer> viewers;

    OpeningCamera(Room r,List<ServerPlayer> players,long start){
        this.start=start;
        this.end=start+ORBIT+HOLD;
        viewers=List.copyOf(players);
        for(var p:viewers)spawns.put(p,p.position());
        anchor=Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(r.matchLevel,EntitySpawnReason.COMMAND));
        anchor.setPosRotInterpolationDuration(STEP);
        position(r,0);
    }

    static SpectatorView.Shot orbit(Api.Board board,int slot,double fraction){
        double t=Math.clamp(fraction,0,1);
        double angle=2*Math.PI*t;
        double size=board.size();
        double radius=Math.max(10,size*.88);
        double rise=Math.max(7,size*(.66+.12*Math.cos(angle)));
        double aim=Math.min((board.layers()-1)*board.spacing()*.3,size*.27);
        var eye=new Vec3(512*slot+.5+radius*Math.sin(angle),161+rise,.5-radius*Math.cos(angle));
        return new SpectatorView.Shot(eye,(float)(360*t),(float)Math.toDegrees(Math.atan2(rise+aim,radius)));
    }
    private void position(Room r,double t){
        var shot=orbit(r.game.board(),r.slot,t);
        anchor.snapTo(shot.eye().x,shot.eye().y,shot.eye().z,shot.yaw(),shot.pitch());
    }
    void attach(){
        for(var p:viewers){
            if(p.gameMode()!=GameType.ADVENTURE)throw new IllegalStateException("开场前玩家模式异常");
            abilities.put(p,p.getAbilities().pack());
            p.setGameMode(GameType.SPECTATOR);
            if(!p.isSpectator())throw new IllegalStateException("无法进入开场旁观");
            p.setDeltaMovement(Vec3.ZERO);
            p.resetFallDistance();
        }
        // Refresh existing tracking pairs too: spectators normally see each other's heads.
        for(var p:viewers)p.level().getChunkSource().move(p);
        var spawn=new ClientboundAddEntityPacket(anchor.getId(),anchor.getUUID(),anchor.getX(),anchor.getY(),anchor.getZ(),
            anchor.getXRot(),anchor.getYRot(),anchor.getType(),0,Vec3.ZERO,anchor.getYRot());
        var data=new ClientboundSetEntityDataPacket(anchor.getId(),Objects.requireNonNull(anchor.getEntityData().getNonDefaultValues()));
        var camera=new ClientboundSetCameraPacket(anchor);
        for(var p:viewers){
            p.connection.send(spawn);
            p.connection.send(data);
            p.connection.send(camera);
        }
    }
    boolean complete(Room r,long now){
        if(now>=end)return true;
        long elapsed=now-start;
        if(elapsed<ORBIT){
            if(elapsed%STEP==0){
                position(r,(double)(elapsed+STEP)/ORBIT);
                var packet=ClientboundEntityPositionSyncPacket.of(anchor);
                for(var p:viewers)p.connection.send(packet);
            }
            return false;
        }
        if(!hovering()){
            for(var p:viewers){
                detach(p);
                var at=spawns.get(p);
                float yaw=(float)Math.toDegrees(Math.atan2(at.x-(512*r.slot+.5),.5-at.z));
                p.getAbilities().setFlyingSpeed(0);
                p.onUpdateAbilities();
                if(!p.teleportTo(r.matchLevel,at.x,at.y+LIFT,at.z,Set.of(),yaw,42,false))
                    throw new IllegalStateException("悬停传送失败");
                p.setDeltaMovement(Vec3.ZERO);
                p.resetFallDistance();
                p.connection.send(new ClientboundSetTitlesAnimationPacket(0,13,6));
            }
            hover=true;
            SmallGame.LOG.info("Hover {} tick={} releaseAt={}",r.key,now,end);
        }
        if((end-now)%20==0){
            var title=new ClientboundSetTitleTextPacket(Component.literal("§e§l"+(end-now)/20));
            for(var p:viewers)p.connection.send(title);
        }
        return false;
    }
    void release(){
        for(var p:viewers){
            p.setGameMode(GameType.ADVENTURE);
            if(p.isSpectator())throw new IllegalStateException("无法退出开场旁观");
            p.getAbilities().apply(abilities.get(p));
            p.onUpdateAbilities();
            // Discard queued spectator movement until the client acknowledges its release position.
            var at=spawns.get(p);
            Arenas.teleport(p,p.level(),at.x,at.y+LIFT,at.z,p.getYRot(),p.getXRot());
        }
        for(var p:viewers)p.level().getChunkSource().move(p);
    }
    void detach(ServerPlayer p){
        if(p==null||p.hasDisconnected()||hover)return;
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundRemoveEntitiesPacket(anchor.getId()));
    }
}
