package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;

/** One roll per marker per interval. Unloaded chunks retain their logical drops. */
final class GoldClock {
    private long last;
    void roll(long tick,RolePlan.Field field,List<BlockPos> points,RandomGenerator random,
              Set<BlockPos> pending,Set<BlockPos> visible){
        long interval=tick/field.interval();
        if(interval<=last)return;
        last=interval;
        for(var q:points)if(random.nextInt(100)<field.chance()&&!visible.contains(q))pending.add(q);
    }
}
