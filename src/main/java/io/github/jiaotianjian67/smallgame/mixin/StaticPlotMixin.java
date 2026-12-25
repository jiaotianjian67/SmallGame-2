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
    @Inject(method="tickFluid",at=@At("HEAD"),cancellable=true)
    private void smallgame$fluid(net.minecraft.core.BlockPos pos,net.minecraft.world.level.material.Fluid fluid,CallbackInfo ci){
        if(SmallGame.frozenPlot((ServerLevel)(Object)this,pos))ci.cancel();
    }
    @Inject(method="tickBlock",at=@At("HEAD"),cancellable=true)
    private void smallgame$scheduled(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.Block block,CallbackInfo ci){
        if(block instanceof net.minecraft.world.level.block.FireBlock&&SmallGame.fireProtected((ServerLevel)(Object)this,pos)){ci.cancel();return;}
        if(SmallGame.frozenPlot((ServerLevel)(Object)this,pos))ci.cancel();
    }
    @Inject(method="tickChunk",at=@At("HEAD"),cancellable=true)
    private void smallgame$staticPlot(LevelChunk chunk,int speed,CallbackInfo ci){
        var pos=chunk.getPos();
        if(SmallGame.staticChunk((ServerLevel)(Object)this,pos.getMinBlockX(),pos.getMinBlockZ()))ci.cancel();
    }
}
