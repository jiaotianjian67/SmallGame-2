package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class BlockTriggerMixin {
    @Inject(method="isIgnoringBlockTriggers",at=@At("HEAD"),cancellable=true)
    private void smallgame$skipTriggers(CallbackInfoReturnable<Boolean> result){
        if((Object)this instanceof ServerPlayer p&&SmallGame.blockLocked(p))result.setReturnValue(true);
    }
}
