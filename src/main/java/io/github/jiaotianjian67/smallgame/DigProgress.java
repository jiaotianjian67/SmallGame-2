package io.github.jiaotianjian67.smallgame;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Server-thread only. The layer count is the optimistic version of this column. */
final class DigProgress {
    final Room room;
    final ServerPlayer owner;
    final BlockPos pos;
    final Api.Pos cell;
    private long since;
    private int last=-1;
    int remaining;
    // A START may precede the rotation packet. No progress before a verified hit.
    private boolean pending;
    void awaitAim(){pending=true;}
    boolean waiting(){return pending;}
    void miss(long now){pending=true;since=now;}
    static boolean timedOut(long since,long now){return now-since>4;}
    boolean expired(long now){return pending&&timedOut(since,now);}
    void confirm(long now,int layers){pending=false;restart(now,layers);}

    DigProgress(Room room,ServerPlayer owner,BlockPos pos,Api.Pos cell,long now){
        this.room=room;this.owner=owner;this.pos=pos.immutable();this.cell=cell;
        restart(now,room.game.cover().layers(cell));
    }
    void restart(long now,int layers){since=now;remaining=layers;}
    static int progress(long elapsed,int ticks){
        return (int)Math.min(10,elapsed*10/ticks);
    }
    int stage(long now){return progress(now-since,room.game.cover().holdTicks());}

    void feedback(int stage,boolean success){
        if(!success && stage==last)return;
        last=stage;
        var level=room.matchLevel;
        // Distinct from the local client's predicted mining overlay.
        var cracks=new ClientboundBlockDestructionPacket(-1-owner.getId(),pos,stage);
        var sound=success?new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.SNOW_BREAK),
            SoundSource.BLOCKS,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,1f,1f,level.getRandom().nextLong()):null;
        for(var id:room.members.keySet()){
            var p=level.getServer().getPlayerList().getPlayer(id);
            if(p==null||p.level()!=level||p.hasDisconnected())continue;
            boolean near=pos.closerToCenterThan(p.position(),16);
            if(near||stage==-1)p.connection.send(cracks);
            if(near&&success)p.connection.send(sound);
        }
    }
}
