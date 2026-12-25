package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LavaFluid.class)
abstract class PlotLava {
    @Inject(method="randomTick",at=@At("HEAD"),cancellable=true)
    private void smallgame$ignition(ServerLevel world,BlockPos pos,FluidState state,RandomSource random,CallbackInfo ci){
        if(SmallGame.fireProtected(world,pos))ci.cancel();
    }
}
