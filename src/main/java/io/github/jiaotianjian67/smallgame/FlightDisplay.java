package io.github.jiaotianjian67.smallgame;

import com.mojang.math.Transformation;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Per-flight, packet-only sprite. The display never joins a level or takes part in collisions. */
final class FlightDisplay implements MatchItems.Projection {
    private final Display model;
    private final boolean fixed;
    private final Map<UUID,ServerPlayer> viewers=new HashMap<>();
    private final ClientboundRemoveEntitiesPacket remove;

    FlightDisplay(Room room,Vec3 eye){this(room,eye,(Item)null);}
    FlightDisplay(Room room,Vec3 point,String kind,int height){
        fixed=!kind.equals("rare");
        var beam=Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(room.matchLevel,EntitySpawnReason.COMMAND));
        model=beam;
        var block=switch(kind){
            case "rare" -> net.minecraft.world.level.block.Blocks.YELLOW_STAINED_GLASS;
            case "guard" -> net.minecraft.world.level.block.Blocks.LIME_STAINED_GLASS;
            case "impact" -> net.minecraft.world.level.block.Blocks.ORANGE_STAINED_GLASS;
            default -> net.minecraft.world.level.block.Blocks.CYAN_STAINED_GLASS;
        };
        beam.setBlockState(block.defaultBlockState());
        beam.setGlowingTag(true);
        beam.setTransformation(new Transformation(new Vector3f(-.085f,0,-.085f),null,new Vector3f(.17f,height,.17f),null));
        remove=new ClientboundRemoveEntitiesPacket(model.getId());
        update(room,point,null);
    }
    FlightDisplay(Room room,Vec3 eye,Item token){
        fixed=false;
        var item=Objects.requireNonNull(EntityType.ITEM_DISPLAY.create(room.matchLevel,EntitySpawnReason.COMMAND));
        model=item;
        item.setItemStack(new ItemStack(token==null?Items.SNOWBALL:token));
        item.setItemTransform(ItemDisplayContext.FIXED);
        model.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        model.setTransformation(new Transformation(null,null,new Vector3f(.5f),null));
        model.setPosRotInterpolationDuration(1);
        remove=new ClientboundRemoveEntitiesPacket(model.getId());
        update(room,eye,token==null?SoundEvents.SNOWBALL_THROW:null);
    }
    @Override public void move(Room room,Vec3 point){update(room,point,null);}
    void spin(Room room,Vec3 point,int age){
        update(room,point,null);
        model.setTransformation(new Transformation(null,new org.joml.Quaternionf().rotateZ(age*.65f),new Vector3f(.8f),null));
        var data=model.getEntityData().packDirty();
        if(data!=null)for(var p:viewers.values())if(connected(p))p.connection.send(new ClientboundSetEntityDataPacket(model.getId(),data));
    }
    private void update(Room room,Vec3 point,SoundEvent sound){
        model.snapTo(point.x,point.y,point.z,0,0);
        var motion=ClientboundEntityPositionSyncPacket.of(model);
        ClientboundBundlePacket spawn=null;
        for(UUID id:room.viewers()){
            var p=room.matchLevel.getServer().getPlayerList().getPlayer(id);
            if(p==null||room.offline.containsKey(id)||p.hasDisconnected()||p.level()!=room.matchLevel
                ||p.isChangingDimension()||!p.connection.hasClientLoaded()){
                detach(id);
                continue;
            }
            if(viewers.put(id,p)==p){if(!fixed)p.connection.send(motion);}
            else{
                if(spawn==null){
                    var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
                    packets.add(new ClientboundAddEntityPacket(model.getId(),model.getUUID(),point.x,point.y,point.z,
                        0,0,model.getType(),0,Vec3.ZERO,0));
                    packets.add(new ClientboundSetEntityDataPacket(model.getId(),
                        Objects.requireNonNull(model.getEntityData().getNonDefaultValues())));
                    if(sound!=null)packets.add(tone(sound,point));
                    spawn=new ClientboundBundlePacket(packets);
                }
                p.connection.send(spawn);
            }
        }
    }
    private ClientboundSoundPacket tone(SoundEvent sound,Vec3 at){
        return new ClientboundSoundPacket(Holder.direct(sound),SoundSource.PLAYERS,
            at.x,at.y,at.z,1f,1f,model.getId());
    }
    @Override public void impact(Vec3 at,boolean player){
        var packet=tone(player?SoundEvents.SNOW_BREAK:SoundEvents.SNOW_HIT,at);
        for(var p:viewers.values())if(connected(p))p.connection.send(packet);
    }
    private boolean connected(ServerPlayer p){return !p.hasDisconnected()&&p.level()==model.level();}
    @Override public void detach(UUID id){
        var p=viewers.remove(id);
        if(p!=null&&connected(p))p.connection.send(remove);
    }
    @Override public void clear(){
        for(var p:viewers.values())if(connected(p))p.connection.send(remove);
        viewers.clear();
    }
}
