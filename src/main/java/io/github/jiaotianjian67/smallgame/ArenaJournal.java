package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** One append per new position/state pair, before world mutation. No registry numeric IDs on disk. */
final class ArenaJournal {
    record Cell(String dimension,long pos) {}
    static final class Entry {
        final String before;
        final Set<String> allowed=new HashSet<>();
        Entry(String before){this.before=before;}
        boolean owns(String current){return current.equals(before)||allowed.contains(current);}
    }
    private final Path path;
    final Map<Cell,Entry> entries=new LinkedHashMap<>();
    private final Map<BlockState,String> names=new IdentityHashMap<>();
    private RandomAccessFile out;
    private boolean dirty;
    private long offset;
    private final ByteArrayOutputStream bytes=new ByteArrayOutputStream(256);
    private final DataOutputStream data=new DataOutputStream(bytes);
    private final CRC32 checksum=new CRC32();
    ArenaJournal(Path path){this.path=path;}
    void read()throws IOException{
        if(Files.notExists(path))return;
        if(Files.size(path)>128L<<20)throw new IOException("场地日志过大");
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))){
            while(in.available()>0){
                int size=in.readUnsignedShort();
                byte[] record=new byte[size];in.readFully(record);
                var crc=new CRC32();crc.update(record);
                if(in.readInt()!=(int)crc.getValue())throw new IOException("日志校验失败");
                var data=new DataInputStream(new ByteArrayInputStream(record));
                var key=new Cell(data.readUTF(),data.readLong());
                String original=data.readUTF();
                var entry=entries.computeIfAbsent(key,k->new Entry(original));
                if(!entry.before.equals(original)||entries.size()>500000)throw new IOException("场地日志冲突");
                entry.allowed.add(data.readUTF());
                if(data.available()!=0)throw new IOException("场地日志格式错误");
            }
        }
    }
    void before(ServerLevel w,BlockPos pos,BlockState state){
        if(state.isAir())return;
        var key=new Cell(w.dimension().identifier().toString(),pos.asLong());
        String next=names.computeIfAbsent(state,Object::toString);
        var e=entries.get(key);
        if(e!=null&&e.allowed.contains(next))return;
        String old=e==null?names.computeIfAbsent(w.getBlockState(pos),Object::toString):e.before;
        try{append(key,old,next);}catch(IOException x){throw new UncheckedIOException(x);}
    }
    void append(Cell key,String old,String next)throws IOException{
        if(out==null){
            Files.createDirectories(path.getParent());
            out=new RandomAccessFile(path.toFile(),"rw");offset=out.length();out.seek(offset);
        }
        if(offset>=(128L<<20)-65540||entries.size()>=500000)throw new IOException("请空闲后 save-all flush");
        bytes.reset();data.writeShort(0);
        data.writeUTF(key.dimension);data.writeLong(key.pos);data.writeUTF(old);data.writeUTF(next);
        byte[] frame=Arrays.copyOf(bytes.toByteArray(),bytes.size()+4);
        int size=bytes.size()-2;
        if(size>65535)throw new IOException("日志记录超长");
        checksum.reset();checksum.update(frame,2,size);
        var buf=java.nio.ByteBuffer.wrap(frame);
        buf.putShort((short)size);buf.putInt(bytes.size(),(int)checksum.getValue());
        try{out.write(frame);offset+=frame.length;}
        catch(IOException ex){out.setLength(offset);out.seek(offset);throw ex;}
        dirty=true;
        entries.computeIfAbsent(key,k->new Entry(old)).allowed.add(next);
    }
    void sync()throws IOException{
        if(dirty){out.getChannel().force(false);dirty=false;}
    }
    void close()throws IOException{
        if(out!=null){sync();out.close();out=null;}
    }
    void checkpoint()throws IOException{
        close();Files.deleteIfExists(path);entries.clear();
    }
}
