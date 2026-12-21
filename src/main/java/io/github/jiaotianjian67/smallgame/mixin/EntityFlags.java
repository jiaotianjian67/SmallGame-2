package io.github.jiaotianjian67.smallgame.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityFlags {
    @Accessor("DATA_POSE")
    static EntityDataAccessor<net.minecraft.world.entity.Pose> smallgamePose(){throw new AssertionError();}
    @Accessor("DATA_SHARED_FLAGS_ID")
    static EntityDataAccessor<Byte> smallgameFlags(){throw new AssertionError();}
}
