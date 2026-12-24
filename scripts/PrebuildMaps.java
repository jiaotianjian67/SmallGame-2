package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Offline only. Write new, isolated Anvil regions. Never open an existing world for writing. */
public class PrebuildMaps {
    static CompoundTag section(int y,BlockState[] cells){
        var tag=new CompoundTag();
        tag.putByte("Y",(byte)y);
        var biomes=new CompoundTag();
        var names=new ListTag();
        names.add(StringTag.valueOf("minecraft:the_void"));
        biomes.put("palette",names);tag.put("biomes",biomes);
        var ids=new LinkedHashMap<BlockState,Integer>();
        var values=new int[4096];
        for(int i=0;i<4096;i++){
            var state=cells[i]==null?Blocks.AIR.defaultBlockState():cells[i];
            values[i]=ids.computeIfAbsent(state,k->ids.size());
        }
        var states=new CompoundTag();
        var palette=new ListTag();
        for(var s:ids.keySet())palette.add(NbtUtils.writeBlockState(s));
        states.put("palette",palette);
        if(ids.size()>1){
            int bits=Math.max(4,32-Integer.numberOfLeadingZeros(ids.size()-1)),per=64/bits;
            long[] data=new long[(4095+per)/per];
            for(int i=0;i<4096;i++)data[i/per]|=(long)values[i]<<(i%per*bits);
            states.putLongArray("data",data);
        }
        tag.put("block_states",states);
        return tag;
    }
    static void chunk(RandomAccessFile file,int x,int z,ListTag sections,ListTag tiles)throws IOException{
        var tag=NbtUtils.addCurrentDataVersion(new CompoundTag());
        tag.putInt("xPos",x);tag.putInt("zPos",z);tag.putInt("yPos",-4);
        tag.putString("Status","minecraft:full");
        tag.putLong("LastUpdate",0);tag.putLong("InhabitedTime",0);
        tag.put("sections",sections);
        var structures=new CompoundTag();
        structures.put("starts",new CompoundTag());structures.put("References",new CompoundTag());
        tag.put("structures",structures);
        for(String key:List.of("block_entities","block_ticks","fluid_ticks","PostProcessing"))tag.put(key,new ListTag());
        tag.put("block_entities",tiles);
        var bytes=new ByteArrayOutputStream();
        try(var stream=new DataOutputStream(new DeflaterOutputStream(bytes))){NbtIo.write(tag,stream);}
        int count=(bytes.size()+5+4095)/4096;
        if(count>255)throw new IOException("区块过大");
        long start=file.length();
        file.seek(4*((x&31)+32*(z&31)));
        file.writeInt((int)(start/4096)<<8|count);
        file.seek(start);file.writeInt(bytes.size()+1);file.writeByte(2);file.write(bytes.toByteArray());
        file.setLength(start+4096L*count);
    }
    // Operator-only offline input. Never import command payloads, scheduled ticks or world UUIDs.
    static Map<Long,List<CompoundTag>> tiles(Path src,Properties props)throws IOException{
        var root=NbtIo.readCompressed(src,NbtAccounter.create(256L<<20));
        var regions=root.getCompoundOrEmpty("Regions");
        if(regions.size()!=1)throw new IOException("完整预建要求单区域");
        var r=regions.getCompoundOrEmpty(regions.keySet().iterator().next());
        if(!r.getListOrEmpty("Entities").isEmpty())throw new IOException("源含独立实体，需要单独验证");
        var off=Arrays.stream(props.getProperty("offset").split(" +")).mapToInt(Integer::parseInt).toArray();
        var result=new HashMap<Long,List<CompoundTag>>();
        for(var item:r.getListOrEmpty("TileEntities")){
            var t=(CompoundTag)item;
            int x=t.getInt("x").orElseThrow()+off[0],y=t.getInt("y").orElseThrow()+off[1]+160,z=t.getInt("z").orElseThrow()+off[2];
            if(t.getString("id").orElse("").equals("minecraft:command_block")){
                t.remove("Command");t.remove("LastOutput");t.remove("auto");t.remove("powered");
            }
            t.putInt("x",x);t.putInt("y",y);t.putInt("z",z);
            result.computeIfAbsent((long)(x>>4)<<32|((z>>4)&0xffffffffL),k->new ArrayList<>()).add(t);
        }
        return result;
    }
    static void write(Path dir,int plot,SceneBlocks blocks,Map<Long,List<CompoundTag>> data)throws IOException{
        var chunks=new TreeMap<Long,Map<Integer,BlockState[]>>();
        for(int i=0;i<blocks.size();i++){
            var p=blocks.pos(i);
            long key=(long)(p.getX()>>4)<<32|((p.getZ()>>4)&0xffffffffL);
            var section=chunks.computeIfAbsent(key,k->new TreeMap<>())
                .computeIfAbsent(p.getY()+160>>4,k->new BlockState[4096]);
            section[(p.getY()&15)*256+(p.getZ()&15)*16+(p.getX()&15)]=blocks.state(i);
        }
        var files=new HashMap<String,RandomAccessFile>();
        try{
            for(int slot=1;slot<=4;slot++){
                var center=Prebuilt.center(plot,slot);
                for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++){
                    var name=Prebuilt.region((center.getX()>>9)+dx,(center.getZ()>>9)+dz);
                    var file=new RandomAccessFile(Files.createFile(dir.resolve(name)).toFile(),"rw");
                    files.put(name,file);file.setLength(8192);
                }
            }
            for(var entry:chunks.entrySet()){
                var sections=new ListTag();
                entry.getValue().forEach((y,cells)->sections.add(section(y,cells)));
                for(int slot=1;slot<=4;slot++){
                    var center=Prebuilt.center(plot,slot);
                    int x=(center.getX()>>4)+(int)(entry.getKey()>>32);
                    int z=(center.getZ()>>4)+entry.getKey().intValue();
                    var tiles=new ListTag();
                    for(var original:data.getOrDefault(entry.getKey(),List.of())){
                        var tile=original.copy();
                        tile.putInt("x",original.getInt("x").orElseThrow()+center.getX());
                        tile.putInt("z",original.getInt("z").orElseThrow()+center.getZ());
                        tiles.add(tile);
                    }
                    chunk(files.get(Prebuilt.region(x>>5,z>>5)),x,z,sections,tiles);
                }
            }
        }finally{for(var f:files.values())f.close();}
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path root=Path.of(args[0]),out=Files.createDirectory(Path.of(args[1]));
        String game=args[2];int dim=Integer.parseInt(args[3]);
        if(!game.matches("[a-z0-9_-]{1,40}")||dim<1||dim>64||args.length<5)throw new IllegalArgumentException();
        var idx=Files.createDirectories(out.resolve("smallgame/prebuilt/"+game));
        var dir=Files.createDirectories(out.resolve("dimensions/smallgame/arena_"+dim+"/region"));
        for(int i=4;i<args.length;i++){
            String[] parts=args[i].split(":",2);
            int plot=Integer.parseInt(parts[0]);String id=parts[1];
            if(!id.matches("[a-z0-9_-]{1,40}"))throw new IllegalArgumentException();
            var text=Files.readString(root.resolve("maps/"+id+".properties"));
            var props=new Properties();props.load(new StringReader(text));
            String template=props.getProperty("template");
            if(!template.matches("[\\p{L}0-9_-]{1,48}"))throw new IllegalArgumentException();
            var model=Projection.read(root.resolve("templates/"+template+".litematic"));
            var copy=MapLibrary.compile(id,text,model,MapWater.read(root.resolve("maps"),id));
            if(!copy.large())throw new IllegalArgumentException("仅支持大型副本");
            write(dir,plot,Prebuilt.withDeck(copy.wet()),model.exact()?tiles(root.resolve("templates/"+template+".litematic"),props):Map.of());
            Files.writeString(idx.resolve(id+".properties"),"deck=2\ndimension="+dim+"\nplot="+plot+"\ngeometry="+copy.geometry()+"\n",StandardOpenOption.CREATE_NEW);
            int walls=0;
            for(int j=0;j<copy.wet().size();j++)if(copy.wet().state(j).is(Blocks.BARRIER))walls++;
            System.out.println(id+" plot="+plot+" blocks="+copy.wet().size()+" barriers="+walls);
        }
    }
}
