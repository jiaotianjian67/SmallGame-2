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
    private static MessageDigest digest()throws IOException{
        try{return MessageDigest.getInstance("SHA-256");}
        catch(Exception ex){throw new IOException(ex);}
    }
    void save(Path path)throws IOException{
        var tmp=Files.createTempFile(path.getParent(),"scene-",".tmp");
        try{
            var hash=digest();
            try(var file=new FileOutputStream(tmp.toFile())){
                file.write(new byte[32]);
                var out=new DataOutputStream(new BufferedOutputStream(new java.security.DigestOutputStream(file,hash),65536));
                encode(out);
                out.flush();
                if(file.getChannel().position()>128L<<20)throw new IOException("场景文件过大");
                file.getChannel().position(0);file.write(hash.digest());file.getChannel().force(true);
            }
            if(Files.exists(path))throw new IOException("场景名已存在");
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
    }
    private void encode(DataOutputStream out)throws IOException{
        out.writeUTF("SG1");out.writeUTF(dimension);out.writeUTF(source);out.writeLong(origin.asLong());
        var ids=new LinkedHashMap<BlockState,Integer>();
        if(blocks instanceof SceneBlocks packed){
            // SG1 uses first occurrence order, including after rotations that merge states.
            int[] remap=new int[packed.paletteSize()];
            Arrays.fill(remap,-1);
            for(int i=0;i<packed.size();i++){
                int key=packed.index(i);
                if(remap[key]<0)remap[key]=ids.computeIfAbsent(packed.state(i),k->ids.size());
                if(ids.size()==remap.length)break;
            }
            writePalette(out,ids);
            for(int i=0;i<packed.size();i++){
                out.writeLong(packed.pos(i).asLong());out.writeInt(remap[packed.index(i)]);
            }
        }else{
            for(var s:blocks.values())ids.computeIfAbsent(s,k->ids.size());
            writePalette(out,ids);
            for(var e:blocks.entrySet()){
                out.writeLong(e.getKey().asLong());out.writeInt(ids.get(e.getValue()));
            }
        }
    }
    private void writePalette(DataOutputStream out,Map<BlockState,Integer> ids)throws IOException{
        out.writeInt(ids.size());
        for(var s:ids.keySet())out.writeUTF(s.toString());
        out.writeInt(blocks.size());
    }
    static SceneStore load(String name,Path path)throws IOException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>128L<<20)throw new IOException("场景文件异常");
        try(var file=Files.newInputStream(path)){
            var hash=digest();
            byte[] sum=file.readNBytes(32);
            var in=new DataInputStream(new BufferedInputStream(new java.security.DigestInputStream(file,hash),65536));
            if(!in.readUTF().equals("SG1"))throw new IOException("场景格式错误");
            String dimension=in.readUTF(),source=in.readUTF();
            var origin=BlockPos.of(in.readLong());
            int n=in.readInt();
            if(n<1||n>65536)throw new IOException("场景调色板错误");
            var palette=new BlockState[n];
            for(int i=0;i<n;i++)palette[i]=decode(in.readUTF());
            int count=in.readInt();
            if(count<1||count>Projection.MAX)throw new IOException("场景大小错误");
            var blocks=new SceneBlocks.Builder(count);
            int[] remap=new int[n];
            for(int i=0;i<n;i++)remap[i]=blocks.id(palette[i]);
            for(int i=0;i<count;i++){
                var pos=BlockPos.of(in.readLong());int id=in.readInt();
                if(id<0||id>=n)throw new IOException("场景索引错误");
                blocks.add(pos.getX(),pos.getY(),pos.getZ(),remap[id]);
            }
            if(in.read()!=-1||!MessageDigest.isEqual(sum,hash.digest()))throw new IOException("场景摘要不符");
            var map=blocks.build();
            if(map.size()!=count)throw new IOException("场景格重复");
            return new SceneStore(name,dimension,source,origin,map);
        }
    }
}
