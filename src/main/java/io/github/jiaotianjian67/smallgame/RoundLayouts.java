package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Pure one-layer layout generation. All offsets are relative to the room centre. */
final class RoundLayouts {
    private RoundLayouts() {}

    static Map<Pos,String> build(int size,List<String> palette,String pattern,String target,
                                 boolean sparse,Random random) {
        return generate(size,palette,pattern,target,sparse,null,random);
    }

    static Map<Pos,String> build(int size,List<String> palette,String pattern,String target,
                                 int safeCells,Random random) {
        int tiles=(size+4)/5;
        Schema.check(palette.size()>=2 && (safeCells==-1 ||
                safeCells>=tiles*tiles && safeCells<=size*size/palette.size()),"安全格数量越界或颜色不足");
        return generate(size,palette,pattern,target,false,safeCells,random);
    }

    private static Map<Pos,String> generate(int size,List<String> palette,String pattern,String target,
                                          boolean sparse,Integer safeCells,Random random) {
        var colors=new ArrayList<>(palette);
        Collections.shuffle(colors,random);
        int n=colors.size(), selected=colors.indexOf(target), radius=size/2;
        Schema.check(selected>=0 && n<=Math.min(8,radius+1),"无效的目标或调色板");
        boolean swap=random.nextBoolean();
        int[] cells=new int[size*size], counts=new int[n];
        boolean scatter=pattern.equals("scatter");
        if(!scatter) for(int i=0;i<cells.length;i++) {
            int x=i%size, z=i/size;
            int band=switch(pattern) {
                case "stripes" -> swap ? z : x;
                case "checker" -> x+(swap ? z : size-1-z);
                case "rings" -> Math.max(Math.abs(x-radius),Math.abs(z-radius));
                default -> throw new IllegalArgumentException("未知图案 "+pattern);
            };
            cells[i]=band%n;
        }

        // Balanced tiles of at most 5x5. The centre is <= sqrt(8) blocks from every cell.
        // Alternate even-width centres by a random bias so sparse rounds need not line up.
        int tiles=(size+4)/5;
        var anchors=new BitSet(cells.length);
        for(int row=0;row<tiles;row++) for(int col=0;col<tiles;col++) {
            int x=midpoint(col,size,tiles,random), z=midpoint(row,size,tiles,random);
            anchors.set(z*size+x);
        }
        if(scatter) {
            int wanted=cells.length/n;
            if(n==1)wanted=cells.length;
            else if(sparse)wanted=anchors.cardinality();
            else if(safeCells!=null)wanted=safeCells==-1?wanted+1:safeCells;
            // Reserve the anchors first, then shuffle a balanced bag for all other cells.
            var bag=new ArrayList<Integer>(cells.length-anchors.cardinality());
            for(int i=0;i<cells.length-wanted;i++)bag.add((selected+1+i%(n-1))%n);
            for(int i=anchors.cardinality();i<wanted;i++)bag.add(selected);
            Collections.shuffle(bag,random);
            for(int i=0,j=0;i<cells.length;i++)cells[i]=anchors.get(i)?selected:bag.get(j++);
            return project(size,colors,cells);
        }
        for(int i=0;i<cells.length;i++) {
            if(anchors.get(i)) cells[i]=selected;
            else if(sparse && n>1 && cells[i]==selected) cells[i]=(selected+1)%n;
            counts[cells[i]]++;
        }
        if(safeCells==null && !sparse && n>1 && counts[selected]==anchors.cardinality()) {
            // A narrow ring may coincide entirely with the anchors. Keep the normal
            // layout strictly denser than the sparse one even for that selection.
            int extra=anchors.nextClearBit(0);
            counts[cells[extra]]--;
            cells[extra]=selected;
            counts[selected]++;
            anchors.set(extra);
        }
        // An anchor can cover a unique colour (e.g. the centre of concentric rings).
        // Reassign only surplus non-anchor cells to keep the arena palette complete.
        int cursor=0;
        for(int color=0;color<n;color++) if(counts[color]==0) {
            while(anchors.get(cursor) || counts[cells[cursor]]<2) cursor++;
            counts[cells[cursor]]--;
            cells[cursor++]=color;
            counts[color]++;
        }
        if(safeCells!=null) {
            int wanted=safeCells==-1?Math.max(counts[selected],cells.length/n+1):safeCells;
            if(wanted!=counts[selected]) adjust(cells,counts,selected,anchors,wanted,random);
        }
        return project(size,colors,cells);
    }

    private static void adjust(int[] cells,int[] counts,int selected,BitSet anchors,int wanted,Random random) {
        boolean add=counts[selected]<wanted;
        var candidates=new ArrayList<Integer>();
        for(int i=0;i<cells.length;i++)
            if(!anchors.get(i) && (cells[i]!=selected)==add)candidates.add(i);
        Collections.shuffle(candidates,random);
        for(int i:candidates) {
            if(counts[selected]==wanted)return;
            int next=selected;
            if(add) {
                if(counts[cells[i]]==1)continue;
            } else {
                next=(selected+1)%counts.length;
                for(int j=0;j<counts.length;j++)
                    if(j!=selected && counts[j]<counts[next])next=j;
            }
            counts[cells[i]]--;
            cells[i]=next;
            counts[next]++;
        }
        Schema.check(counts[selected]==wanted,"无法满足安全格数量");
    }

    private static Map<Pos,String> project(int size,List<String> colors,int[] cells) {
        int radius=size/2;
        var result=new LinkedHashMap<Pos,String>();
        for(int i=0;i<cells.length;i++)
            result.put(new Pos(i%size-radius,0,i/size-radius),colors.get(cells[i]));
        return Collections.unmodifiableMap(result);
    }

    private static int midpoint(int index,int size,int tiles,Random random) {
        int first=index*size/tiles, end=(index+1)*size/tiles;
        return (first+end-1+random.nextInt(2))/2;
    }
}
