package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SnowLayerBlock.class)
abstract class CoverMixin {
    @Inject(method="randomTick",at=@At("HEAD"),cancellable=true)
    private void smallgame$protect(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,CallbackInfo ci){
        if(SmallGame.protectedSnow(level,pos))ci.cancel();
    }
}
