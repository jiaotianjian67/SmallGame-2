package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** One immutable footprint per match. Only coverage history changes between rounds. */
final class FloorMask {
    static final Set<String> TYPES=Set.of("square","circle","diamond","octagon");
    static boolean inside(String type,int r,int x,int z){
        int sum=Math.abs(x)+Math.abs(z);
        return Math.max(Math.abs(x),Math.abs(z))<=r&&switch(type){
            case "square" -> true;
            case "circle" -> ArenaGeometry.tile(x,z,r);
            case "diamond" -> sum<=r;
            case "octagon" -> sum<=Math.round(Math.sqrt(2)*r);
            default -> throw new IllegalArgumentException("未知场地轮廓");
        };
    }
    static String choose(JsonObject arena,long seed){
        if(!arena.has("shapePool"))return "square";
        var pool=arena.getAsJsonArray("shapePool");
        return pool.get(new SplittableRandom(seed).nextInt(pool.size())).getAsString();
    }
    final String type;
    final int side;
    final List<Pos> cells=new ArrayList<>();
    final List<int[]> groups=new ArrayList<>();
    private final int[] streak;
    private final Random rng;
    private final int[] rotate;

    FloorMask(String type,int side,long seed){
        this.type=type;
        this.side=side;
        rng=new Random(~seed);
        int r=side/2,n=(side+4)/5;
        var tiles=new TreeMap<Integer,List<Pos>>();
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++)if(inside(type,r,x,z)){
            var p=new Pos(x,0,z);
            cells.add(p);
            tiles.computeIfAbsent((z+r)*n/side*n+(x+r)*n/side,k->new ArrayList<>()).add(p);
        }
        streak=new int[side*side];
        rotate=new int[cells.size()];
        var indices=new int[side*side];
        for(int i=0;i<cells.size();i++)indices[index(cells.get(i))]=i;
        for(int i=0;i<cells.size();i++){
            var p=cells.get(i);
            rotate[i]=indices[index(new Pos(-p.z(),0,p.x()))];
        }
        // Permit anchors in adjacent partitions. A clipped one-cell partition
        // would otherwise force a permanent safe cell.
        for(var tile:tiles.values()){
            int[] options=new int[49];
            int count=0;
            outer:for(int i=0;i<cells.size();i++){
                var p=cells.get(i);
                for(var q:tile){
                    int x=p.x()-q.x(),z=p.z()-q.z();
                    if(x*x+z*z>13)continue outer;
                }
                options[count++]=i;
            }
            Schema.check(count>0,"轮廓无法覆盖");
            groups.add(Arrays.copyOf(options,count));
        }
    }

    private int index(Pos p){return (p.z()+side/2)*side+p.x()+side/2;}
    private int history(int k){
        int x=k%side,z=k/side;
        int h=0;
        for(int i=Math.max(0,x-1);i<=x;i++)
            for(int j=Math.max(0,z-1);j<=z;j++)h+=streak[i+j*side]*streak[i+j*side];
        return h;
    }
    Map<Pos,String> apply(Map<Pos,String> base,List<String> palette,String target,int reference,
                          int safe,int distance,List<Foot> players){
        int area=cells.size(), colors=palette.size();
        int count=safe<0?area/colors+1:Math.clamp(Math.round((double)safe*area/(reference*reference)),groups.size(),area/colors);
        var rank=new double[area];
        var chosen=new BitSet(area);
        for(int i=0;i<area;i++){
            var p=cells.get(i);
            double d=distance*distance/100.0;
            for(var f:players){
                double x=f.x()-p.x()-.5,z=f.z()-p.z()-.5;
                d=Math.min(d,x*x+z*z);
            }
            int h=history(index(p));
            rank[i]=d+(base.get(p).equals(target)?.25:0)+rng.nextDouble()-(h<=4?0:10000.0*h);
        }
        // Rotate the partition so clipped corner groups cannot force a fixed 2x2 support.
        for(var group:groups){
            for(int i=0;i<group.length;i++)group[i]=rotate[group[i]];
            int best=group[0];
            for(int i:group)if(rank[i]>rank[best])best=i;
            chosen.set(best);
        }
        var rest=new ArrayList<Integer>();
        for(int i=0;i<area;i++)if(!chosen.get(i))rest.add(i);
        rest.sort(Comparator.<Integer>comparingDouble(i->rank[i]).reversed());
        int need=count-chosen.cardinality();
        for(int i=0;i<need;i++)chosen.set(rest.get(i));
        var colorsLeft=new ArrayList<>(palette);
        colorsLeft.remove(target);
        var result=new LinkedHashMap<Pos,String>();
        var support=new BitSet(streak.length);
        int cursor=0;
        for(int i=0;i<area;i++){
            var p=cells.get(i);
            String color=base.get(p);
            if(chosen.get(i)){
                color=target;
                int k=index(p);
                for(int x=Math.max(0,k%side-1);x<=k%side;x++)
                    for(int z=Math.max(0,k/side-1);z<=k/side;z++)support.set(x+z*side);
            }else if(color.equals(target))color=colorsLeft.get(cursor++%colorsLeft.size());
            result.put(p,color);
        }
        for(int k=0;k<streak.length;k++)streak[k]=support.get(k)?Math.min(100,streak[k]+1):0;
        // Cropping rings can remove a colour entirely.
        var counts=new HashMap<String,Integer>();
        for(var v:result.values())counts.merge(v,1,Integer::sum);
        for(var color:colorsLeft)if(!counts.containsKey(color)){
            for(var e:result.entrySet())if(!target.equals(e.getValue())&&counts.get(e.getValue())>1){
                counts.merge(e.getValue(),-1,Integer::sum);
                e.setValue(color);counts.put(color,1);break;
            }
        }
        return Collections.unmodifiableMap(result);
    }
}
