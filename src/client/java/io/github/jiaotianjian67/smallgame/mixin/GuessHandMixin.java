package io.github.jiaotianjian67.smallgame.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.core.component.DataComponents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class GuessHandMixin {
    @Inject(method="renderHandsWithItems",at=@At("HEAD"),cancellable=true)
    private void smallgame$hideGuessHand(CallbackInfo ci){
        var p=Minecraft.getInstance().player;
        if(p==null||!p.getInventory().getItem(0).is(net.minecraft.world.item.Items.COMPASS))return;
        var tag=p.getInventory().getItem(0).get(DataComponents.CUSTOM_DATA);
        if(tag!=null&&tag.copyTag().getBooleanOr("sg_guess_view",false))ci.cancel();
    }
}
