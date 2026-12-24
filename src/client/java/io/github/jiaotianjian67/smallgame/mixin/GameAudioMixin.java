package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.GameAudio;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class GameAudioMixin {
    @Inject(method="calculateVolume(FLnet/minecraft/sounds/SoundSource;)F",at=@At("HEAD"),cancellable=true)
    private void smallgame$volume(float volume,SoundSource channel,CallbackInfoReturnable<Float> result){
        if(GameAudio.muted(channel))result.setReturnValue(0f);
    }
}
