package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** A plot is never recycled implicitly, even when import is interrupted. */
final class StudioPlot {
    private final ServerLevel level;
    private final SceneBlocks cells;
    private final List<BlockPos> origins;
    private int count;
    private final BitSet placed=new BitSet();
    private boolean cleaning;
    private int limit;
    void clean(){
        check(origins.size()==1,"仅可清理编辑区");
        cleaning=true;limit=count;count=0;waiting=0;loading=null;
    }
    static StudioPlot recover(ServerLevel level,SceneStore log){
        var plot=new StudioPlot(level,(SceneBlocks)log.blocks(),List.of(log.origin()));
        plot.count=plot.cells.size();plot.placed.set(0,plot.count);plot.clean();
        return plot;
    }
    void persist(Path path)throws IOException{
        if(!cleaning||placed.isEmpty())return;
        var out=new SceneBlocks.Builder(placed.cardinality());
        for(int i=placed.nextSetBit(0);i>=0;i=placed.nextSetBit(i+1)){
            var pos=cells.pos(i);
            out.add(pos.getX(),pos.getY(),pos.getZ(),out.id(cells.state(i)));
        }
        new SceneStore("preview",level.dimension().identifier().toString(),"studio",origins.getFirst(),out.build()).save(path);
    }
    private int total(){return cleaning?limit:cells.size()*origins.size();}
    private CompletableFuture<?> loading;
    private int waiting;
    StudioPlot(ServerLevel level,SceneBlocks cells,List<BlockPos> origins){
        this.level=level;this.cells=cells;this.origins=List.copyOf(origins);
    }
    static BlockPos studio(int plot){return Prebuilt.center(plot,4).offset(2048,0,0);}
    static List<BlockPos> rooms(int plot){
        return List.of(Prebuilt.center(plot,1),Prebuilt.center(plot,2),Prebuilt.center(plot,3),Prebuilt.center(plot,4));
    }
    static int reserve(Path root,int dimension,String id)throws IOException{
        var folder=root.resolve("workshop");
        Files.createDirectories(folder);
        check(!Files.isSymbolicLink(folder),"编辑目录禁止链接");
        var base=root.getParent().resolve("dimensions/smallgame/arena_"+dimension);
        outer:for(int i=64;i<=1024;i++){
            var lock=folder.resolve(dimension+"-"+i+".reserved");
            if(Files.exists(lock,LinkOption.NOFOLLOW_LINKS))continue;
            var origins=new ArrayList<>(rooms(i));origins.add(studio(i));
            for(var pos:origins)for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)for(var sub:List.of("region","entities","poi")){
                var f=base.resolve(sub).resolve(Prebuilt.region((pos.getX()>>9)+x,(pos.getZ()>>9)+z));
                if(!Files.notExists(f,LinkOption.NOFOLLOW_LINKS))continue outer;
            }
            Files.writeString(lock,id,StandardOpenOption.CREATE_NEW);
            return i;
        }
        throw new IOException("没有空闲的独立编辑区");
    }
    String progress(){return count+" / "+total();}
    boolean step(boolean playing){
        if(loading!=null){
            check(++waiting<=600,"区块加载超时，未发布");
            if(!loading.isDone())return false;
            loading.join();loading=null;
        }
        long end=System.nanoTime()+(playing?350000:1500000);
        int total=total();
        for(int n=0;n<(playing?128:1024)&&count<total&&(n==0||System.nanoTime()<end);n++){
            if(cleaning){
                count=placed.nextSetBit(count);
                if(count<0){count=total;break;}
            }
            int index=count%cells.size();
            var at=cells.at(index,origins.get(count/cells.size()));
            Arenas.check(level,at);
            var chunks=level.getChunkSource();
            if(chunks.getChunkNow(at.getX()>>4,at.getZ()>>4)==null){
                loading=chunks.getChunkFuture(at.getX()>>4,at.getZ()>>4,ChunkStatus.FULL,true);
                return false;
            }
            waiting=0;
            var wanted=cells.state(index);
            var actual=level.getBlockState(at);
            if(cleaning){
                if(actual==wanted&&level.getBlockEntity(at)==null)
                    Arenas.put(level,at,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),Arenas.COPY_FLAGS);
                placed.clear(index);
            }else if(actual!=wanted){
                check(actual.isAir(),"独立区域已有方块，停止写入 "+at.toShortString());
                Arenas.put(level,at,wanted,Arenas.COPY_FLAGS);
                if(origins.size()==1)placed.set(index);
            }
            count++;
        }
        return count==total;
    }
    static void publish(Path root,String game,String id,int dimension,int plot,String text,MapLibrary.Copy map)throws IOException{
        var maps=root.resolve("maps");
        var indexes=root.resolve("prebuilt").resolve(game);
        Files.createDirectories(maps);
        check(!Files.isSymbolicLink(maps),"地图目录禁止链接");
        var target=maps.resolve(id+".properties");
        check(Files.notExists(target,LinkOption.NOFOLLOW_LINKS),"同名地图已存在");
        check(MapWater.read(maps,id).isEmpty(),"存在同名水域文件");
        try(var paths=Files.list(maps)){
            check(paths.filter(f->f.toString().endsWith(".properties")).count()<32,"地图数量已满");
        }
        if(map.large()||map.prebuilt()){
            Files.createDirectories(root.resolve("prebuilt"));
            check(!Files.isSymbolicLink(root.resolve("prebuilt")),"预建目录禁止链接");
            Files.createDirectories(indexes);
            check(!Files.isSymbolicLink(indexes),"索引目录禁止链接");
            var index=indexes.resolve(id+".properties");
            String meta="deck=2\ndimension="+dimension+"\nplot="+plot+"\ngeometry="+map.geometry()+"\n";
            if(Files.notExists(index,LinkOption.NOFOLLOW_LINKS))create(index,meta);
            else check(Files.isRegularFile(index,LinkOption.NOFOLLOW_LINKS)&&Files.size(index)<1024&&Files.readString(index).equals(meta),"同名索引冲突");
            for(int slot=1;slot<=4;slot++)Prebuilt.lookup(root.getParent(),game,dimension,slot,map,true);
        }
        create(target,text);
    }
    private static void create(Path file,String text)throws IOException{
        var temp=Files.createTempFile(file.getParent(),"publish-",".tmp");
        try{Files.writeString(temp,text);Files.move(temp,file);}
        finally{Files.deleteIfExists(temp);}
    }
}
