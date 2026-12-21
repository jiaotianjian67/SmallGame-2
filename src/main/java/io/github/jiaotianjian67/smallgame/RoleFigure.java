package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.mojang.authlib.GameProfile;
import io.github.jiaotianjian67.smallgame.mixin.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Per-room visual only. Never add a player, connection or corpse to the level. */
final class RoleFigure {
    final int entity;
    final Vec3 at;
    final boolean down;
    private final GameProfile profile;
    private final Set<ServerPlayer> observers=new HashSet<>();
    RoleFigure(ServerLevel level,GameProfile source,Vec3 at,boolean down){
        this.at=at;this.down=down;
        entity=Objects.requireNonNull(EntityType.MARKER.create(level,EntitySpawnReason.COMMAND)).getId();
        profile=new GameProfile(UUID.randomUUID(),source.name(),source.properties());
    }
    void show(ServerPlayer p){
        if(!observers.add(p))return;
        var info=new ClientboundPlayerInfoUpdatePacket(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER),List.of());
        ((RoleInfo)info).smallgameEntries(List.of(new ClientboundPlayerInfoUpdatePacket.Entry(profile.id(),profile,
            false,0,GameType.ADVENTURE,null,true,0,null)));
        p.connection.send(info);
        p.connection.send(new ClientboundAddEntityPacket(entity,profile.id(),at.x,at.y,at.z,0,0,EntityType.PLAYER,0,Vec3.ZERO,0));
        if(down)p.connection.send(new ClientboundSetEntityDataPacket(entity,
            List.of(DataValue.create(EntityFlags.smallgamePose(),Pose.SLEEPING))));
    }
    void hide(ServerPlayer p){
        if(!observers.remove(p)||p.hasDisconnected())return;
        p.connection.send(new ClientboundRemoveEntitiesPacket(entity));
        p.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(profile.id())));
    }
    void clear(){for(var p:List.copyOf(observers))hide(p);}
}
