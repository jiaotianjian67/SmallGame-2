package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Air-only leases. One bounded frame per batch, never a heap entry per map voxel. */
final class CopyJournal {
    record Cell(String world,BlockPos at,BlockState state){}
    private final Path path;
    private RandomAccessFile out;
    private DataInputStream in;
    private final Deque<Cell> pending=new ArrayDeque<>();
    private boolean dirty;
    private static final long LIMIT=512L<<20;
    CopyJournal(Path path){this.path=path;}
    void open()throws IOException{
        if(Files.notExists(path))return;
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>LIMIT)throw new IOException("大型副本日志无效");
        in=new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
    }
    Cell next()throws IOException{
        if(!pending.isEmpty())return pending.removeFirst();
        if(in==null)return null;
        if(in.available()==0){in.close();in=null;return null;}
        int size=in.readInt();
        if(size<=0||size>1048576)throw new IOException("副本帧越界");
        byte[] body=new byte[size];in.readFully(body);
        var crc=new CRC32();crc.update(body);
        if((int)crc.getValue()!=in.readInt())throw new IOException("副本帧校验失败");
        var data=new DataInputStream(new ByteArrayInputStream(body));
        var world=data.readUTF();
        int count=data.readUnsignedShort(),n=data.readUnsignedShort();
        if(count<1||count>1024||n<1||n>count)throw new IOException("副本批次无效");
        var palette=new BlockState[n];
        for(int i=0;i<n;i++)palette[i]=SceneStore.decode(data.readUTF());
        for(int i=0;i<count;i++){
            var at=BlockPos.of(data.readLong());int key=data.readUnsignedShort();
            if(key>=n)throw new IOException("副本状态无效");
            pending.add(new Cell(world,at,palette[key]));
        }
        if(data.available()!=0)throw new IOException("副本帧尾部异常");
        return pending.removeFirst();
    }
    void before(String world,BlockPos center,SceneBlocks map,int start,int end)throws IOException{
        if(start<0||end>map.size()||end<=start||end-start>1024)throw new IOException("副本批次超限");
        var ids=new LinkedHashMap<BlockState,Integer>();
        for(int i=start;i<end;i++)ids.computeIfAbsent(map.state(i),k->ids.size());
        var bytes=new ByteArrayOutputStream(16384);
        var data=new DataOutputStream(bytes);
        data.writeUTF(world);data.writeShort(end-start);data.writeShort(ids.size());
        for(var s:ids.keySet())data.writeUTF(s.toString());
        for(int i=start;i<end;i++){
            data.writeLong(map.at(i,center).asLong());data.writeShort(ids.get(map.state(i)));
        }
        var body=bytes.toByteArray();var crc=new CRC32();crc.update(body);
        if(out==null){
            if(Files.isSymbolicLink(path))throw new IOException("禁止日志链接");
            out=new RandomAccessFile(path.toFile(),"rw");out.seek(out.length());
        }
        long offset=out.getFilePointer();
        if(body.length>1048576||offset+body.length+8>LIMIT)throw new IOException("副本日志已满，请空闲后 save-all flush");
        try{out.writeInt(body.length);out.write(body);out.writeInt((int)crc.getValue());dirty=true;}
        catch(IOException ex){out.setLength(offset);out.seek(offset);throw ex;}
    }
    void sync()throws IOException{if(dirty){out.getChannel().force(false);dirty=false;}}
    void close()throws IOException{
        if(in!=null){in.close();in=null;}
        if(out!=null){sync();out.close();out=null;}
    }
    void checkpoint()throws IOException{close();Files.deleteIfExists(path);}
}
