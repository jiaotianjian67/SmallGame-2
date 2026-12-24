package io.github.jiaotianjian67.smallgame;

import com.mojang.math.Transformation;
import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Room-local display strips. No flowing fluid, collision or persistent entities. */
final class LavaDisplay {
    private final Room room;
    private final List<Display.BlockDisplay> strips=new ArrayList<>();
    private final Map<UUID,ServerPlayer> viewers=new HashMap<>();
    private double height=Double.NaN;

    LavaDisplay(Room room){
        this.room=room;
        int r=room.game.board().islandBoundary();
        for(int z=-r;z<=r;z++){
            int half=(int)Math.sqrt(r*r-z*z);
            var e=Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(room.matchLevel,EntitySpawnReason.COMMAND));
            e.setBlockState(Blocks.MAGMA_BLOCK.defaultBlockState());
            e.setTransformation(new Transformation(null,null,new Vector3f(2*half+1,.125f,1),null));
            e.setPosRotInterpolationDuration(10);
            e.snapTo(room.centerX()-half,136,z+room.shiftZ,0,0);
            strips.add(e);
        }
    }
    void frame(long time,Map<UUID,ServerPlayer> players,SurvivalPlan plan){
        if(time%10!=0)return;
        double y=160+plan.bottom(time);
        boolean moved=y!=height;
        height=y;
        var updates=new ArrayList<Packet<? super ClientGamePacketListener>>();
        if(moved)for(var e:strips){
            e.snapTo(e.getX(),y-.12,e.getZ(),0,0);
            updates.add(ClientboundEntityPositionSyncPacket.of(e));
        }
        var motion=new ClientboundBundlePacket(updates);
        ClientboundBundlePacket spawn=null;
        double radius=plan.radius(time,room.game.board().islandBoundary());
        for(var p:players.values()){
            if(p.level()!=room.matchLevel||p.isChangingDimension()||!p.connection.hasClientLoaded()){
                detach(p.getUUID());
                continue;
            }
            if(viewers.put(p.getUUID(),p)!=p){
                if(spawn==null){
                    var init=new ArrayList<Packet<? super ClientGamePacketListener>>();
                    for(var e:strips){
                        init.add(new ClientboundAddEntityPacket(e.getId(),e.getUUID(),e.getX(),y-.12,e.getZ(),0,0,e.getType(),0,Vec3.ZERO,0));
                        init.add(new ClientboundSetEntityDataPacket(e.getId(),Objects.requireNonNull(e.getEntityData().getNonDefaultValues())));
                    }
                    spawn=new ClientboundBundlePacket(init);
                }
                p.connection.send(spawn);
            }else if(moved)p.connection.send(motion);
            border(room,p,radius,true);
        }
    }
    static void border(Room room,ServerPlayer p,double radius,boolean fiery){
        double cx=room.centerX()+.5, angle=Math.atan2(p.getZ()-room.shiftZ-.5,p.getX()-cx);
        for(int i=-2;i<=2;i++){
            double a=angle+i/radius;
            p.level().sendParticles(p,fiery?ParticleTypes.FLAME:ParticleTypes.END_ROD,false,false,cx+radius*Math.cos(a),p.getY()+.5,
                room.shiftZ+.5+radius*Math.sin(a),3,.05,.6,.05,0);
        }
    }
    void detach(UUID id){
        var p=viewers.remove(id);
        if(p!=null&&!p.hasDisconnected()&&p.level()==room.matchLevel)
            p.connection.send(new ClientboundRemoveEntitiesPacket(strips.stream().mapToInt(Entity::getId).toArray()));
    }
    void close(){for(UUID id:List.copyOf(viewers.keySet()))detach(id);}
}
