package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Do not grow grass, decay leaves or place snow in static projection chunks. */
@Mixin(ServerLevel.class)
abstract class StaticPlotMixin {
    @Inject(method="tickChunk",at=@At("HEAD"),cancellable=true)
    private void smallgame$staticPlot(LevelChunk chunk,int speed,CallbackInfo ci){
        var pos=chunk.getPos();
        if(SmallGame.staticChunk((ServerLevel)(Object)this,pos.getMinBlockX(),pos.getMinBlockZ()))ci.cancel();
    }
}
