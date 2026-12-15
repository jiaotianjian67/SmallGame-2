package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.IntConsumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Single match, server thread. The board footprint stays immutable even after excavation. */
final class Cover {
    private final int cooldown,hold,lowerLayers;
    private final Map<Pos,Integer> thickness=new HashMap<>();

    Cover(Board board,JsonObject config,long seed) {
        lowerLayers=config.has("lowerLayers")?config.get("lowerLayers").getAsInt():0;
        hold=segmented()?config.get("holdTicks").getAsInt():0;
        cooldown=segmented()?0:config.get("cooldownTicks").getAsInt();
        int min=config.get("min").getAsInt(),max=config.get("max").getAsInt();
        var random=new Random(seed);
        double a=random.nextDouble()*Math.TAU,b=random.nextDouble()*Math.TAU;
        // Even diagonal neighbours differ by <= 2 after rounding (7/4 * 2 * .52).
        for(Pos p:board.cells().keySet()) {
            double h=(2+Math.sin(.52*p.x()+a)+Math.cos(.52*p.z()+b))/4;
            thickness.put(p,lowerLayers+min+(int)Math.round((max-min)*h));
        }
    }
    int layers(Pos p){return thickness.getOrDefault(p,0);}
    int cooldownTicks(){return cooldown;}
    boolean segmented(){return lowerLayers>0;}
    int holdTicks(){return hold;}
    // The key stays at board Y=0. Only the exposed level accepts input.
    int targetY(Pos p){return segmented() && layers(p)<=lowerLayers?-1:0;}
    int upper(int remaining){return Math.max(0,remaining-lowerLayers);}
    int lower(int remaining){return remaining<=lowerLayers?remaining:0;}

    // Publish only after the world transaction has committed.
    boolean harvest(Pos p,IntConsumer write) {
        int before=layers(p);
        if(before==0)return false;
        write.accept(before-1);
        thickness.put(p,before-1);
        return true;
    }
}
