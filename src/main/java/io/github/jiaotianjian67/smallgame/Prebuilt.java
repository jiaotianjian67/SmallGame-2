package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;

/** Server-owned permanent plots, disjoint from temporary leases and existing lobbies. */
final class Prebuilt {
    static final int WAIT_TICKS=100;
    private static final List<BlockPos> offsets=new ArrayList<>();
    static {
        for(int x=-24;x<=24;x++)for(int z=-24;z<=24;z++)offsets.add(new BlockPos(x,0,z));
        offsets.sort(Comparator.comparingDouble(p->p.distSqr(BlockPos.ZERO)));
    }
    static BlockPos deck(SceneBlocks source){
        int[][] tops=new int[63][63];
        for(int x=0;x<63;x++)for(int z=0;z<63;z++)tops[x][z]=source.visibleTop(x-31,z-31);
        outer:for(var c:offsets){
            int x=c.getX()+31,z=c.getZ()+31,top=Integer.MIN_VALUE;
            for(int i=x-7;i<=x+7;i++)for(int j=z-7;j<=z+7;j++)top=Math.max(top,tops[i][j]);
            if(top==Integer.MIN_VALUE||top>135)continue;
            for(int i=0;i<24;i++){
                var seat=seat(i);
                if(tops[x+seat.getX()][z+seat.getZ()]<top-10)continue outer;
            }
            var base=c.above(top+20);
            for(int i=-7;i<=7;i++)for(int j=-7;j<=7;j++)for(int h=0;h<5;h++)
                if(source.containsKey(base.offset(i,h,j)))continue outer;
            return base;
        }
        // Tiny scenes without a full 24-seat footprint retain a safe overhead fallback.
        if(source.bounds.high().getX()-source.bounds.low().getX()<14||source.bounds.high().getZ()-source.bounds.low().getZ()<14)
            return new BlockPos(0,source.bounds.high().getY()+20,0);
        throw new IllegalArgumentException("找不到净空且距地面 20 至 30 格的准备平台");
    }
    static Set<BlockPos> footprint(BlockPos base){
        var cells=new LinkedHashSet<BlockPos>();
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
            cells.add(base.offset(x,0,z));
            if(Math.max(Math.abs(x),Math.abs(z))==7)for(int h=1;h<=3;h++)cells.add(base.offset(x,h,z));
        }
        return cells;
    }
    static BlockPos seat(int index){
        if(index<0||index>=32)throw new IllegalArgumentException("平台人数越界");
        // Fill gaps inside the original footprint without relocating any existing deck.
        if(index>=24)return new BlockPos((index%4)*2-4,0,index<28?-2:2);
        return new BlockPos((index%6)*2-5,0,(index/6)*2-3);
    }
    static SceneBlocks withDeck(SceneBlocks source)throws IOException{
        var out=new SceneBlocks.Builder(source.size()+400);
        for(int i=0;i<source.size();i++){
            var p=source.pos(i);
            out.add(p.getX(),p.getY(),p.getZ(),out.id(source.state(i)));
        }
        int id=out.id(net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState());
        for(var p:footprint(deck(source)))out.add(p.getX(),p.getY(),p.getZ(),id);
        return out.build();
    }
    record Change(BlockPos pos,boolean install){}
    static List<Change> transition(SceneBlocks map,BlockPos target,boolean legacy,
            java.util.function.Function<BlockPos,net.minecraft.world.level.block.state.BlockState> read){
        var old=footprint(new BlockPos(0,map.bounds.high().getY()+2,0));
        var next=footprint(target);
        var all=new LinkedHashSet<>(next);all.addAll(old);
        boolean original=legacy,updated=true;
        var changes=new ArrayList<Change>();
        for(var cell:all){
            var state=read.apply(cell);
            boolean barrier=state.is(net.minecraft.world.level.block.Blocks.BARRIER);
            if(map.containsKey(cell)||!barrier&&!state.isAir())throw new IllegalStateException("平台区域已有编辑");
            original&=barrier==old.contains(cell);
            updated&=barrier==next.contains(cell);
            if(old.contains(cell)!=next.contains(cell))changes.add(new Change(cell,next.contains(cell)));
        }
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++)for(int y=0;y<=4;y++){
            var cell=target.offset(x,y,z);
            if(!all.contains(cell)&&!read.apply(cell).isAir())throw new IllegalStateException("准备平台净空被占用");
        }
        if(updated)return List.of();
        if(!original)throw new IllegalStateException("旧平台不完整或新平台被占用，请核对编辑");
        return changes;
    }
    static BlockPos center(int index,int slot){
        if(index<1||index>1024||slot<1||slot>4)throw new IllegalArgumentException("预建区编号越界");
        return new BlockPos(slot*2048,160,8192+index*2048);
    }
    static String region(int x,int z){return "r."+x+"."+z+".mca";}
    record Plot(BlockPos origin,boolean legacy){}
    static BlockPos find(Path world,String game,int dimension,int slot,MapLibrary.Copy map,boolean wet){
        var plot=lookup(world,game,dimension,slot,map,wet);
        return plot==null?null:plot.origin();
    }
    static Plot lookup(Path world,String game,int dimension,int slot,MapLibrary.Copy map,boolean wet){
        Path dir=world.resolve("smallgame/prebuilt").resolve(game);
        if(Files.notExists(dir,LinkOption.NOFOLLOW_LINKS)){
            if(map.prebuilt()||map.search())throw new IllegalArgumentException("待预建，尚无索引目录");
            return null;
        }
        Path file=dir.resolve(map.entry().card().id()+".properties");
        try{
            if(Files.isSymbolicLink(dir)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>1024)
                throw new IOException("缺少预建索引");
            var p=new Properties();
            try(var in=Files.newInputStream(file)){p.load(in);}
            if(!List.of("1","2").contains(p.getProperty("deck",""))||!Integer.toString(dimension).equals(p.getProperty("dimension"))||
                !map.geometry().equals(p.getProperty("geometry"))||!wet&&map.wet()!=map.blocks())
                throw new IOException("维度或地图修订不匹配");
            var origin=center(Integer.parseInt(p.getProperty("plot")),slot);
            Path base=world.resolve("dimensions/smallgame/arena_"+dimension+"/region");
            for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++){
                var path=base.resolve(region((origin.getX()>>9)+dx,(origin.getZ()>>9)+dz));
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)<8192)
                    throw new IOException("区域不完整");
            }
            return new Plot(origin,"1".equals(p.getProperty("deck")));
        }catch(IOException|NumberFormatException e){
            throw new IllegalArgumentException("预建地图不可用，请核对地图索引、维度与区域文件",e);
        }
    }
}
