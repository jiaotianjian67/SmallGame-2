package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Local origin is the north-west corner of the target surface. */
final class LandingArena {
    enum Side { N,E,S,W }
    record Spawn(double x,double y,double z,float yaw) {}
    enum State { BUILDING, READY, CLEARING, CLEARED }
    interface Site {
        // Check height, protected bounds, chunks, shaft and headroom for the entire footprint.
        boolean ready(LandingArena plan);
        boolean place(Pos cell,boolean target);
        boolean undo(Pos cell);
        // Teleport only the owning seat. Clear velocity and fall distance without touching inventory.
        boolean reset(int seat,Spawn spawn);
    }
    final int size,height;
    final List<Pos> blocks;
    private final Site site;
    private int placed,wait;
    private long last=-1;
    private final BitSet moved=new BitSet();
    private State state=State.BUILDING;

    LandingArena(int size,int height,Site site) {
        if(size<3 || size>15 || size%2==0 || height<30 || height>50)
            throw new IllegalArgumentException("arena.landing 边长须为 3–15 奇数，高差 30–50");
        this.size=size;
        this.height=height;
        this.site=Objects.requireNonNull(site);
        blocks=geometry(size,height);
    }
    static List<Pos> geometry(int size,int height){
        return geometry(size,height,3);
    }
    static List<Pos> geometry(int size,int height,int width){
        return geometry(size,height,width,2);
    }
    static List<Pos> geometry(int size,int height,int width,int rows){
        if(rows<2||rows>4)throw new IllegalArgumentException("跳台深度越界");
        if(width<3||width>size)throw new IllegalArgumentException("跳台宽度越界");
        var list=new ArrayList<Pos>();
        for(int x=0;x<size;x++) for(int z=0;z<size;z++) list.add(new Pos(x,-1,z));
        int left=size/2-(width-1)/2;
        for(int i=left;i<left+width;i++) for(int depth=1;depth<=rows;depth++) {
            list.add(new Pos(i,height-1,-depth));
            list.add(new Pos(size+depth-1,height-1,i));
            list.add(new Pos(i,height-1,size+depth-1));
            list.add(new Pos(-depth,height-1,i));
        }
        return List.copyOf(list);
    }
    Spawn spawn(Side side) {
        double mid=size/2.0;
        return switch(side) {
            case N -> new Spawn(mid,height,-0.5,0);
            case E -> new Spawn(size+0.5,height,mid,90);
            case S -> new Spawn(mid,height,size+0.5,180);
            case W -> new Spawn(-0.5,height,mid,-90);
        };
    }
    void cancel(){ if(state!=State.CLEARED) state=State.CLEARING; }
    boolean reset(int seat,Side side,long tick) {
        if(seat<0 || seat>=32 || tick!=last || state!=State.READY || moved.get(seat) || !site.ready(this))
            return false;
        moved.set(seat);
        return site.reset(seat,spawn(side));
    }
    State step(long tick) {
        if(tick<=last || state==State.CLEARED) return state;
        last=tick;
        moved.clear();
        if(state!=State.CLEARING && !site.ready(this)) {
            if(++wait>=100) cancel();
            else return State.BUILDING;
        } else wait=0;
        for(int i=0;i<128;i++) {
            if(state==State.READY) break;
            if(state==State.CLEARING) {
                if(placed==0 || !site.undo(blocks.get(placed-1))) break;
                placed--;
            } else {
                Pos p=blocks.get(placed++);
                try {
                    if(!site.place(p,p.y()==-1)) { placed--; cancel(); break; }
                } catch(RuntimeException e) {
                    cancel();
                    throw e;
                }
                if(placed==blocks.size()) state=State.READY;
            }
        }
        if(state==State.CLEARING && placed==0) state=State.CLEARED;
        return state;
    }
}
