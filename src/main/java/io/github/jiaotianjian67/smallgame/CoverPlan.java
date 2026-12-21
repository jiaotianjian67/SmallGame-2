package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonObject;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Segmented cover only. All geometry is computed once, in local grid coordinates. */
record CoverPlan(List<String> shapes,int hole,Schedule schedule){
    static final Set<String> NAMES=Set.of("circle","ring","octagon","clover");
    record Schedule(int first,int interval,int steps,int warning,int radius){
        int target(int original,int stage){
            return original-((original-radius)*stage+steps-1)/steps;
        }
    }
    static CoverPlan parse(JsonObject o){
        keys(o,"shapes hole collapse fill");
        check(o.has("shapes")&&o.get("shapes").isJsonArray(),"shapes 需要轮廓数组");
        var pool=new LinkedHashSet<String>();
        for(var v:o.getAsJsonArray("shapes")){
            String name=text(v,12,"shapes");
            check(NAMES.contains(name)&&pool.add(name),"未知或重复的覆盖轮廓");
        }
        check(!pool.isEmpty(),"至少指定一个轮廓");
        boolean fill=o.has("fill");
        if(fill)check(o.get("fill").isJsonPrimitive()&&o.getAsJsonPrimitive("fill").isBoolean()&&o.get("fill").getAsBoolean()
            &&o.has("collapse")&&pool.contains("ring"),"fill 仅允许环形塌陷启用 true");
        int hole=pool.contains("ring")?exact(o,"hole",fill?6:1,fill?12:5):0;
        check(hole!=0||!o.has("hole"),"仅环形支持中心洞");
        Schedule schedule=null;
        if(o.has("collapse")){
            check(o.get("collapse").isJsonObject(),"collapse 须为对象");
            var c=o.getAsJsonObject("collapse");
            keys(c,"first interval steps warning radius");
            int first=exact(c,"first",100,12000),interval=exact(c,"interval",100,2400);
            int steps=exact(c,"steps",2,20),radius=exact(c,"radius",8,16);
            schedule=new Schedule(first,interval,steps,exact(c,"warning",20,Math.min(first,interval)-1),radius);
        }
        return new CoverPlan(List.copyOf(pool),hole,schedule);
    }
    static CoverPlan read(JsonObject arena){
        var cover=arena.getAsJsonObject("cover");
        return cover!=null&&cover.has("plan")?parse(cover.getAsJsonObject("plan")):null;
    }
    String choose(long seed,String previous){
        var choices=new ArrayList<>(shapes);
        if(choices.size()>1)choices.remove(previous!=null&&previous.startsWith("ring")?"ring":previous);
        var name=choices.get(new SplittableRandom(seed).nextInt(choices.size()));
        return name.equals("ring")?"ring"+hole:name;
    }
    static boolean special(String name){
        return name.equals("clover")||name.equals("octagon")||name.matches("ring([1-9]|1[0-2])");
    }
    static boolean outer(String name,int r,int x,int z){
        if(!ArenaGeometry.tile(x,z,r))return false;
        int a=Math.abs(x),b=Math.abs(z);
        return switch(name){
            case "octagon" -> Math.max(5*a+2*b,5*b+2*a)<=5*r;
            case "clover" -> 10*(a+b)+5*Math.min(a,b)<=14*r;
            default -> true;
        };
    }
    static boolean inside(String name,int r,int x,int z){
        return outer(name,r,x,z)&&(!name.startsWith("ring")||refill(name)>0||!ArenaGeometry.tile(x,z,name.charAt(4)-'0'));
    }
    static int refill(String name){
        int r=name.startsWith("ring")?Integer.parseInt(name.substring(4)):0;
        return r>5?r:0;
    }
    static int distance(Pos p){return p.x()*p.x()+p.z()*p.z();}
    static final class Collapse {
        private final Schedule spec;
        private final int original;
        final List<Pos> order;
        private final ArrayDeque<Pos> pending=new ArrayDeque<>();
        private final int hole;
        private int inner;
        private boolean ready(Pos p){return distance(p)>inner*inner||inner<0;}
        int cursor,stage,warningRadius,radius;
        private int announced;
        Collapse(Board b,Schedule schedule){
            spec=schedule;
            inner=hole=refill(b.footprint());
            if(hole>0)b.cells().keySet().stream().filter(p->distance(p)<=hole*hole)
                .sorted(Comparator.comparingInt(CoverPlan::distance).reversed()).forEach(pending::add);
            original=radius=warningRadius=b.radius();
            order=b.cells().keySet().stream().filter(p->distance(p)>spec.radius*spec.radius)
                .sorted(Comparator.comparingInt(CoverPlan::distance).reversed()).toList();
        }
        boolean outside(Pos p){return distance(p)>warningRadius*warningRadius;}
        boolean due(){return !pending.isEmpty()&&ready(pending.peek())||erasing();}
        private boolean erasing(){return cursor<order.size()&&distance(order.get(cursor))>radius*radius;}
        String advance(long elapsed){
            int step=(int)Math.clamp(Math.floorDiv(elapsed-spec.first,spec.interval)+1,0,spec.steps);
            int alert=(int)Math.clamp(Math.floorDiv(elapsed-spec.first+spec.warning,spec.interval)+1,0,spec.steps);
            warningRadius=spec.target(original,alert);
            String notice="";
            if(stage<step){
                stage=step;radius=spec.target(original,step);
                inner=step==spec.steps?-1:hole-hole*step/spec.steps;
                notice="外圈塌陷 "+step+"/"+spec.steps+" · 半径 "+radius;
            }
            if(announced<alert&&alert>step){
                long left=spec.first+(alert-1L)*spec.interval-elapsed;
                notice="⚠ "+((left+19)/20)+" 秒后塌陷 · 请进入半径 "+warningRadius+" 内";
            }
            announced=alert;
            return notice;
        }
        int drain(Cover cover,int budget,java.util.function.Consumer<Pos> erase){
            return drain(cover,budget,erase,p->true);
        }
        int drain(Cover cover,int budget,java.util.function.Consumer<Pos> erase,java.util.function.Predicate<Pos> restore){
            int used=0,n=0;
            for(int limit=Math.min(32,pending.size());n<limit&&used+3<=budget;n++){
                var p=pending.peek();
                if(!ready(p))break;
                if(distance(p)<=radius*radius&&cover.layers(p)==0){
                    if(!restore.test(p))break;
                    cover.restore(p);
                    used+=3;
                }
                pending.remove();
            }
            for(;n<64&&erasing();n++){
                var p=order.get(cursor);
                if(cover.layers(p)>0){
                    int cost=3+cover.height(p);
                    if(used+cost>budget)break;
                    erase.accept(p);
                    cover.vanish(p);
                    used+=cost;
                }
                cursor++;
            }
            return used;
        }
    }
}
