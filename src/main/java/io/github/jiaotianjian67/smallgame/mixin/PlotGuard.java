package io.github.jiaotianjian67.smallgame.mixin;
import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class PlotGuard {
    @Inject(method="setBlockState",at=@At("HEAD"),cancellable=true)
    private void smallgame$guard(BlockPos at,BlockState state,int flags,CallbackInfoReturnable<BlockState> ci){
        if(((LevelChunk)(Object)this).getLevel() instanceof ServerLevel level&&SmallGame.denyPlot(level,at))ci.setReturnValue(null);
    }
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void smallgame$observe(BlockPos at,BlockState state,int flags,CallbackInfoReturnable<BlockState> ci){
        if(ci.getReturnValue()!=null&&((LevelChunk)(Object)this).getLevel() instanceof ServerLevel level)SmallGame.plotChange(level,at,state);
    }
}
