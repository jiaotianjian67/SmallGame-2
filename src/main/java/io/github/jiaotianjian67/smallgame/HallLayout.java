package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;

/** Positions are absolute floor cells in an isolated game dimension. */
record HallLayout(BlockPos spawn,BlockPos board,List<BlockPos> pads,BlockPos min,BlockPos max){
    static HallLayout parse(Properties p){
        var layout=new HallLayout(pos(p,"spawn"),pos(p,"board"),
            List.of(pos(p,"pad1"),pos(p,"pad2"),pos(p,"pad3"),pos(p,"pad4")),pos(p,"min"),pos(p,"max"));
        var cells=new HashSet<>(layout.pads);
        cells.add(layout.spawn);cells.add(layout.board);
        if(cells.size()!=6||!cells.stream().allMatch(layout::contains)
            ||layout.min.getY()< -64||layout.max.getY()>318
            ||layout.max.getX()>=-256||layout.min.distSqr(layout.max)>512*512)
            throw new IllegalArgumentException("大厅范围或点位冲突");
        return layout;
    }
    private static BlockPos pos(Properties p,String key){
        var a=p.getProperty(key,"").split(",");
        if(a.length!=3)throw new IllegalArgumentException("缺少大厅坐标 "+key);
        return new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));
    }
    // Centre, cardinals, then corners. Once full, reuse a safe pad instead of spawning outside.
    BlockPos landing(java.util.function.Predicate<BlockPos> safe,java.util.function.Predicate<BlockPos> occupied){
        BlockPos fallback=null;
        for(int distance=0;distance<=2;distance++){
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                if(Math.abs(x)+Math.abs(z)!=distance)continue;
                var at=spawn.offset(x,0,z);
                if(!contains(at)||!safe.test(at))continue;
                if(!occupied.test(at))return at;
                if(fallback==null)fallback=at;
            }
        }
        if(fallback==null)throw new IllegalStateException("大厅出生区没有安全落点");
        return fallback;
    }
    boolean contains(BlockPos q){
        return q.getX()>=min.getX()&&q.getX()<=max.getX()&&q.getY()>=min.getY()&&q.getY()<=max.getY()
            &&q.getZ()>=min.getZ()&&q.getZ()<=max.getZ();
    }
    static float face(BlockPos from,BlockPos to){
        return (float)Math.toDegrees(Math.atan2(from.getX()-to.getX(),to.getZ()-from.getZ()));
    }
}
