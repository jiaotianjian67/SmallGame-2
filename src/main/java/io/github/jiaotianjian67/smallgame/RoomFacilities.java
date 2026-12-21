package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.ClipContext;

final class RoomFacilities {
    enum Type {
        DOOR(0,40),PASSAGE(1,100),LIFT(0,60),DRINK(1,60),TRAP(1,100);
        final int cost,cooldown;
        Type(int cost,int cooldown){this.cost=cost;this.cooldown=cooldown;}
    }
    record Device(Type type,BlockPos target){}
    private record Temporary(BlockState original,BlockState changed,long until,boolean trap){}
    private final Map<BlockPos,Temporary> active=new HashMap<>();
    private final Map<BlockPos,Long> ready=new HashMap<>();
    private final RoleRuntime run;
    RoomFacilities(RoleRuntime run){this.run=run;}

    boolean use(ServerPlayer p,BlockPos trigger){
        Device d=run.room.copy.devices().get(trigger.subtract(run.center));
        if(d==null)return false;
        var round=run.round;
        if(!round.active()||!MatchItems.present(run.room,p.getUUID())||p.level()!=run.world
            ||p.isSpectator()||p.getEyePosition().distanceToSqr(Vec3.atCenterOf(trigger))>25
            ||ready.getOrDefault(trigger,0L)>round.tick)return true;
        var hit=run.world.clip(new ClipContext(p.getEyePosition(),p.getEyePosition().add(p.getLookAngle().scale(5)),
            ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(trigger))return true;
        if(round.spend(p.getUUID(),d.type.cost,()->apply(p,d)))ready.put(trigger.immutable(),round.tick+d.type.cooldown);
        return true;
    }

    private boolean apply(ServerPlayer p,Device d){
        var pos=run.center.offset(d.target);
        var original=run.room.copy.blocks().get(d.target);
        if(active.containsKey(pos)||run.world.getBlockState(pos)!=original)return false;
        switch(d.type){
            case PASSAGE,LIFT->{
                if(!Arenas.safe(run.world,pos)||!run.world.getEntitiesOfClass(ServerPlayer.class,new AABB(pos.above()).expandTowards(0,1,0)).isEmpty())return false;
                Arenas.teleport(p,run.world,pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,p.getYRot(),p.getXRot());
            }
            case DRINK->{
                var motion=p.getLookAngle().horizontal().normalize();
                p.setDeltaMovement(p.getRandom().nextBoolean()?motion.scale(.9).add(0,.25,0):new Vec3(0,.65,0));
                p.hurtMarked=true;
            }
            case TRAP,DOOR->{
                boolean trap=d.type==Type.TRAP;
                var changed=trap?Blocks.AIR.defaultBlockState():original.setValue(BlockStateProperties.OPEN,true);
                if(changed==original)return false;
                if(!trap&&original.getBlock() instanceof net.minecraft.world.level.block.DoorBlock){
                    var half=original.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
                    var other=half==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER?pos.above():pos.below();
                    var state=run.world.getBlockState(other);
                    if(state.getBlock()!=original.getBlock()||state!=run.room.copy.blocks().get(other.subtract(run.center))
                        ||state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==half||active.containsKey(other))return false;
                    var opened=state.setValue(BlockStateProperties.OPEN,true);
                    SmallGame.live.arenas.scenes.journal.before(run.world,other,opened);
                    Arenas.put(run.world,other,opened);
                    active.put(other,new Temporary(state,opened,run.round.tick+40,false));
                }
                SmallGame.live.arenas.scenes.journal.before(run.world,pos,changed);
                Arenas.put(run.world,pos,changed);
                active.put(pos,new Temporary(original,changed,run.round.tick+40,trap));
            }
        }
        return true;
    }
    void tick(){
        active.entrySet().removeIf(e->{
            var pos=e.getKey();var change=e.getValue();
            if(change.trap)run.positions.forEach((id,at)->{
                if(Math.abs(at.x-pos.getX()-.5)<.75&&Math.abs(at.z-pos.getZ()-.5)<.75
                    &&at.y<pos.getY()+.85&&at.y>pos.getY()-2)run.round.hazard(id);
            });
            if(change.until>run.round.tick)return false;
            if(!run.world.getEntitiesOfClass(ServerPlayer.class,new AABB(pos)).isEmpty())return false;
            restore(pos,change);return true;
        });
    }
    private void restore(BlockPos p,Temporary t){
        if(run.world.getBlockState(p)==t.changed)Arenas.put(run.world,p,t.original);
    }
    void close(){active.forEach(this::restore);active.clear();}
}
