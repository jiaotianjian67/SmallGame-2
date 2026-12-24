package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Local floor at y=0. Exterior wall occupies the first ring outside the playable area. */
final class EnclosedLayout {
    record Rect(int x0,int z0,int x1,int z1,int height) {}
    final Set<Pos> roads;
    final Set<Pos> wide;
    final Set<Pos> terrain,wideTerrain;
    final List<Pos> blocks;
    final List<Pos> spawns;

    boolean mapped;
    EnclosedLayout(MapLibrary.Copy map){
        mapped=true;expanded=true;edge=127;
        var floor=new LinkedHashSet<Pos>();
        var open=new HashSet<Pos>();
        var source=map.blocks();
        for(var e:source.entrySet()){
            var q=e.getKey();var s=e.getValue();
            if(q.getY()!=0||source.containsKey(q.above())||source.containsKey(q.above(2))||!map.allowsFoot(q))continue;
            var tile=new Pos(q.getX(),0,q.getZ());
            if(s.is(net.minecraft.world.level.block.Blocks.STONE)||s.is(net.minecraft.world.level.block.Blocks.STONE_BRICKS))floor.add(tile);
            if(s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,q))open.add(tile);
        }
        if(floor.isEmpty())throw new IllegalArgumentException("捕捉地图缺少石头或石砖地面");
        blocks=List.copyOf(floor);roads=Set.copyOf(floor);terrain=Set.copyOf(open);
        wide=roads;wideTerrain=terrain;
        spawns=map.starts().stream().map(q->new Pos(q.getX(),q.getY(),q.getZ())).toList();
    }
    final boolean expanded;
    final int edge;
    EnclosedLayout(int radius,int wall,List<Rect> obstacles,List<Pos> starts) {
        this(radius,wall,obstacles,starts,false);
    }
    EnclosedLayout(int radius,int wall,List<Rect> obstacles,List<Pos> starts,boolean expanded) {
        this.expanded=expanded;
        int limit=expanded?30:25,maxRects=expanded?96:32;
        if(radius<3||radius>limit||wall<2||wall>6||obstacles.isEmpty()||obstacles.size()>maxRects)
            throw new IllegalArgumentException("arena.enclosure 半径 3–"+limit+"，墙高 2–6，障碍 1–"+maxRects);
        var occupied=new LinkedHashSet<Pos>();
        var open=new HashSet<Pos>();
        var low=new HashSet<Pos>();
        edge=radius+1;
        for(int x=-edge;x<=edge;x++) for(int z=-edge;z<=edge;z++) {
            occupied.add(new Pos(x,0,z));
            if (Math.max(Math.abs(x),Math.abs(z))==edge) {
                for(int y=1;y<=wall;y++) occupied.add(new Pos(x,y,z));
            } else open.add(new Pos(x,0,z));
        }
        for (Rect r:obstacles) {
            if(r.x0 < -radius || r.z0 < -radius || r.x1>radius || r.z1>radius
                    || r.x0>r.x1 || r.z0>r.z1 || r.height<1 || r.height>6)
                throw new IllegalArgumentException("arena.enclosure 障碍越界或高度无效");
            for(int x=r.x0;x<=r.x1;x++) for(int z=r.z0;z<=r.z1;z++) {
                if(r.height==1)low.add(new Pos(x,0,z));
                if(!open.remove(new Pos(x,0,z))) throw new IllegalArgumentException("arena.enclosure 障碍重叠");
                for(int y=1;y<=r.height;y++) occupied.add(new Pos(x,y,z));
            }
        }
        int budget=expanded?6144:3200;
        if(occupied.size()>budget)throw new IllegalArgumentException("arena.enclosure 超过 "+budget+" 格");
        // Every road tile must belong to a reachable 3x3 footprint, including outside corners.
        var centers=new HashSet<Pos>();
        for(Pos p:open) if(open.containsAll(square(p))) centers.add(p);
        if(centers.isEmpty()) throw new IllegalArgumentException("arena.enclosure 无宽路");
        var queue=new ArrayDeque<Pos>();
        var seen=new HashSet<Pos>();
        var covered=new HashSet<Pos>();
        queue.add(centers.iterator().next());
        while(!queue.isEmpty()) {
            Pos p=queue.remove();
            if(!seen.add(p)) continue;
            for(Pos q:square(p)) {
                covered.add(q);
                if(centers.contains(q) && !seen.contains(q)
                        && Math.abs(p.x()-q.x())+Math.abs(p.z()-q.z())==1) queue.add(q);
            }
        }
        if(!seen.equals(centers) || !covered.equals(open))
            throw new IllegalArgumentException("arena.enclosure 街巷不连通或净宽不足 3");
        if(starts.isEmpty() || starts.size()>16 || new HashSet<>(starts).size()!=starts.size()
                || !open.containsAll(starts)) throw new IllegalArgumentException("arena.enclosure 出生点无效");
        roads=Set.copyOf(open);
        wide=Set.copyOf(centers);
        open.addAll(low);
        terrain=Set.copyOf(open);
        wideTerrain=low.isEmpty()?wide:open.stream().filter(p->open.containsAll(square(p)))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
        blocks=List.copyOf(occupied);
        spawns=List.copyOf(starts);
    }

    private static List<Pos> square(Pos p) {
        var result=new ArrayList<Pos>(9);
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) result.add(new Pos(p.x()+x,0,p.z()+z));
        return result;
    }
}
