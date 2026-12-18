package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Immutable template in projection-origin coordinates. Never load entities, ticks or block entity payloads. */
record Projection(Map<BlockPos,BlockState> blocks,int skipped) {
    static final int MAX=100000;
    private static int axis(CompoundTag p,String axis){
        int v=p.getInt(axis).orElseThrow();
        if(v < -2048||v>2048)throw new IllegalArgumentException("区域坐标越界");
        return v;
    }
    private static <T extends Comparable<T>> BlockState set(BlockState s,Property<T> p,String value){
        return s.setValue(p,p.getValue(value).orElseThrow());
    }
    private static BlockState state(CompoundTag tag){
        var id=Identifier.parse(tag.getString("Name").orElseThrow());
        if(!id.getNamespace().equals("minecraft")||!BuiltInRegistries.BLOCK.containsKey(id))
            throw new IllegalArgumentException("未知方块 "+id);
        var block=BuiltInRegistries.BLOCK.getValue(id);
        var s=block.defaultBlockState();
        var props=tag.getCompoundOrEmpty("Properties");
        for(String key:props.keySet()){
            var p=block.getStateDefinition().getProperty(key);
            if(p==null)throw new IllegalArgumentException("未知属性 "+key);
            s=set(s,p,props.getString(key).orElseThrow());
        }
        if(s.isAir())return s;
        String name=id.getPath();
        if(s.hasBlockEntity()||!s.getFluidState().isEmpty()||s.isSignalSource()||s.is(Blocks.TNT)
                ||name.contains("portal")||name.contains("fire")||name.contains("piston")
                ||name.contains("redstone")||name.contains("sculk")||name.contains("tripwire")
                ||name.equals("observer")||name.equals("structure_void")||name.equals("barrier")
                ||name.equals("light")||name.equals("end_gateway"))return null;
        return s;
    }
    static int index(long[] words,int bits,int i){
        int bit=i*bits, offset=bit&63, word=bit>>>6;
        long value=words[word]>>>offset;
        if(offset+bits>64)value|=words[word+1]<<(64-offset);
        return (int)(value&((1L<<bits)-1));
    }
    static Projection read(Path path)throws IOException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>8L<<20)throw new IOException("文件超限");
        var root=NbtIo.readCompressed(path,NbtAccounter.create(32L<<20));
        int version=root.getIntOr("Version",0);
        if(version<5||version>7)throw new IOException("仅支持 litematic 5–7");
        var regions=root.getCompoundOrEmpty("Regions");
        if(regions.keySet().size()>128)throw new IOException("区域过多");
        int total=0, skipped=0;
        Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
        for(String key:regions.keySet()){
            var r=regions.getCompoundOrEmpty(key);
            var p=r.getCompoundOrEmpty("Position");var size=r.getCompoundOrEmpty("Size");
            int sx=axis(size,"x"),sy=axis(size,"y"),sz=axis(size,"z");
            int x=axis(p,"x")+Math.min(0,sx+1),y=axis(p,"y")+Math.min(0,sy+1),z=axis(p,"z")+Math.min(0,sz+1);
            long count=Math.abs((long)sx*sy*sz);
            if(count==0||count+total>2000000)throw new IOException("体积越界");
            total+=count;
            var list=r.getListOrEmpty("BlockStatePalette");
            if(list.isEmpty()||list.size()>4096)throw new IOException("调色板越界");
            var palette=new BlockState[list.size()];
            for(int i=0;i<palette.length;i++)palette[i]=state(list.getCompoundOrEmpty(i));
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(list.size()-1));
            long[] words=r.getLongArray("BlockStates").orElseThrow();
            if(words.length!=(count*bits+63)/64)throw new IOException("索引长度错误");
            int width=Math.abs(sx),depth=Math.abs(sz);
            for(int i=0;i<count;i++){
                int id=index(words,bits,i);
                if(id>=palette.length)throw new IOException("调色板索引错误");
                var s=palette[id];
                if(s==null){skipped++;continue;}
                if(s.isAir())continue;
                var at=new BlockPos(x+i%width,y+i/width/depth,z+i/width%depth);
                var prev=blocks.putIfAbsent(at,s);
                if(prev!=null&&prev!=s)throw new IOException("子区域冲突");
                if(blocks.size()>MAX)throw new IOException("有效方块超过十万");
            }
        }
        if(blocks.isEmpty())throw new IOException("无可用方块");
        return new Projection(Collections.unmodifiableMap(blocks),skipped);
    }
}
