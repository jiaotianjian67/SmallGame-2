package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.IntConsumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Single match, server thread. The board footprint stays immutable even after excavation. */
final class Cover {
    private final Map<Pos,Integer> ice=new LinkedHashMap<>();
    private final Map<Pos,Integer> standing=new HashMap<>();
    private final Map<Pos,Integer> initial=new HashMap<>();
    final CoverPlan.Collapse collapse;
    void restore(Pos p){thickness.put(p,baseLayers+lowerLayers+8);}
    void vanish(Pos p){broken(p);thickness.remove(p);}
    private final int baseLayers;
    private final int cooldown,hold,lowerLayers,batch;
    private final Map<Pos,Integer> thickness=new HashMap<>();

    Cover(Board board,JsonObject config,long seed) {
        var plan=config.has("plan")?CoverPlan.parse(config.getAsJsonObject("plan")):null;
        collapse=plan!=null&&plan.schedule()!=null?new CoverPlan.Collapse(board,plan.schedule()):null;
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
        int hole=CoverPlan.refill(board.footprint());
        for(Pos p:board.cells().keySet()) {
            if(hole>0&&CoverPlan.distance(p)<=hole*hole)continue;
            double frequency=relief?.97:.52;
            double h=(2+Math.sin(frequency*p.x()+a)+Math.cos(frequency*p.z()+b))/4;
            thickness.put(p,baseLayers+lowerLayers+min+(int)Math.round((max-min)*h));
        }
        if(config.has("terrain"))terrain(board,config.getAsJsonObject("terrain"),random,plan!=null);
    }
    private static int height(JsonObject config,String name,Random rng){
        var pair=config.getAsJsonArray(name);
        return rng.nextInt(pair.get(0).getAsInt(),pair.get(1).getAsInt()+1);
    }
    // Elliptic ridges around an open centre. Leave an unraised spawn ring.
    private void terrain(Board board,JsonObject config,Random rng,boolean spread){
        int radius=board.radius(),ring=board.size()/3;
        int hills=spread?12:5+rng.nextInt(4);
        double phase=rng.nextDouble()*Math.TAU;
        for(int i=0;i<hills;i++){
            double angle=phase+(i+rng.nextDouble()*.45)*Math.TAU/hills;
            double cos=Math.cos(angle),sin=Math.sin(angle);
            int peak=height(config,"hills",rng);
            int distance=9+rng.nextInt(ring-16);
            if(spread){
                int edge=radius;
                while(edge>ring&&!board.cells().containsKey(new Pos((int)Math.round(edge*cos),0,(int)Math.round(edge*sin))))edge--;
                distance=switch(i%3){
                    case 0 -> rng.nextInt(9,ring/2+1);
                    case 1 -> rng.nextInt(ring/2+1,ring-3);
                    default -> rng.nextInt(ring+4,Math.max(ring+5,edge));
                };
            }
            double width=1.8+rng.nextDouble()*1.1;
            int cx=(int)Math.round(distance*cos),cz=(int)Math.round(distance*sin);
            for(int dx=-13;dx<=13;dx++)for(int dz=-13;dz<=13;dz++){
                int x=cx+dx,z=cz+dz;
                double d=Math.hypot(x,z);
                if(d<4||(spread?Math.abs(d-ring)<3:d>ring-3))continue;
                double u=(dx*cos+dz*sin)/1.65,v=(dz*cos-dx*sin)/width;
                double rise=Math.min(peak-Math.hypot(u,v),Math.min(d-4,Math.abs(ring-d)-3)*.65);
                if(rise<=0)continue;
                Pos p=new Pos(x,0,z);
                if(!thickness.containsKey(p))continue;
                thickness.merge(p,baseLayers+lowerLayers+8+(int)Math.round(8*rise),Math::max);
            }
        }
        for(int i=0;i<200&&ice.size()<radius/3;i++){
            int x=rng.nextInt(-radius,radius+1),z=rng.nextInt(-radius,radius+1);
            double d=Math.hypot(x,z);
            if(d>radius-3||d<6||Math.abs(d-ring)<3)continue;
            Pos p=new Pos(x,0,z);
            if(!thickness.containsKey(p)||upper(layers(p))>8||ice.keySet().stream().anyMatch(q->Math.hypot(x-q.x(),z-q.z())<5))continue;
            thickness.put(p,baseLayers+lowerLayers+8);
            ice.put(p,height(config,"spires",rng));
        }
        for(var p:thickness.keySet()){
            int h=height(p);
            if(h>0)initial.put(p,h);
        }
    }
    void reserve(Pos p){
        if(initial.remove(p)!=null){
            ice.remove(p);
            thickness.put(p,baseLayers+lowerLayers+8);
        }
    }
    boolean hasIce(){return !ice.isEmpty();}
    int ice(Pos p){return ice.getOrDefault(p,0);}
    boolean frozen(Pos p,int y){return y>0&&y<=ice(p);}
    void broken(Pos p){ice.remove(p);standing.remove(p);}
    List<Pos> stood(Set<Pos> feet){
        standing.keySet().retainAll(feet);
        var expired=new ArrayList<Pos>();
        for(var p:feet)if(ice(p)>0&&standing.merge(p,1,Integer::sum)>=40)expired.add(p);
        return expired;
    }
    int height(Pos p){return Math.max(0,(upper(layers(p))-1)/8)+ice(p);}
    int initial(Pos p){return initial.getOrDefault(p,0);}
    int layers(Pos p){return thickness.getOrDefault(p,0);}
    int cooldownTicks(){return cooldown;}
    boolean hasBase(){return baseLayers>0;}
    int restoredLayers(){return baseLayers+lowerLayers+8;}
    boolean segmented(){return lowerLayers>0;}
    int holdTicks(){return hold;}
    // The key stays at board Y=0. Only the exposed level accepts input.
    int targetY(Pos p){return height(p)>0?height(p):baseLayers>0&&layers(p)<=baseLayers?-2:segmented()&&layers(p)<=lowerLayers+baseLayers?-1:0;}
    int upper(int remaining){return Math.max(0,remaining-lowerLayers-baseLayers);}
    int lower(int remaining){return remaining<=lowerLayers+baseLayers?Math.max(0,remaining-baseLayers):0;}
    int base(int remaining){return remaining<=baseLayers?remaining:0;}

    // Publish only after the world transaction has committed.
    boolean harvest(Pos p,IntConsumer write) {
        int before=layers(p);
        if(before==0||ice(p)>0)return false;
        // Never dig through to the bottom with a hit aimed one block higher.
        int floor=height(p)>0?baseLayers+lowerLayers+8*height(p):before>baseLayers?baseLayers:0;
        int after=Math.max(floor,before-batch);
        write.accept(after);
        thickness.put(p,after);
        return true;
    }
}
