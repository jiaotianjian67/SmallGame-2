package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Pure one-layer layout generation. All offsets are relative to the room centre. */
final class RoundLayouts {
    private RoundLayouts() {}

    static Map<Pos,String> build(int size,List<String> palette,String pattern,String target,
                                 boolean sparse,Random random) {
        var colors=new ArrayList<>(palette);
        Collections.shuffle(colors,random);
        int n=colors.size(), selected=colors.indexOf(target), radius=size/2;
        Schema.check(selected>=0 && n<=Math.min(8,radius+1),"无效的目标或调色板");
        boolean swap=random.nextBoolean();
        int[] cells=new int[size*size], counts=new int[n];
        for(int i=0;i<cells.length;i++) {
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
        for(int i=0;i<cells.length;i++) {
            if(anchors.get(i)) cells[i]=selected;
            else if(sparse && n>1 && cells[i]==selected) cells[i]=(selected+1)%n;
            counts[cells[i]]++;
        }
        if(!sparse && n>1 && counts[selected]==anchors.cardinality()) {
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
