package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/** Reopen offline exports and compare every non-air cell with the compiled source. */
public class CheckPrebuilt {
    static int verify(Path region,int rx,int rz,BlockPos origin,SceneBlocks source,boolean played)throws IOException{
        int count=0;
        try(var file=new RandomAccessFile(region.resolve(Prebuilt.region(rx,rz)).toFile(),"r")){
            for(int i=0;i<1024;i++){
                file.seek(i*4L);
                int loc=file.readInt();
                if(loc==0)continue;
                file.seek((loc>>>8)*4096L);
                int size=file.readInt();
                if(size<=1||size>(loc&255)*4096-4||file.readByte()!=2)throw new IOException("区块头异常");
                byte[] body=new byte[size-1];file.readFully(body);
                CompoundTag root;
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(body)))){
                    root=NbtIo.read(in,NbtAccounter.create(16L<<20));
                }
                int x=rx*32+(i&31),z=rz*32+(i>>5);
                if(root.getInt("xPos").orElseThrow()!=x||root.getInt("zPos").orElseThrow()!=z)
                    throw new IOException("区块坐标异常 "+x+" "+z);
                boolean full="minecraft:full".equals(root.getString("Status").orElseThrow());
                if(!full&&!played)throw new IOException("区块未完成");
                var seen=new HashSet<Integer>();
                for(var raw:root.getListOrEmpty("sections")){
                    var section=(CompoundTag)raw;
                    int y=section.getByte("Y").orElseThrow();
                    if(!seen.add(y))throw new IOException("重复区段");
                    var states=section.getCompoundOrEmpty("block_states");
                    var list=states.getListOrEmpty("palette");
                    if(list.isEmpty())continue;
                    var palette=new BlockState[list.size()];
                    for(int k=0;k<palette.length;k++)palette[k]=NbtUtils.readBlockState(BuiltInRegistries.BLOCK,list.getCompoundOrEmpty(k));
                    var data=states.getLongArray("data").orElse(null);
                    int bits=Math.max(4,32-Integer.numberOfLeadingZeros(list.size()-1)),per=64/bits;
                    for(int j=0;j<4096;j++){
                        int index=list.size()==1?0:(int)(data[j/per]>>>(j%per*bits))&((1<<bits)-1);
                        var s=palette[index];
                        if(s.isAir())continue;
                        if(!full)throw new IOException("未完成区块内含方块");
                        var p=new BlockPos(x*16+(j&15),y*16+(j>>8),z*16+((j>>4)&15)).subtract(origin);
                        if(source.get(p)!=s)throw new IOException("区块内容不符 "+p+" "+s+" expected "+source.get(p));
                        count++;
                    }
                }
            }
        }
        return count;
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path root=Path.of(args[0]),world=Path.of(args[1]);
        String game=args[2];int dim=Integer.parseInt(args[3]);
        Path region=world.resolve("dimensions/smallgame/arena_"+dim+"/region");
        var occupied=new HashSet<BlockPos>();
        try(var files=Files.list(world.resolve("smallgame/prebuilt/"+game))){
            for(var path:files.sorted().toList()){
                String id=path.getFileName().toString().replace(".properties","");
                String text=Files.readString(root.resolve("maps/"+id+".properties"));
                var props=new Properties();props.load(new StringReader(text));
                String template=props.getProperty("template");
                if(!template.matches("[\\p{L}0-9_-]{1,48}"))throw new IllegalArgumentException();
                var model=Projection.read(root.resolve("templates/"+template+".litematic"));
                var map=MapLibrary.compile(id,text,model,MapWater.read(root.resolve("maps"),id));
                var expected=Prebuilt.withDeck(map.wet());
                for(int slot=1;slot<=4;slot++){
                    var origin=Prebuilt.find(world,game,dim,slot,map,true);
                    if(origin==null||!occupied.add(origin))throw new IOException("场区缺失或冲突");
                    int count=0;
                    for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++)
                        count+=verify(region,(origin.getX()>>9)+dx,(origin.getZ()>>9)+dz,origin,expected,args.length==5&&args[4].equals("--played"));
                    if(count!=expected.size())throw new IOException("格数不符 "+count+" expected "+expected.size());
                }
                System.out.println(id+" verified x4 "+map.wet().size());
            }
        }
        if(occupied.isEmpty())throw new IOException("未找到预建区");
    }
}
