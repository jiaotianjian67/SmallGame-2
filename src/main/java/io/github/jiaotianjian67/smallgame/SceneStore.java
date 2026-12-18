package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

record SceneStore(String name,String dimension,String source,BlockPos origin,Map<BlockPos,BlockState> blocks) {
    private static class States {
        static final Map<String,BlockState> ALL=new HashMap<>();
        static {
            for(var b:BuiltInRegistries.BLOCK)
                for(var s:b.getStateDefinition().getPossibleStates())ALL.put(s.toString(),s);
        }
    }
    static BlockState decode(String key)throws IOException{
        var state=States.ALL.get(key);
        if(state==null)throw new IOException("方块状态不兼容");
        return state;
    }
    private static byte[] hash(byte[] b)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(b);}
        catch(Exception ex){throw new IOException(ex);}
    }
    void save(Path path)throws IOException{
        var buffer=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buffer)){
            out.writeUTF("SG1");out.writeUTF(dimension);out.writeUTF(source);out.writeLong(origin.asLong());
            var ids=new LinkedHashMap<BlockState,Integer>();
            for(var s:blocks.values())ids.computeIfAbsent(s,k->ids.size());
            out.writeInt(ids.size());
            for(var s:ids.keySet())out.writeUTF(s.toString());
            out.writeInt(blocks.size());
            for(var e:blocks.entrySet()){
                out.writeLong(e.getKey().asLong());out.writeInt(ids.get(e.getValue()));
            }
        }
        byte[] data=buffer.toByteArray();
        if(data.length+32>8<<20)throw new IOException("场景文件过大");
        var tmp=Files.createTempFile(path.getParent(),"scene-",".tmp");
        try{
            try(var file=new FileOutputStream(tmp.toFile())){
                file.write(hash(data));file.write(data);file.getChannel().force(true);
            }
            if(Files.exists(path))throw new IOException("场景名已存在");
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
    }
    static SceneStore load(String name,Path path)throws IOException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>8<<20)throw new IOException("场景文件异常");
        try(var file=Files.newInputStream(path)){
            byte[] sum=file.readNBytes(32),data=file.readAllBytes();
            if(!MessageDigest.isEqual(sum,hash(data)))throw new IOException("场景摘要不符");
            var in=new DataInputStream(new ByteArrayInputStream(data));
            if(!in.readUTF().equals("SG1"))throw new IOException("场景格式错误");
            String dimension=in.readUTF(),source=in.readUTF();
            var origin=BlockPos.of(in.readLong());
            int n=in.readInt();
            if(n<1||n>Projection.MAX)throw new IOException("场景调色板错误");
            var palette=new BlockState[n];
            for(int i=0;i<n;i++)palette[i]=decode(in.readUTF());
            int count=in.readInt();
            if(count<1||count>Projection.MAX)throw new IOException("场景大小错误");
            var blocks=new LinkedHashMap<BlockPos,BlockState>();
            for(int i=0;i<count;i++){
                var pos=BlockPos.of(in.readLong());int id=in.readInt();
                if(id<0||id>=n||blocks.put(pos,palette[id])!=null)throw new IOException("场景索引错误");
            }
            if(in.available()!=0)throw new IOException("场景尾部异常");
            return new SceneStore(name,dimension,source,origin,blocks);
        }
    }
}
