package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SuiteStream;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.sounds.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundBufferLibrary.class)
abstract class SuiteMixin {
    @Inject(method="getStream",at=@At("HEAD"),cancellable=true)
    private void smallgame$cached(Identifier path,boolean loop,CallbackInfoReturnable<CompletableFuture<AudioStream>> result){
        if(!loop){
            var cached=SuiteStream.cached(path);
            if(cached!=null)result.setReturnValue(cached);
        }
    }
    @Shadow @Final private ResourceProvider resourceManager;
    @Inject(method="getStream",at=@At("RETURN"),cancellable=true)
    private void smallgame$suite(Identifier path,boolean loop,CallbackInfoReturnable<CompletableFuture<AudioStream>> result){
        if(!loop){
            var original=result.getReturnValue();
            var suite=SuiteStream.attach(resourceManager,path,original);
            if(original!=suite)result.setReturnValue(suite);
        }
    }
}
