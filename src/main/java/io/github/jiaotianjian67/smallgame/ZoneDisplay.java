package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Packet-only display entities and floor overrides. Nothing is added to the level. */
final class ZoneDisplay implements Zones.Sink {
    private final Room room;
    private final Zones.Config config;
    private final BlockPos center;
    private final Map<Zones.Batch,List<Display.BlockDisplay>> models=new LinkedHashMap<>();
    private final Map<UUID,Long> since=new HashMap<>();
    private final Map<Pos,Boolean> colors=new HashMap<>();
    private final Set<Zones.Batch> descending=new HashSet<>();

    ZoneDisplay(Room room){
        this.room=room;
        config=room.game.zones.config;
        center=Arenas.center(room.slot);
    }
    private BlockPos floor(Pos p){return center.offset(p.x(),room.game.zones.height(p),p.z());}
    private ServerPlayer viewer(UUID id){
        if((!room.members.containsKey(id)&&!room.guests.contains(id))||room.offline.containsKey(id))return null;
        var p=room.matchLevel.getServer().getPlayerList().getPlayer(id);
        return p!=null&&p.level()==room.matchLevel?p:null;
    }
    private net.minecraft.world.level.block.state.BlockState block(long due,Pos cell){
        return switch(room.game.zones.material(due,cell)){
            case "anvil" -> Blocks.ANVIL.defaultBlockState();
            case "pointed_dripstone" -> Blocks.POINTED_DRIPSTONE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.PointedDripstoneBlock.TIP_DIRECTION,net.minecraft.core.Direction.DOWN);
            case "stone" -> Blocks.STONE.defaultBlockState();
            case "gravel" -> Blocks.GRAVEL.defaultBlockState();
            default -> Blocks.SAND.defaultBlockState();
        };
    }
    @Override public boolean reserve(Zones.Batch batch){
        var blocks=new ArrayList<Display.BlockDisplay>();
        for(var cell:batch.cells()){
            var entity=EntityType.BLOCK_DISPLAY.create(room.matchLevel,EntitySpawnReason.COMMAND);
            if(entity==null)return false;
            entity.setBlockState(block(batch.due(),cell));
            entity.setPosRotInterpolationDuration(batch.descent());
            var pos=floor(cell);
            entity.snapTo(pos.getX(),pos.getY()+1+config.height(),pos.getZ(),0,0);
            blocks.add(entity);
        }
        models.put(batch,blocks);
        return true;
    }
    private void spawn(List<Packet<? super ClientGamePacketListener>> out,Zones.Batch b,long tick){
        int remaining=(int)Math.min(b.descent(),b.due()-tick);
        for(var e:models.get(b)){
            double y=floor(new Pos((int)e.getX()-center.getX(),0,(int)e.getZ()-center.getZ())).getY()+1+config.height()*(double)remaining/b.descent();
            out.add(new ClientboundAddEntityPacket(e.getId(),e.getUUID(),e.getX(),y,e.getZ(),0,0,e.getType(),0,Vec3.ZERO,0));
            e.setPosRotInterpolationDuration(remaining);
            out.add(new ClientboundSetEntityDataPacket(e.getId(),Objects.requireNonNull(e.getEntityData().getNonDefaultValues())));
        }
    }
    private void descend(List<Packet<? super ClientGamePacketListener>> out,Zones.Batch b){
        for(var e:models.get(b)){
            e.snapTo(e.getX(),floor(new Pos((int)e.getX()-center.getX(),0,(int)e.getZ()-center.getZ())).getY()+1,e.getZ(),0,0);
            out.add(ClientboundEntityPositionSyncPacket.of(e));
        }
    }
    private ClientboundBlockUpdatePacket tint(Pos p,boolean red){
        return new ClientboundBlockUpdatePacket(floor(p),(red?Blocks.RED_CONCRETE:Blocks.YELLOW_CONCRETE).defaultBlockState());
    }
    private ClientboundSoundPacket sound(boolean impact,long tick){
        return new ClientboundSoundPacket(impact?SoundEvents.NOTE_BLOCK_BASS:SoundEvents.NOTE_BLOCK_HAT,
            SoundSource.PLAYERS,center.getX()+.5,center.getY()+1,center.getZ()+.5,.8f,impact?.7f:1.3f,tick);
    }
    @Override public void frame(long tick,List<Zones.Batch> active,Set<Pos> landed){
        // Detach against the old frame, before deleting this tick's landed models.
        for(UUID id:List.copyOf(since.keySet())){
            var p=viewer(id);
            if(p==null)disconnect(id);
            else if(!p.connection.hasClientLoaded()||p.isChangingDimension())detach(id);
        }
        var delta=new ArrayList<Packet<? super ClientGamePacketListener>>();
        var due=new HashMap<Pos,Long>();
        for(var it=models.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            if(entry.getKey().due()>tick)continue;
            for(var p:entry.getKey().cells())due.put(p,entry.getKey().due());
            delta.add(new ClientboundRemoveEntitiesPacket(entry.getValue().stream().mapToInt(Entity::getId).toArray()));
            descending.remove(entry.getKey());
            it.remove();
        }
        var next=new HashMap<Pos,Boolean>();
        for(var b:active){
            if(b.start()==tick)spawn(delta,b,tick);
            if(b.red(tick)&&descending.add(b))descend(delta,b);
            for(var p:b.cells())next.merge(p,b.red(tick),Boolean::logicalOr);
        }
        for(var p:colors.keySet())if(!next.containsKey(p))delta.add(new ClientboundBlockUpdatePacket(room.matchLevel,floor(p)));
        next.forEach((p,red)->{if(!red.equals(colors.get(p)))delta.add(tint(p,red));});
        colors.clear();colors.putAll(next);
        var sounded=new HashSet<SoundEvent>();
        int particles=32;
        for(var p:landed){
            var pos=floor(p);
            if(!config.pool().isEmpty()){
                var state=block(due.getOrDefault(p,tick),p);
                var tone=state.is(Blocks.ANVIL)?SoundEvents.ANVIL_LAND:state.is(Blocks.POINTED_DRIPSTONE)?
                    SoundEvents.POINTED_DRIPSTONE_LAND:state.getSoundType().getBreakSound();
                if(sounded.add(tone))delta.add(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(tone),
                    SoundSource.BLOCKS,pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,2f,1f,tick));
                // Keep impact particles within the original 32-cell wave budget.
                if(particles--<=0)continue;
                delta.add(new ClientboundLevelParticlesPacket(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,state),
                    false,false,pos.getX()+.5,pos.getY()+1.15,pos.getZ()+.5,.22f,.12f,.22f,.08f,6));
                continue;
            }
            delta.add(new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD,false,false,
                pos.getX()+.5,pos.getY()+1.2,pos.getZ()+.5,.16f,.3f,.16f,0f,2));
        }
        boolean warn=active.stream().anyMatch(b->b.start()==tick);
        if(warn)delta.add(sound(false,tick));
        if(config.pool().isEmpty()&&!landed.isEmpty())delta.add(sound(true,tick));
        var packet=delta.isEmpty()?null:new ClientboundBundlePacket(delta);
        for(UUID id:room.viewers()){
            var p=viewer(id);
            if(p==null||!p.connection.hasClientLoaded()||p.isChangingDimension())continue;
            if(since.containsKey(id)){
                if(packet!=null)p.connection.send(packet);
            }else{
                var initial=new ArrayList<Packet<? super ClientGamePacketListener>>();
                for(var b:active){
                    spawn(initial,b,tick);
                    if(b.red(tick))descend(initial,b);
                }
                colors.forEach((cell,red)->initial.add(tint(cell,red)));
                if(warn)initial.add(sound(false,tick));
                if(!initial.isEmpty())p.connection.send(new ClientboundBundlePacket(initial));
                since.put(id,tick);
            }
        }
    }
    @Override public boolean shown(UUID id,long start){return since.getOrDefault(id,Long.MAX_VALUE)<=start;}
    void disconnect(UUID id){since.remove(id);}
    void detach(UUID id){
        if(since.remove(id)==null)return;
        var p=viewer(id);
        if(p==null)return;
        var out=new ArrayList<Packet<? super ClientGamePacketListener>>();
        int[] ids=models.values().stream().flatMap(List::stream).mapToInt(Entity::getId).toArray();
        if(ids.length>0)out.add(new ClientboundRemoveEntitiesPacket(ids));
        for(var cell:colors.keySet())out.add(new ClientboundBlockUpdatePacket(room.matchLevel,floor(cell)));
        if(!out.isEmpty())p.connection.send(new ClientboundBundlePacket(out));
    }
    @Override public void clear(){
        for(var id:List.copyOf(since.keySet()))detach(id);
        colors.clear();models.clear();descending.clear();
    }
}
