package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.IntConsumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Single match, server thread. The board footprint stays immutable even after excavation. */
final class Cover {
    private final int baseLayers;
    private final int cooldown,hold,lowerLayers,batch;
    private final Map<Pos,Integer> thickness=new HashMap<>();

    Cover(Board board,JsonObject config,long seed) {
        baseLayers=config.has("baseLayers")?config.get("baseLayers").getAsInt():0;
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
            thickness.put(p,baseLayers+lowerLayers+min+(int)Math.round((max-min)*h));
        }
    }
    int layers(Pos p){return thickness.getOrDefault(p,0);}
    int cooldownTicks(){return cooldown;}
    boolean segmented(){return lowerLayers>0;}
    int holdTicks(){return hold;}
    // The key stays at board Y=0. Only the exposed level accepts input.
    int targetY(Pos p){return baseLayers>0&&layers(p)<=baseLayers?-2:segmented()&&layers(p)<=lowerLayers+baseLayers?-1:0;}
    int upper(int remaining){return Math.max(0,remaining-lowerLayers-baseLayers);}
    int lower(int remaining){return remaining<=lowerLayers+baseLayers?Math.max(0,remaining-baseLayers):0;}
    int base(int remaining){return remaining<=baseLayers?remaining:0;}

    // Publish only after the world transaction has committed.
    boolean harvest(Pos p,IntConsumer write) {
        int before=layers(p);
        if(before==0)return false;
        // Never dig through to the bottom with a hit aimed one block higher.
        int after=Math.max(before>baseLayers?baseLayers:0,before-batch);
        write.accept(after);
        thickness.put(p,after);
        return true;
    }
}
