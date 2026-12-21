package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.io.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Rotation;

/** Immutable sparse entries, sorted by chunk and then column. No BlockPos objects retained per voxel. */
final class SceneBlocks extends AbstractMap<BlockPos,BlockState> {
    // Inclusive bounds, carried through rotations without walking a multi-million block array.
    record Bounds(BlockPos low,BlockPos high){
        Bounds rotate(Rotation turn){
            var a=low.rotate(turn);var b=high.rotate(turn);
            return new Bounds(new BlockPos(Math.min(a.getX(),b.getX()),low.getY(),Math.min(a.getZ(),b.getZ())),
                new BlockPos(Math.max(a.getX(),b.getX()),high.getY(),Math.max(a.getZ(),b.getZ())));
        }
        boolean intersects(BlockPos origin,Bounds other,BlockPos offset){
            return origin.getX()+low.getX()<=offset.getX()+other.high.getX()
                && origin.getX()+high.getX()>=offset.getX()+other.low.getX()
                && origin.getY()+low.getY()<=offset.getY()+other.high.getY()
                && origin.getY()+high.getY()>=offset.getY()+other.low.getY()
                && origin.getZ()+low.getZ()<=offset.getZ()+other.high.getZ()
                && origin.getZ()+high.getZ()>=offset.getZ()+other.low.getZ();
        }
    }
    final Bounds bounds;
    private final long[] cells;
    private final BlockState[] palette;
    private final int size;
    private final Rotation turn,inverse;
    private SceneBlocks(long[] cells,int size,BlockState[] palette,Rotation turn,Bounds bounds){
        this.bounds=bounds;
        this.cells=cells;this.size=size;this.palette=palette;this.turn=turn;
        inverse=Rotation.values()[(4-turn.ordinal())%4];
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
        private int minX=8192,minY=4096,minZ=8192,maxX=-8192,maxY=-4096,maxZ=-8192;
        private boolean sorted=true;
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
            long value=key(x,y,z)|id;
            if(used>0&&cells[used-1]>value)sorted=false;
            cells[used++]=value;
            minX=Math.min(minX,x);minY=Math.min(minY,y);minZ=Math.min(minZ,z);
            maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);maxZ=Math.max(maxZ,z);
        }
        SceneBlocks optional()throws IOException{return used==0?null:build();}
        SceneBlocks build()throws IOException{
            if(used==0)throw new IOException("无可用方块");
            if(!sorted)Arrays.sort(cells,0,used);
            int count=1;
            for(int i=1;i<used;i++){
                if((cells[i]>>>16)!=(cells[count-1]>>>16))cells[count++]=cells[i];
                else if(cells[i]!=cells[count-1])throw new IOException("子区域冲突");
            }
            return new SceneBlocks(cells,count,ids.keySet().toArray(BlockState[]::new),Rotation.NONE,
                new Bounds(new BlockPos(minX,minY,minZ),new BlockPos(maxX,maxY,maxZ)));
        }
    }
    SceneBlocks rotate(Rotation by){
        if(by==Rotation.NONE)return this;
        var states=palette.clone();
        for(int i=0;i<states.length;i++)states[i]=states[i].rotate(by);
        return new SceneBlocks(cells,size,states,turn.getRotated(by),bounds.rotate(by));
    }
    BlockPos pos(int i){return at(i,BlockPos.ZERO);}
    BlockPos at(int i,BlockPos origin){
        long c=cells[i];
        int x=(int)((c>>47)<<4|((c>>33)&15))-8192;
        int y=(int)((c>>16)&8191)-4096;
        int z=(int)(((c>>37)&1023)<<4|((c>>29)&15))-8192;
        return switch(turn){
            case NONE->origin.offset(x,y,z);
            case CLOCKWISE_90->origin.offset(-z,y,x);
            case CLOCKWISE_180->origin.offset(-x,y,-z);
            case COUNTERCLOCKWISE_90->origin.offset(z,y,-x);
        };
    }
    // Cells of a column are contiguous in storage, even for rotated previews.
    SceneBlocks crop(BlockPos min,BlockPos max)throws IOException{
        var out=new Builder(256);
        int low=Math.max(min.getY(),-4096),high=Math.min(max.getY(),4095);
        for(int dx=0;dx<=max.getX()-min.getX()&&low<=high;dx++)
            for(int dz=0;dz<=max.getZ()-min.getZ();dz++){
                var p=min.offset(dx,0,dz).rotate(inverse);
                int x=p.getX(),z=p.getZ();
                if(x< -8192||x>=8192||z< -8192||z>=8192)continue;
                int i=Arrays.binarySearch(cells,0,size,key(x,low,z));
                if(i<0)i=-i-1;
                long end=key(x,high,z)|65535L;
                for(;i<size&&cells[i]<=end;i++){
                    int y=(int)((cells[i]>>16)&8191)-4096;
                    out.add(dx,y-min.getY(),dz,out.id(state(i)));
                }
            }
        return out.build();
    }
    int paletteSize(){return palette.length;}
    int index(int i){return (int)(cells[i]&65535);}
    BlockState state(int i){return palette[index(i)];}
    @Override public int size(){return size;}
    // Sorted columns allow deck selection without traversing the whole schematic.
    int visibleTop(int x,int z){
        var p=new BlockPos(x,0,z).rotate(inverse);
        long end=key(p.getX(),4095,p.getZ())|65535L;
        int i=Arrays.binarySearch(cells,0,size,end);
        if(i<0)i=-i-2;
        for(;i>=0&&(cells[i]>>>29)==(end>>>29);i--){
            var state=state(i);
            if(!state.isAir()&&!state.is(net.minecraft.world.level.block.Blocks.BARRIER))
                return (int)((cells[i]>>16)&8191)-4096;
        }
        return Integer.MIN_VALUE;
    }
    @Override public BlockState get(Object k){
        if(!(k instanceof BlockPos pos))return null;
        var p=pos.rotate(inverse);
        if(p.getX()< -8192||p.getX()>=8192||p.getZ()< -8192||p.getZ()>=8192||p.getY()< -4096||p.getY()>=4096)return null;
        long target=key(p.getX(),p.getY(),p.getZ());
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
