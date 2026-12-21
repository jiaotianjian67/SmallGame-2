package io.github.jiaotianjian67.smallgame.mixin;

import net.minecraft.world.entity.Interaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Interaction.class)
public interface InteractionSize {
    @Invoker("setWidth") void smallgameWidth(float value);
    @Invoker("setHeight") void smallgameHeight(float value);
}
