package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.commands.GameModeCommand;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameModeCommand.class)
abstract class ManualModeMixin {
    @Inject(method="setGameMode(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/GameType;)Z",at=@At("RETURN"))
    private static void smallgame$manual(CommandSourceStack src,ServerPlayer target,GameType mode,CallbackInfoReturnable<Boolean> ci){
        if(src.getPlayer()==target&&target.gameMode()==mode)SmallGame.manualMode(target,mode);
    }
}
