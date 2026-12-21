package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Match drops exist only in the room ledger. Leave unrelated world items untouched. */
@Mixin(ItemEntity.class)
abstract class MatchPickupMixin {
    @Inject(method="playerTouch",at=@At("HEAD"),cancellable=true)
    private void smallgame$pickup(Player player,CallbackInfo ci){
        if(player instanceof ServerPlayer p&&SmallGame.isolatedInventory(p))ci.cancel();
    }
}
