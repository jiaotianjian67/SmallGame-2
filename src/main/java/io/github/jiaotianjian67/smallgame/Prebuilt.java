package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;

/** Server-owned permanent plots, disjoint from temporary leases and existing lobbies. */
final class Prebuilt {
    static final int WAIT_TICKS=100;
    static int deckY(SceneBlocks source){return source.bounds.high().getY()+2;}
    static BlockPos seat(int index){
        if(index<0||index>=24)throw new IllegalArgumentException("平台人数越界");
        return new BlockPos((index%6)*2-5,0,(index/6)*2-3);
    }
    static SceneBlocks withDeck(SceneBlocks source)throws IOException{
        var out=new SceneBlocks.Builder(source.size()+400);
        for(int i=0;i<source.size();i++){
            var p=source.pos(i);
            out.add(p.getX(),p.getY(),p.getZ(),out.id(source.state(i)));
        }
        int y=deckY(source),id=out.id(net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState());
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
            out.add(x,y,z,id);
            if(Math.max(Math.abs(x),Math.abs(z))==7)for(int h=1;h<=3;h++)out.add(x,y+h,z,id);
        }
        return out.build();
    }
    static BlockPos center(int index,int slot){
        if(index<1||index>1024||slot<1||slot>4)throw new IllegalArgumentException("预建区编号越界");
        return new BlockPos(slot*2048,160,8192+index*2048);
    }
    static String region(int x,int z){return "r."+x+"."+z+".mca";}
    static BlockPos find(Path world,String game,int dimension,int slot,MapLibrary.Copy map,boolean wet){
        Path dir=world.resolve("smallgame/prebuilt").resolve(game);
        if(Files.notExists(dir,LinkOption.NOFOLLOW_LINKS))return null;
        Path file=dir.resolve(map.entry().card().id()+".properties");
        try{
            if(Files.isSymbolicLink(dir)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>1024)
                throw new IOException("缺少预建索引");
            var p=new Properties();
            try(var in=Files.newInputStream(file)){p.load(in);}
            if(!"1".equals(p.getProperty("deck"))||!Integer.toString(dimension).equals(p.getProperty("dimension"))||
                !map.geometry().equals(p.getProperty("geometry"))||!wet&&map.wet()!=map.blocks())
                throw new IOException("维度或地图修订不匹配");
            var origin=center(Integer.parseInt(p.getProperty("plot")),slot);
            Path base=world.resolve("dimensions/smallgame/arena_"+dimension+"/region");
            for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++){
                var path=base.resolve(region((origin.getX()>>9)+dx,(origin.getZ()>>9)+dz));
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)<8192)
                    throw new IOException("区域不完整");
            }
            return origin;
        }catch(IOException|NumberFormatException e){
            throw new IllegalArgumentException("预建地图不可用，请核对地图索引、维度与区域文件",e);
        }
    }
}
