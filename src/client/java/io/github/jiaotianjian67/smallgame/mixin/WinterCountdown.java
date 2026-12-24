package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.ClientMod;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossHealthOverlay.class)
abstract class WinterCountdown {
    @Inject(method="extractBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/BossEvent;)V",at=@At("TAIL"))
    private void smallgame$winterBar(GuiGraphicsExtractor graphics,int x,int y,BossEvent event,CallbackInfo info){
        ClientMod.winterCountdown(graphics,x,y,event);
    }
}
