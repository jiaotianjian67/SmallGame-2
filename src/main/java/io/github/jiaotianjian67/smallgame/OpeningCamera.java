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

/** One shared shot per match, visible only to this room. The orbit never moves a player or adds a world entity. */
final class OpeningCamera {
    static final int ORBIT=120,HOLD=60;
    static final double LIFT=8.5;
    private final CameraPath path=CameraPath.next();
    private final Map<ServerPlayer,Vec3> spawns=new HashMap<>();
    private final Map<ServerPlayer,Abilities.Packed> abilities=new HashMap<>();
    private boolean hover;
    private final boolean local;
    boolean hovering(){return hover;}
    private final Display.BlockDisplay anchor;
    private final long start,end;
    private final List<ServerPlayer> viewers;

    OpeningCamera(Room r,List<ServerPlayer> players,long start){
        local=r.copy!=null&&(r.copy.large()||r.copy.prebuilt());
        this.start=start;
        this.end=start+ORBIT+HOLD;
        viewers=List.copyOf(players);
        for(var p:viewers)spawns.put(p,p.position());
        anchor=Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(r.matchLevel,EntitySpawnReason.COMMAND));
        anchor.setPosRotInterpolationDuration(3);
        position(r,0);
    }

    private void position(Room r,double t){
        var shot=path.sample(r.game.board(),r.slot,t);
        anchor.snapTo(shot.eye().x+r.shiftX,shot.eye().y,shot.eye().z+r.shiftZ,shot.yaw(),shot.pitch());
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
        // Large maps can place the shared orbit hundreds of blocks outside a viewer's loaded chunks.
        if(local)return;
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
            if(local)return false;
            // Continuously feed the display interpolator. Lead by its two ticks of lag.
            position(r,(elapsed+2.0)/ORBIT);
            var packet=ClientboundEntityPositionSyncPacket.of(anchor);
            for(var p:viewers)p.connection.send(packet);
            return false;
        }
        if(!hovering()){
            for(var p:viewers){
                detach(p);
                p.setGameMode(GameType.ADVENTURE);
                if(p.gameMode()!=GameType.ADVENTURE)throw new IllegalStateException("无法退出开场旁观");
                var at=spawns.get(p);
                float yaw=(float)Math.toDegrees(Math.atan2(at.x-(r.centerX()+.5),r.shiftZ+.5-at.z));
                var held=p.getAbilities();
                held.apply(abilities.get(p));
                held.mayfly=true;
                held.flying=true;
                held.setFlyingSpeed(0);
                p.onUpdateAbilities();
                if(!p.teleportTo(r.matchLevel,at.x,at.y+(local?0:LIFT),at.z,Set.of(),yaw,42,false))
                    throw new IllegalStateException("悬停传送失败");
                p.setDeltaMovement(Vec3.ZERO);
                p.resetFallDistance();
                p.connection.send(new ClientboundSetTitlesAnimationPacket(0,13,6));
            }
            hover=true;
            // Rebuild the pairs hidden by PreviewMixin only after all viewers have switched.
            for(var p:viewers)p.level().getChunkSource().move(p);
            SmallGame.LOG.info("Hover {} tick={} releaseAt={} path={} players={}",r.key,now,end,path,viewers.size());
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
            // Discard queued hover movement until the client acknowledges its release position.
            var at=spawns.get(p);
            Arenas.teleport(p,p.level(),at.x,at.y+(local?0:LIFT),at.z,p.getYRot(),p.getXRot());
        }
        for(var p:viewers)p.level().getChunkSource().move(p);
    }
    void detach(ServerPlayer p){
        if(local||p==null||p.hasDisconnected()||hover)return;
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundRemoveEntitiesPacket(anchor.getId()));
    }
}
