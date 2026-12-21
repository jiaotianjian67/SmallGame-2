package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.*;

/** Two passes on one immutable compressed input. Palette order in NBT is not significant. */
final class ProjectionInput {
    final Map<String,CompoundTag> regions=new LinkedHashMap<>();
    final byte[] bytes;
    private int version;
    private long words;
    interface Reader {void accept(String name,DataInputStream input,int count)throws IOException;}
    ProjectionInput(byte[] bytes)throws IOException{
        this.bytes=bytes;
        read(null);
        if(version<5||version>7||regions.isEmpty())throw new IOException("仅支持 litematic 5–7");
    }
    void read(Reader reader)throws IOException{
        var budget=NbtAccounter.create(48L<<20);
        try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes),65536){
            long remaining=512L<<20;
            public int read(byte[] b,int off,int length)throws IOException{
                int n=super.read(b,off,length);
                if(n>0&&(remaining-=n)<0)throw new IOException("解压超限");
                return n;
            }
        },65536))){
            if(in.readUnsignedByte()!=10)throw new IOException("根类型错误");
            in.readUTF();words=0;
            compound(in,budget,0,"",reader);
            if(in.read()!=-1)throw new IOException("投影尾部异常");
        }
    }
    private void compound(DataInputStream in,NbtAccounter budget,int depth,String region,Reader reader)throws IOException{
        Set<String> keys=new HashSet<>();
        for(int type;(type=in.readUnsignedByte())!=0;){
            String key=in.readUTF();
            if(key.length()>256||!keys.add(key)||keys.size()>256)throw new IOException("重复或过多字段");
            if(depth==0&&key.equals("Version")&&type==3)version=in.readInt();
            else if(depth==0&&key.equals("Regions")&&type==10)compound(in,budget,1,"",reader);
            else if(depth==1){
                if(type!=10||keys.size()>128)throw new IOException("区域无效");
                if(reader==null)regions.put(key,new CompoundTag());
                compound(in,budget,2,key,reader);
            }else if(depth==2&&key.equals("BlockStates")&&type==12){
                int count=in.readInt();
                if(count<1||(words+=count)>50000000)throw new IOException("方块数组超限");
                if(reader==null){
                    regions.get(region).putInt("words",count);
                    in.skipNBytes(count*8L);
                }else reader.accept(region,in,count);
            }else if(depth==2&&reader==null&&(key.equals("BlockStatePalette")||key.equals("Position")||key.equals("Size"))){
                regions.get(region).put(key,TagTypes.getType(type).load(in,budget));
            }else TagTypes.getType(type).skip(in,budget);
        }
    }
}