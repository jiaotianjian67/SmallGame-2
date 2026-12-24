package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Private feedback for server-controlled actions. No broadcast of hidden positions. */
final class MatchSounds {
    static final class Pace {
        long next,wetAt;
        double x,y,z,distance;
        boolean ready,ground,wet;
        int sample(double px,double py,double pz,boolean down,boolean water,boolean quiet,long tick){
            double dx=px-x,dz=pz-z,dy=py-y,d2=dx*dx+dz*dz;
            boolean reset=!ready||quiet||d2>4||Math.abs(dy)>5;
            boolean landed=!reset&&down&&!ground&&dy<-.08;
            boolean entered=!reset&&water&&!wet;
            x=px;y=py;z=pz;ready=!quiet;ground=down;wet=water;
            if(reset||!down&&!water)distance=0;
            else if(d2>.0001)distance+=Math.sqrt(d2);
            if(entered&&tick>=wetAt){wetAt=tick+10;distance=0;return 2;}
            if(!reset&&tick>=next&&(landed||distance>=1.65)){
                distance=0;next=tick+(water?10:5);return water?3:landed?4:1;
            }
            return 0;
        }
    }
    private final Map<UUID,Pace> steps=new HashMap<>();
    private final Map<UUID,Long> edits=new HashMap<>();
    private static void hear(ServerPlayer p,SoundEvent sound,SoundSource channel,double x,double y,double z,float gain){
        p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
            channel,x,y,z,gain,1f,p.getRandom().nextLong()));
    }
    void movement(ServerPlayer p,long tick,boolean instantWater){
        var pace=steps.computeIfAbsent(p.getUUID(),id->new Pace());
        boolean wet=!instantWater&&p.isInWater();
        int kind=pace.sample(p.getX(),p.getY(),p.getZ(),p.onGround(),wet,
            p.isSpectator()||p.isPassenger()||p.getAbilities().flying||p.isShiftKeyDown(),tick);
        if(kind==0)return;
        if(kind==2||kind==3){
            if(kind==3&&p.onGround()&&!p.isSwimming())hear(p,SoundEvents.PLAYER_SWIM,SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.2f);
            // Vanilla handles normal water entry. Instant transfers use splash().
            return;
        }
        var state=p.level().getBlockState(p.getOnPos());
        if(state.isAir())return;
        // Ordinary walking already plays locally. Supply the missing step on
        // invisible supports and disguised movement.
        if(!state.is(Blocks.BARRIER)&&!p.isInvisible())return;
        hear(p,state.getSoundType().getStepSound(),SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.22f);
    }
    void splash(ServerPlayer p,long tick){
        var pace=steps.computeIfAbsent(p.getUUID(),id->new Pace());
        if(tick<pace.wetAt)return;
        pace.wetAt=tick+10;
        hear(p,SoundEvents.PLAYER_SPLASH,SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.62f);
    }
    void block(ServerPlayer p,BlockPos pos,BlockState state,boolean remove,long tick){
        if(state.isAir())return;
        var type=state.getSoundType();
        action(p,pos,remove?type.getBreakSound():type.getPlaceSound(),tick);
    }
    void action(ServerPlayer p,BlockPos pos,SoundEvent sound,long tick){
        if(p==null||p.isSpectator()||edits.getOrDefault(p.getUUID(),-1L)>=tick)return;
        edits.put(p.getUUID(),tick+1);
        hear(p,sound,SoundSource.BLOCKS,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,.6f);
    }
}
