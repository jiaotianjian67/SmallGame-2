package io.github.jiaotianjian67.smallgame;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Server thread only. A lease reserves whole columns including future temporary blocks. */
final class ArenaLeases<D> {
    private static final int MAX_ACTIVE=64*4;
    private final Map<Lease<D>,Region<D>> active=new HashMap<>();

    record Region<D>(D dimension,int minX,int minZ,int maxX,int maxZ){
        Region {
            Objects.requireNonNull(dimension);
            if(minX>maxX||minZ>maxZ||minX< -29999984||minZ< -29999984
                    ||maxX>29999984||maxZ>29999984)
                throw new IllegalArgumentException("场地区域越界");
        }
        boolean overlaps(Region<D> other){
            return dimension.equals(other.dimension)&&minX<=other.maxX&&maxX>=other.minX
                &&minZ<=other.maxZ&&maxZ>=other.minZ;
        }
    }

    // Identity, not the template or coordinates, determines who may release an allocation.
    static final class Lease<D>{
        private Lease(){}
    }

    Lease<D> acquire(Region<D> region){
        Objects.requireNonNull(region);
        if(active.size()>=MAX_ACTIVE)throw new IllegalStateException("场地租用已满");
        for(var other:active.values())if(region.overlaps(other))
            throw new IllegalStateException("场地区域重叠，须等待清场完成");
        var lease=new Lease<D>();
        active.put(lease,region);
        return lease;
    }

    Lease<D> reuse(Lease<D> lease,Region<D> region){
        if(!region.equals(active.get(lease)))throw new IllegalStateException("复用场地区域已变化，须重新核验");
        return lease;
    }
    void release(Lease<D> lease){
        if(active.remove(lease)==null)throw new IllegalStateException("无效或已释放的场地租约");
    }
}
