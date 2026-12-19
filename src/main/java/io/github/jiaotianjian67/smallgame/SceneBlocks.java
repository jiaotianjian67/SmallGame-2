package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.io.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Rotation;

/** Immutable sparse entries, sorted by chunk and then column. No BlockPos objects retained per voxel. */
final class SceneBlocks extends AbstractMap<BlockPos,BlockState> {
    private final long[] cells;
    private final BlockState[] palette;
    private final int size;
    private final Rotation turn;
    private SceneBlocks(long[] cells,int size,BlockState[] palette,Rotation turn){
        this.cells=cells;this.size=size;this.palette=palette;this.turn=turn;
    }
    private static long key(int x,int y,int z){
        if(x < -8192||x>=8192||z < -8192||z>=8192||y < -4096||y>=4096)
            throw new IllegalArgumentException("投影超出坐标范围");
        return ((long)((x+8192)>>4)<<47)|((long)((z+8192)>>4)<<37)
            |((long)(x&15)<<33)|((long)(z&15)<<29)|((long)(y+4096)<<16);
    }
    static final class Builder {
        private long[] cells;
        private int used;
        private final Map<BlockState,Integer> ids=new LinkedHashMap<>();
        Builder(int capacity){cells=new long[Math.clamp(capacity,16,Projection.MAX)];}
        int id(BlockState state){
            int i=ids.computeIfAbsent(state,k->ids.size());
            if(i>=65536)throw new IllegalArgumentException("状态过多");
            return i;
        }
        void add(int x,int y,int z,int id)throws IOException{
            if(used>=Projection.MAX)throw new IOException("有效格超限");
            if(used==cells.length)cells=Arrays.copyOf(cells,Math.min(Projection.MAX,used*2));
            cells[used++]=key(x,y,z)|id;
        }
        SceneBlocks build()throws IOException{
            if(used==0)throw new IOException("无可用方块");
            Arrays.sort(cells,0,used);
            int count=1;
            for(int i=1;i<used;i++){
                if((cells[i]>>>16)!=(cells[count-1]>>>16))cells[count++]=cells[i];
                else if(cells[i]!=cells[count-1])throw new IOException("子区域冲突");
            }
            return new SceneBlocks(cells,count,ids.keySet().toArray(BlockState[]::new),Rotation.NONE);
        }
    }
    SceneBlocks rotate(Rotation by){
        if(by==Rotation.NONE)return this;
        var states=palette.clone();
        for(int i=0;i<states.length;i++)states[i]=states[i].rotate(by);
        return new SceneBlocks(cells,size,states,turn.getRotated(by));
    }
    BlockPos pos(int i){
        long c=cells[i];
        return new BlockPos((int)((c>>47)<<4|((c>>33)&15))-8192,(int)((c>>16)&8191)-4096,
            (int)(((c>>37)&1023)<<4|((c>>29)&15))-8192).rotate(turn);
    }
    int paletteSize(){return palette.length;}
    int index(int i){return (int)(cells[i]&65535);}
    BlockState state(int i){return palette[index(i)];}
    @Override public int size(){return size;}
    @Override public BlockState get(Object k){
        if(!(k instanceof BlockPos pos))return null;
        var p=pos.rotate(Rotation.values()[(4-turn.ordinal())%4]);
        long target;
        try{target=key(p.getX(),p.getY(),p.getZ());}catch(IllegalArgumentException ex){return null;}
        int i=Arrays.binarySearch(cells,0,size,target);
        if(i<0)i=-i-1;
        return i<size&&(cells[i]&~65535L)==target?state(i):null;
    }
    @Override public boolean containsKey(Object k){return get(k)!=null;}
    @Override public Set<Entry<BlockPos,BlockState>> entrySet(){
        return new AbstractSet<>(){
            public int size(){return size;}
            public Iterator<Entry<BlockPos,BlockState>> iterator(){
                return new Iterator<>(){
                    int i;
                    public boolean hasNext(){return i<size;}
                    public Entry<BlockPos,BlockState> next(){
                        if(!hasNext())throw new NoSuchElementException();
                        return Map.entry(pos(i),state(i++));
                    }
                };
            }
        };
    }
}