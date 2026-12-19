package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.RoomDrop;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
abstract class RoomHopperMixin {
    @Inject(method="addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z",at=@At("HEAD"),cancellable=true)
    private static void smallgame$roomOnly(Container container,ItemEntity item,CallbackInfoReturnable<Boolean> result){
        if(item instanceof RoomDrop)result.setReturnValue(false);
    }
}
