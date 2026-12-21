package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class PreviewMixin {
    @Inject(method="broadcastToPlayer",at=@At("HEAD"),cancellable=true)
    private void smallgame$hideDuringPreview(ServerPlayer viewer,CallbackInfoReturnable<Boolean> result){
        if(SmallGame.previewing(viewer)||SmallGame.concealed((ServerPlayer)(Object)this,viewer))result.setReturnValue(false);
    }
}
