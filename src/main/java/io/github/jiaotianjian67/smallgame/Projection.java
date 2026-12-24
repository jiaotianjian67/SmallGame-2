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
record Projection(Map<BlockPos,BlockState> blocks,int skipped,SceneBlocks barriers,boolean exact) {
    Projection(Map<BlockPos,BlockState> blocks,int skipped,SceneBlocks barriers){this(blocks,skipped,barriers,false);}
    Projection(Map<BlockPos,BlockState> blocks,int skipped){this(blocks,skipped,null);}
    static final int MAX=10000000;
    private static int axis(CompoundTag p,String axis){
        int v=p.getInt(axis).orElseThrow();
        if(v < -2048||v>2048)throw new IllegalArgumentException("区域坐标越界");
        return v;
    }
    private static <T extends Comparable<T>> BlockState set(BlockState s,Property<T> p,String value){
        return s.setValue(p,p.getValue(value).orElseThrow());
    }
    static BlockState state(CompoundTag tag){return state(tag,false);}
    private static BlockState state(CompoundTag tag,boolean exact){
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
        if(s.isAir()||exact)return s;
        String name=id.getPath();
        if(s.hasBlockEntity()||!s.getFluidState().isEmpty()||s.isSignalSource()||s.is(Blocks.TNT)
                ||name.contains("portal")||name.contains("fire")||name.contains("piston")
                ||name.contains("redstone")||name.contains("sculk")||name.contains("tripwire")
                ||name.equals("observer")||name.equals("structure_void")||name.equals("barrier")
                ||name.equals("light")||name.equals("end_gateway"))return null;
        return s;
    }
    static int index(long[] words,int bits,int i){
        long bit=(long)i*bits;int offset=(int)(bit&63),word=(int)(bit>>>6);
        long value=words[word]>>>offset;
        if(offset+bits>64)value|=words[word+1]<<(64-offset);
        return (int)(value&((1L<<bits)-1));
    }
    static Projection read(Path path)throws IOException{
        long start=System.nanoTime();
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>32L<<20)throw new IOException("文件超限");
        byte[] bytes=Files.readAllBytes(path);
        Path stamp=path.resolveSibling(path.getFileName()+".static");
        boolean exact=Files.isRegularFile(stamp,LinkOption.NOFOLLOW_LINKS);
        if(exact)try{
            if(Files.size(stamp)>70||!Files.readString(stamp).trim().equals(HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))))
                throw new IOException("静态投影与预建摘要不符");
        }catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
        var input=new ProjectionInput(bytes);
        long total=0;
        for(var r:input.regions.values()){
            var size=r.getCompoundOrEmpty("Size");
            long count=Math.abs((long)axis(size,"x")*axis(size,"y")*axis(size,"z"));
            if(count==0||(total+=count)>260000000||!r.contains("words"))throw new IOException("体积或数组越界");
        }
        var blocks=new SceneBlocks.Builder((int)Math.min(total,65536));
        var barriers=new SceneBlocks.Builder(128);
        int barrier=barriers.id(Blocks.BARRIER.defaultBlockState());
        int[] skipped={0};
        input.read((key,in,words)->{
            var r=input.regions.get(key);
            var p=r.getCompoundOrEmpty("Position");var size=r.getCompoundOrEmpty("Size");
            int sx=axis(size,"x"),sy=axis(size,"y"),sz=axis(size,"z");
            int x=axis(p,"x")+Math.min(0,sx+1),y=axis(p,"y")+Math.min(0,sy+1),z=axis(p,"z")+Math.min(0,sz+1);
            int count=Math.abs(sx*sy*sz);
            var list=r.getListOrEmpty("BlockStatePalette");
            if(list.isEmpty()||list.size()>4096)throw new IOException("调色板越界");
            int[] palette=new int[list.size()];
            for(int i=0;i<palette.length;i++){
                var b=state(list.getCompoundOrEmpty(i),exact);
                palette[i]=b==null?("minecraft:barrier".equals(list.getCompoundOrEmpty(i).getString("Name").orElse(""))?-3:-2):b.isAir()?-1:blocks.id(b);
            }
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(list.size()-1));
            if(words!=((long)count*bits+63)/64)throw new IOException("索引长度错误");
            int width=Math.abs(sx),depth=Math.abs(sz),mask=(1<<bits)-1,left=0;
            long word=0;
            for(int i=0;i<count;i++){
                int index=(int)word;
                if(left<bits){
                    word=in.readLong();
                    index|=(int)(word<<left);
                    word>>>=bits-left;left+=64-bits;
                }else{word>>>=bits;left-=bits;}
                index&=mask;
                if(index>=palette.length)throw new IOException("调色板索引错误");
                int id=palette[index];
                if(id<=-2)skipped[0]++;
                if(id==-3)barriers.add(x+i%width,y+i/width/depth,z+i/width%depth,barrier);
                if(id>=0)blocks.add(x+i%width,y+i/width/depth,z+i/width%depth,id);
            }
        });
        var result=blocks.build();
        SmallGame.LOG.info("Projection volume={} blocks={} skipped={} ms={}",total,result.size(),skipped[0],(System.nanoTime()-start)/1000000);
        return new Projection(result,skipped[0],barriers.optional(),exact);
    }
}
