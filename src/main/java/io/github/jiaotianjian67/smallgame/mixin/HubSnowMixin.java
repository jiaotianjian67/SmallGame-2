package io.github.jiaotianjian67.smallgame.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only suppress natural snow placement. Weather rendering and manual placement stay vanilla. */
@Mixin(Biome.class)
abstract class HubSnowMixin {
    @Unique private static final Identifier smallgame$winter=Identifier.parse("smallgame:winter_hub");

    @Inject(method="shouldSnow",at=@At("HEAD"),cancellable=true)
    private void smallgame$noDrift(LevelReader level,BlockPos pos,CallbackInfoReturnable<Boolean> result){
        if(level instanceof ServerLevel world&&world.dimension().identifier().equals(smallgame$winter))
            result.setReturnValue(false);
    }
}
