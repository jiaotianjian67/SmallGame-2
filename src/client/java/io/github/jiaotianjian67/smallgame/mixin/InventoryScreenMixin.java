package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.ClientMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class InventoryScreenMixin {
    @Inject(method="setScreen",at=@At("HEAD"),cancellable=true)
    private void smallgame$screen(Screen next, CallbackInfo ci){
        if(ClientMod.blockInventory(next))ci.cancel();
    }
}
