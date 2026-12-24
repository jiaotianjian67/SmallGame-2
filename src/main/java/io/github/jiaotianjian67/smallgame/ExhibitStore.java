package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.function.Predicate;
import net.minecraft.nbt.*;
import net.minecraft.SharedConstants;
import io.github.jiaotianjian67.smallgame.Api.Pos;

/** 专用作品目录。独立于世界、模板及投影导入目录。每目录仅一个宿主实例。 */
public final class ExhibitStore {
    public record Entry(UUID match,int rank,long expiry,boolean permanent){}
    private final Path directory;
    private final Predicate<UUID> admin;
    private final Clock clock;
    private final long quota;
    public ExhibitStore(Path directory,Predicate<UUID> admin,Clock clock,long quota)throws IOException{
        check(quota>0&&quota<=1L<<30,"作品容量上限 1 GiB");
        this.directory=Files.createDirectories(directory);this.admin=admin;this.clock=clock;this.quota=quota;
    }
    private Path path(Entry e){
        return directory.resolve(e.match()+"_"+e.rank()+"_"+e.expiry()+(e.permanent()?".pin":".work"));
    }
    private List<Entry> entries()throws IOException{
        var list=new ArrayList<Entry>();
        try(var files=Files.newDirectoryStream(directory)){
            for(var f:files){
                String name=f.getFileName().toString();
                if(!name.matches("[a-f0-9-]{36}_[1-3]_[0-9]{1,19}\\.(work|pin)"))continue;
                check(Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS),"归档文件异常");
                String[] a=name.split("[_.]");
                var e=new Entry(UUID.fromString(a[0]),Integer.parseInt(a[1]),Long.parseLong(a[2]),a[3].equals("pin"));
                check(f.equals(path(e)),"归档索引异常");list.add(e);
            }
        }
        return list;
    }
    private boolean live(Entry e){return e.permanent()||clock.millis()<e.expiry();}
    public synchronized List<Entry> gallery(UUID op)throws IOException{
        check(admin.test(op),"仅管理员");
        return entries().stream().filter(this::live).sorted(Comparator.comparingLong(Entry::expiry).reversed().thenComparingInt(Entry::rank)).toList();
    }
    public synchronized Entry pin(UUID op,Entry e)throws IOException{
        check(gallery(op).contains(e),"作品不可用");
        if(e.permanent())return e;
        var pinned=new Entry(e.match(),e.rank(),e.expiry(),true);
        Files.move(path(e),path(pinned),StandardCopyOption.ATOMIC_MOVE);
        return pinned;
    }
    public synchronized byte[] export(UUID op,Entry e)throws IOException{
        check(gallery(op).contains(e)&&Files.size(path(e))<=8L<<20,"作品不可用");
        // 导出只保留原投影读取器认可的无执行数据方块。
        var root=NbtIo.readCompressed(path(e),NbtAccounter.create(32L<<20));
        var palette=root.getCompoundOrEmpty("Regions").getCompoundOrEmpty("Plot").getListOrEmpty("BlockStatePalette");
        for(int i=0;i<palette.size();i++){
            var block=Projection.state(palette.getCompoundOrEmpty(i));
            if(block==null||block.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
                palette.set(i,state("minecraft:stone"));
        }
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(root,out);return out.toByteArray();
    }
    public synchronized int expire()throws IOException{
        int n=0;
        for(var e:entries())if(!live(e)){Files.delete(path(e));n++;}
        return n;
    }
    public synchronized void save(BuildRound round)throws IOException{
        var winners=round.results().stream().limit(3).toList();
        expire();
        var existing=entries();long used=0;
        for(var e:existing)used+=Files.size(path(e));
        long expiry=clock.instant().plus(Duration.ofDays(round.days())).toEpochMilli();
        var pending=new LinkedHashMap<Entry,byte[]>();
        for(var r:winners){
            if(existing.stream().anyMatch(e->e.match().equals(round.match())&&e.rank()==r.rank()))continue;
            var bytes=encode(round.field.snapshot(r.owner()),clock.millis());
            check(bytes.length<=8L<<20&&(used+=bytes.length)<=quota,"作品容量不足，保留已有归档");
            pending.put(new Entry(round.match(),r.rank(),expiry,false),bytes);
        }
        for(var item:pending.entrySet()){
            var tmp=Files.createTempFile(directory,"exhibit-",".tmp");
            try{
                Files.write(tmp,item.getValue());
                Files.move(tmp,path(item.getKey()),StandardCopyOption.ATOMIC_MOVE);
            }finally{Files.deleteIfExists(tmp);}
        }
    }
    private static CompoundTag pos(int x,int y,int z){
        var t=new CompoundTag();t.putInt("x",x);t.putInt("y",y);t.putInt("z",z);return t;
    }
    private static CompoundTag state(String name){
        var tag=new CompoundTag();int start=name.indexOf('[');
        tag.putString("Name",start<0?name:name.substring(0,start));
        if(start>=0){
            var props=new CompoundTag();
            for(String kv:name.substring(start+1,name.length()-1).split(",")){
                var pair=kv.split("=");
                check(pair.length==2&&!props.contains(pair[0]),"方块属性错误");
                props.putString(pair[0],pair[1]);
            }
            tag.put("Properties",props);
        }
        return tag;
    }
    private static byte[] encode(Map<Pos,String> blocks,long now)throws IOException{
        boolean wide=blocks.keySet().stream().anyMatch(p->Math.abs(p.x())>13||Math.abs(p.z())>13||p.y()>32);
        int side=wide?64:27,height=wide?103:33,offset=side/2,volume=side*side*height;
        var palette=new LinkedHashMap<String,Integer>();palette.put(PlotField.AIR,0);
        int[] ids=new int[volume];
        for(var b:blocks.entrySet()){
            var p=b.getKey();
            ids[(p.y()*side+p.z()+offset)*side+p.x()+offset]=palette.computeIfAbsent(b.getValue(),k->palette.size());
        }
        int bits=Math.max(2,32-Integer.numberOfLeadingZeros(palette.size()-1));
        long[] words=new long[(bits*volume+63)/64];
        for(int i=0;i<volume;i++){
            int j=i*bits/64,s=i*bits%64;
            words[j]|=(long)ids[i]<<s;
            if(s+bits>64)words[j+1]|=(long)ids[i]>>>(64-s);
        }
        var tags=new ListTag();palette.keySet().forEach(v->tags.add(state(v)));
        var region=new CompoundTag();region.put("Position",pos(0,0,0));region.put("Size",pos(side,height,side));
        region.put("BlockStatePalette",tags);region.putLongArray("BlockStates",words);
        for(String name:List.of("Entities","TileEntities","PendingBlockTicks","PendingFluidTicks"))region.put(name,new ListTag());
        var regions=new CompoundTag();regions.put("Plot",region);
        var meta=new CompoundTag();meta.putString("Name","Plot");meta.putString("Author","Anonymous");
        meta.putString("Description","");meta.putInt("RegionCount",1);meta.putInt("TotalVolume",volume);
        meta.putInt("TotalBlocks",blocks.size());meta.put("EnclosingSize",pos(side,height,side));
        meta.putLong("TimeCreated",now);meta.putLong("TimeModified",now);
        var root=new CompoundTag();root.putInt("Version",6);root.putInt("SubVersion",1);
        root.putInt("MinecraftDataVersion",SharedConstants.getCurrentVersion().dataVersion().version());
        root.put("Metadata",meta);root.put("Regions",regions);
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(root,out);return out.toByteArray();
    }
}
