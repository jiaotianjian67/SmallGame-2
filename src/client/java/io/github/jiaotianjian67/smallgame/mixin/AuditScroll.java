package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.ClientMod;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class AuditScroll {
    @Inject(method="onScroll",at=@At("HEAD"),cancellable=true)
    private void smallgame$audit(long window,double dx,double dy,CallbackInfo ci){
        if(ClientMod.scrollAudit(dy))ci.cancel();
    }
}
