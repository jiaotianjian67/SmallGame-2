package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.material.Fluids;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** Static map water, separate from projection filtering and player-placed fluids. */
final class MapWater {
    static String read(Path dir,String id)throws IOException{
        var path=dir.resolve(id+".water");
        if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS))return "";
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>1572864)
            throw new IOException("水域文件超限或非普通文件");
        return Files.readString(path);
    }
    static SceneBlocks merge(SceneBlocks base,String text,Rotation rotation,BlockPos offset,
                             MapMarkers markers,Collection<BlockPos> drops,boolean large)throws IOException{
        check(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=(large?1572864:196608),"水域文件超限");
        int radius=large?384:126;
        if(text.isBlank())return base;
        var extra=new LinkedHashMap<BlockPos,Integer>();
        var protectedCells=new HashSet<BlockPos>();
        for(var p:markers.points())protect(protectedCells,p.at());
        for(var q:drops)protect(protectedCells,q);
        for(var line:text.lines().toList()){
            if(line.isBlank())continue;
            var v=line.strip().split(" +");
            check(v.length==4,"水格需要 x y z level");
            var raw=MapLibrary.pos(v,0);
            var q=raw.rotate(rotation).offset(offset);
            int level=Integer.parseInt(v[3]);
            check(raw.distSqr(BlockPos.ZERO)<=3.0*32768*32768&&Math.abs((long)q.getX())<=radius
                &&Math.abs((long)q.getZ())<=radius&&q.getY()>=(large?-190:-120)&&q.getY()<=(large?154:145)&&level>=0&&level<=15,"水格越界");
            check(!base.containsKey(q)&&!protectedCells.contains(q)&&extra.putIfAbsent(q,level)==null,"水格与地图或点位冲突");
            check(extra.size()<=(large?65536:8192)&&base.size()+extra.size()<=(large?1900000:65536),"水格或副本超限");
        }
        var builder=new SceneBlocks.Builder(base.size()+extra.size());
        for(var e:base.entrySet()){
            var q=e.getKey();
            builder.add(q.getX(),q.getY(),q.getZ(),builder.id(e.getValue()));
        }
        for(var e:extra.entrySet()){
            var q=e.getKey();
            builder.add(q.getX(),q.getY(),q.getZ(),builder.id(Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL,e.getValue())));
        }
        return builder.build();
    }
    private static void protect(Set<BlockPos> cells,BlockPos q){
        cells.add(q);cells.add(q.above());cells.add(q.above(2));
    }
    static boolean touches(BlockGetter world,AABB body){
        for(var q:BlockPos.betweenClosed(BlockPos.containing(body.minX,body.minY,body.minZ),
                BlockPos.containing(body.maxX,body.maxY,body.maxZ))){
            var fluid=world.getFluidState(q);
            if(fluid.getType()!=Fluids.WATER&&fluid.getType()!=Fluids.FLOWING_WATER)continue;
            var local=body.move(-q.getX(),-q.getY(),-q.getZ());
            var water=new AABB(0,0,0,1,fluid.getHeight(world,q),1);
            if(!water.intersects(local))continue;
            var solid=world.getBlockState(q).getCollisionShape(world,q);
            if(solid.isEmpty()||Shapes.joinIsNotEmpty(Shapes.create(local.intersect(water)),solid,BooleanOp.ONLY_FIRST))return true;
        }
        return false;
    }
}
