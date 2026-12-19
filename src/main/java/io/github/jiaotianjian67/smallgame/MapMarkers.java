package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** Server-only marker geometry. Local coordinates use the same pivot as SceneBlocks. */
record MapMarkers(List<Point> points,List<Zone> zones) {
    enum Kind { SPAWN, SPECTATOR, PICKUP, FACILITY }
    enum Area { EXCLUDE, PICKUP }
    record Point(Kind kind,BlockPos at){
        Point {Objects.requireNonNull(kind);at=at.immutable();}
    }
    record Zone(Area kind,BlockPos min,BlockPos max){
        Zone {
            Objects.requireNonNull(kind);
            min=min.immutable();max=max.immutable();
            check(contains(min,max,min),"地图区域范围颠倒");
        }
        boolean contains(BlockPos pos){return contains(min,max,pos);}
        private static boolean contains(BlockPos a,BlockPos b,BlockPos p){
            return a.getX()<=p.getX()&&p.getX()<=b.getX()&&a.getY()<=p.getY()&&p.getY()<=b.getY()
                &&a.getZ()<=p.getZ()&&p.getZ()<=b.getZ();
        }
    }
    MapMarkers {
        check(points.size()<=512&&zones.size()<=64,"超出地图点区预算");
        points=List.copyOf(points);zones=List.copyOf(zones);
        var used=new HashSet<BlockPos>();
        for(var p:points){
            check(used.add(p.at),"地图点位重合");
            for(var z:zones)check(z.kind!=Area.EXCLUDE||!z.contains(p.at),"地图点位位于禁区");
        }
    }
    private static BlockPos place(BlockPos pos,Rotation by,BlockPos origin){
        for(int n:new int[]{pos.getX(),pos.getY(),pos.getZ()})check(n>=-32768&&n<=32767,"局部点位超界");
        var r=pos.rotate(by);
        return new BlockPos(Math.addExact(r.getX(),origin.getX()),Math.addExact(r.getY(),origin.getY()),
            Math.addExact(r.getZ(),origin.getZ()));
    }
    MapMarkers place(Rotation by,BlockPos origin,Zone bounds){
        var placed=new ArrayList<Point>();
        for(var p:points){
            var at=place(p.at,by,origin);
            check(bounds.contains(at),"房间点位越界");
            placed.add(new Point(p.kind,at));
        }
        var areas=new ArrayList<Zone>();
        for(var z:zones){
            var a=place(z.min,by,origin);
            var b=place(z.max,by,origin);
            check(bounds.contains(a)&&bounds.contains(b),"房间区域越界");
            areas.add(new Zone(z.kind,BlockPos.min(a,b),BlockPos.max(a,b)));
        }
        return new MapMarkers(placed,areas);
    }
}
