package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** One search at choose time. Keep geometric coverage and the exact colour histogram. */
final class TargetDistance {
    private TargetDistance() {}
    record Result(Map<Pos,String> cells,BitSet common) {}

    static List<Integer> distances(Map<Pos,String> cells,String target,List<Foot> players){
        var result=new ArrayList<Integer>(players.size());
        for(var f:players){
            double nearest=Double.POSITIVE_INFINITY;
            for(var e:cells.entrySet())if(target.equals(e.getValue())){
                var p=e.getKey();
                double x=f.x()-p.x()-.5,z=f.z()-p.z()-.5;
                nearest=Math.min(nearest,x*x+z*z);
            }
            result.add((int)Math.floor(Math.sqrt(nearest)*1000+1e-8));
        }
        return result;
    }

    // Each line covers both edges within two cells, with gaps of at most five.
    // Size 9..25 needs 2..5 centres. At most C(9,5)=126 lines for one side.
    private static final Map<Integer,List<int[]>> LINES=new HashMap<>();
    static {
        for(int size=9;size<=25;size+=2){
            var lines=new ArrayList<int[]>();
            lines(size,new int[(size+4)/5],0,lines);
            LINES.put(size,lines);
        }
    }
    private static void lines(int size,int[] line,int i,List<int[]> out){
        int lo=Math.max(i==0?0:line[i-1]+1,size-3-5*(line.length-1-i));
        int hi=i==0?2:Math.min(size-1,line[i-1]+5);
        for(int x=lo;x<=hi;x++){
            line[i]=x;
            if(i+1==line.length)out.add(line.clone());
            else lines(size,line,i+1,out);
        }
    }

    static Result apply(int size,Map<Pos,String> base,String target,List<Foot> players,
                        int requested,BitSet common,Random random){
        int area=size*size;
        double[] scores=new double[area];
        var original=new BitSet(area);
        var positions=base.keySet().toArray(Pos[]::new);
        // RoundLayouts projects cells in z-major order. A player's origin is the
        // horizontal centre of the feet; a cell's coordinates are its low corner.
        for(int i=0;i<area;i++){
            var p=positions[i];
            if(target.equals(base.get(p)))original.set(i);
            double distance=Double.POSITIVE_INFINITY;
            for(var f:players){
                double x=f.x()-p.x()-.5,z=f.z()-p.z()-.5;
                distance=Math.min(distance,x*x+z*z);
            }
            scores[i]=Math.min(distance,requested*requested/100.0);
        }
        // An optimum can be unique. Rotate out an intersection that still
        // supports stationary feet; with <2 slack even a 2x2 gap can be
        // impossible, so use single cells on those boards.
        boolean corners=(size+4)/5*5-size>=2;
        if(!common.isEmpty()){
            int drop=common.nextSetBit(random.nextInt(area));
            if(drop<0)drop=common.nextSetBit(0);
            scores[drop]=-1;
            if(corners)scores[drop+1]=scores[drop+size]=scores[drop+size+1]=-1;
        }
        int count=original.cardinality();
        BitSet chosen=size%5==0 ? rigid(size,count,scores,random) : shifted(size,scores,random);
        if(chosen.cardinality()<count){
            var extra=new ArrayList<Integer>(area);
            for(int i=0;i<area;i++)if(!chosen.get(i))extra.add(i);
            Collections.shuffle(extra,random);
            extra.sort(Comparator.<Integer>comparingDouble(i->scores[i]).reversed()
                .thenComparing(i->!original.get(i)));
            for(int i:extra){
                chosen.set(i);
                if(chosen.cardinality()==count)break;
            }
        }
        var displaced=new ArrayDeque<String>();
        for(int i=0;i<area;i++)
            if(chosen.get(i)&&!original.get(i))displaced.add(base.get(positions[i]));
        var result=new LinkedHashMap<>(base);
        for(int i=0;i<area;i++){
            var p=positions[i];
            if(chosen.get(i)){
                result.put(p,target);
            }else if(original.get(i))result.put(p,displaced.remove());
        }
        var supported=chosen;
        if(corners){
            supported=new BitSet(area);
            for(int i=0;i<area-size;i++)if(i%size!=size-1 &&
                (chosen.get(i)||chosen.get(i+1)||chosen.get(i+size)||chosen.get(i+size+1)))supported.set(i);
        }
        if(!common.isEmpty())supported.and(common);
        return new Result(Collections.unmodifiableMap(result),supported);
    }

    // Compute the best worst-player distance for every possible row once.
    // A vertical line then picks independent horizontal rows, or vice versa.
    private static BitSet shifted(int size,double[] scores,Random random){
        var lines=LINES.get(size);
        BitSet best=null;
        double quality=-2;
        int ties=0;
        for(int axis=0;axis<2;axis++){
            int dx=axis==0?1:size,dz=axis==0?size:1;
            int[][] rows=new int[size][];
            double[] values=new double[size];
            Arrays.fill(values,-2);
            for(int z=0;z<size;z++){
                int equal=0;
                for(var line:lines){
                    double score=Double.POSITIVE_INFINITY;
                    for(int x:line)score=Math.min(score,scores[z*dz+x*dx]);
                    if(score<values[z])continue;
                    if(score>values[z])equal=0;
                    if(random.nextInt(++equal)==0){
                        values[z]=score;
                        rows[z]=line;
                    }
                }
            }
            for(var line:lines){
                double score=Double.POSITIVE_INFINITY;
                for(int z:line)score=Math.min(score,values[z]);
                if(score<quality)continue;
                if(score>quality)ties=0;
                if(random.nextInt(++ties)!=0)continue;
                quality=score;
                best=new BitSet(size*size);
                for(int z:line)for(int x:rows[z])best.set(z*dz+x*dx);
            }
        }
        return best;
    }

    // Perfect tilings have no slack. Reuse the existing split-row/offset
    // guarantees (including the two documented minimum-count exceptions).
    private static BitSet rigid(int size,int count,double[] scores,Random random){
        BitSet best=null;
        double quality=-2;
        for(int i=0;i<32;i++){
            var mask=RoundLayouts.coverage(size,count==size*size/25,random);
            double score=Double.POSITIVE_INFINITY;
            for(int j=mask.nextSetBit(0);j>=0;j=mask.nextSetBit(j+1))score=Math.min(score,scores[j]);
            if(score>quality){best=mask;quality=score;}
        }
        return best;
    }
}
