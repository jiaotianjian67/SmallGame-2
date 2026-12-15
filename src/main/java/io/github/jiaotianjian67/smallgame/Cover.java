package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.IntConsumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Single match, server thread. The board footprint stays immutable even after excavation. */
final class Cover {
    private final int cooldown;
    private final Map<Pos,Integer> thickness=new HashMap<>();

    Cover(Board board,JsonObject config,long seed) {
        cooldown=config.get("cooldownTicks").getAsInt();
        int min=config.get("min").getAsInt(),max=config.get("max").getAsInt();
        var random=new Random(seed);
        double a=random.nextDouble()*Math.TAU,b=random.nextDouble()*Math.TAU;
        // Even diagonal neighbours differ by <= 2 after rounding (7/4 * 2 * .52).
        for(Pos p:board.cells().keySet()) {
            double h=(2+Math.sin(.52*p.x()+a)+Math.cos(.52*p.z()+b))/4;
            thickness.put(p,min+(int)Math.round((max-min)*h));
        }
    }
    int layers(Pos p){return thickness.getOrDefault(p,0);}
    int cooldownTicks(){return cooldown;}

    // Publish only after the world transaction has committed.
    boolean harvest(Pos p,IntConsumer write) {
        int before=layers(p);
        if(before==0)return false;
        write.accept(before-1);
        thickness.put(p,before-1);
        return true;
    }
}
