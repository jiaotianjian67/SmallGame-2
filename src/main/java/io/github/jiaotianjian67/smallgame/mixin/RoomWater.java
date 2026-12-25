package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
abstract class RoomWater {
    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void smallgame$floor(ServerLevel level,BlockPos pos,BlockState block,FluidState fluid,CallbackInfo ci){
        if(fluid.getType() instanceof LavaFluid&&SmallGame.lavaFloor(level,pos))ci.cancel();
    }
    @Inject(method="spreadTo",at=@At("HEAD"),cancellable=true)
    private void smallgame$spread(LevelAccessor level,BlockPos pos,BlockState state,Direction dir,FluidState fluid,CallbackInfo ci){
        if(level instanceof ServerLevel w&&SmallGame.managedWater(w,pos.relative(dir.getOpposite()),pos,fluid.createLegacyBlock()))ci.cancel();
    }
    @Redirect(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),require=2)
    private boolean smallgame$level(ServerLevel w,BlockPos pos,BlockState state,int flags){
        return SmallGame.managedWater(w,pos,pos,state)||w.setBlock(pos,state,flags);
    }
}
