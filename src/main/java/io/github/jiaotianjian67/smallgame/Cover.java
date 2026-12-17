package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.IntConsumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Single match, server thread. The board footprint stays immutable even after excavation. */
final class Cover {
    private final int cooldown,hold,lowerLayers,batch;
    private final Map<Pos,Integer> thickness=new HashMap<>();

    Cover(Board board,JsonObject config,long seed) {
        lowerLayers=config.has("lowerLayers")?config.get("lowerLayers").getAsInt():0;
        batch=config.has("layersPerHarvest")?config.get("layersPerHarvest").getAsInt():1;
        hold=segmented()?config.get("holdTicks").getAsInt():0;
        cooldown=segmented()?0:config.get("cooldownTicks").getAsInt();
        int min=config.get("min").getAsInt(),max=config.get("max").getAsInt();
        var random=new Random(seed);
        double a=random.nextDouble()*Math.TAU,b=random.nextDouble()*Math.TAU;
        boolean relief=config.has("relief")&&config.get("relief").getAsBoolean();
        // Bound cardinal steps to two layers, even at maximum relief.
        for(Pos p:board.cells().keySet()) {
            double frequency=relief?.97:.52;
            double h=(2+Math.sin(frequency*p.x()+a)+Math.cos(frequency*p.z()+b))/4;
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
        int after=Math.max(0,before-batch);
        write.accept(after);
        thickness.put(p,after);
        return true;
    }
}
