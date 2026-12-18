package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.mixin.InteractionSize;
import java.util.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Packet-only pick boxes. Never inserted into the level or used for physics. */
final class TargetBoxes {
    private record Pick(Interaction box,Set<ServerPlayer> viewers){}
    private final Map<UUID,Pick> targets=new HashMap<>();
    private final Map<Integer,UUID> ids=new HashMap<>();

    static AABB expand(AABB box,int percent){
        double extra=(percent-100)/100.0;
        return box.inflate(box.getXsize()*extra/2,0,box.getZsize()*extra/2)
            .expandTowards(0,box.getYsize()*extra,0);
    }
    UUID resolve(ServerPlayer p,int entityId){
        var id=ids.get(entityId);
        var pick=targets.get(id);
        return pick!=null&&pick.viewers.contains(p)?id:null;
    }
    void sync(Wolf w,int percent,Collection<ServerPlayer> players,Set<ServerPlayer> tracking){
        var pick=targets.computeIfAbsent(w.getUUID(),id->{
            var box=new Interaction(EntityType.INTERACTION,w.level());
            var size=(InteractionSize)(Object)box;
            size.smallgameWidth(w.getBbWidth()*percent/100f);
            size.smallgameHeight(w.getBbHeight()*percent/100f);
            ids.put(box.getId(),id);
            return new Pick(box,new HashSet<>());
        });
        var box=pick.box;
        var prev=box.position();
        box.setPos(w.position());
        pick.viewers.removeIf(p->{
            if(players.contains(p)&&tracking.contains(p)&&p.distanceToSqr(w)<=100)return false;
            forget(p,box);
            return true;
        });
        for(var p:players){
            if(!tracking.contains(p)||p.distanceToSqr(w)>100)continue;
            if(pick.viewers.add(p)){
                p.connection.send(new ClientboundAddEntityPacket(box.getId(),box.getUUID(),
                    w.getX(),w.getY(),w.getZ(),0,0,EntityType.INTERACTION,0,Vec3.ZERO,0));
                var data=box.getEntityData().getNonDefaultValues();
                if(data!=null)p.connection.send(new ClientboundSetEntityDataPacket(box.getId(),data));
            }else if(!prev.equals(w.position()))p.connection.send(ClientboundEntityPositionSyncPacket.of(box));
        }
    }
    private static void forget(ServerPlayer p,Interaction box){
        if(!p.hasDisconnected())p.connection.send(new ClientboundRemoveEntitiesPacket(box.getId()));
    }
    void detach(ServerPlayer p){
        for(var pick:targets.values())if(pick.viewers.remove(p))forget(p,pick.box);
    }
    void remove(UUID id){
        var pick=targets.remove(id);
        if(pick==null)return;
        ids.remove(pick.box.getId());
        for(var p:pick.viewers)forget(p,pick.box);
    }
    void clear(){for(var id:List.copyOf(targets.keySet()))remove(id);}
}
