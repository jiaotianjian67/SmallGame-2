package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import org.joml.Vector3f;
import com.mojang.math.Transformation;

/** Short-lived local projections. No world registration, block writes or collision. */
final class StageDisplay {
    private final List<Integer> ids=new ArrayList<>();
    private final List<Packet<? super ClientGamePacketListener>> spawn=new ArrayList<>();
    private ClientboundBundlePacket bundle;
    private ClientboundRemoveEntitiesPacket remove;
    void add(Entity model,Vec3 point){
        model.setPos(point);model.setNoGravity(true);
        ids.add(model.getId());
        spawn.add(new ClientboundAddEntityPacket(model.getId(),model.getUUID(),point.x,point.y,point.z,
            0,model.getYRot(),model.getType(),0,Vec3.ZERO,model.getYRot()));
        var data=model.getEntityData().getNonDefaultValues();
        if(data!=null)spawn.add(new ClientboundSetEntityDataPacket(model.getId(),data));
    }
    void block(ServerPlayer viewer,Block type,Vec3 point,float x,float y,float z){
        block(viewer,type.defaultBlockState(),point,x,y,z);
    }
    void block(ServerPlayer viewer,net.minecraft.world.level.block.state.BlockState state,Vec3 point,float x,float y,float z){
        var model=EntityType.BLOCK_DISPLAY.create(viewer.level(),EntitySpawnReason.COMMAND);
        if(model==null)return;
        model.setBlockState(state);
        model.setTransformation(new Transformation(new Vector3f(-x/2,0,-z/2),null,new Vector3f(x,y,z),null));
        add(model,point);
    }
    void sign(ServerPlayer viewer,String value,Vec3 at){
        var text=EntityType.TEXT_DISPLAY.create(viewer.level(),EntitySpawnReason.COMMAND);
        if(text==null)return;
        text.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        text.setText(Component.literal(value));
        text.setFlags((byte)(Display.TextDisplay.FLAG_SHADOW|Display.TextDisplay.FLAG_SEE_THROUGH));
        text.setTransformation(new Transformation(null,null,new Vector3f(1.24f),null));
        add(text,at);
    }
    void show(ServerPlayer viewer){
        if(ids.isEmpty())return;
        if(bundle==null){
            bundle=new ClientboundBundlePacket(spawn);
            remove=new ClientboundRemoveEntitiesPacket(ids.stream().mapToInt(Integer::intValue).toArray());
        }
        viewer.connection.send(bundle);
    }
    void clear(ServerPlayer viewer){
        if(remove!=null&&viewer!=null&&!viewer.hasDisconnected())viewer.connection.send(remove);
    }
    // A floating illustration on the sight line, never a live target or a collectible.
    void accent(ServerPlayer p,IntroShot.Cut cut,Vec3 at,int beat){
        switch(cut){
            case CHASE->{
                var animal=EntityType.CHICKEN.create(p.level(),EntitySpawnReason.COMMAND);
                if(animal!=null){animal.setYRot(145);add(animal,at);}
            }
            case BUILD,GUESS->{
                block(p,Blocks.WHITE_TERRACOTTA,at.add(0,-.5,0),3,.15f,3);
                for(int i=0;i<=beat;i++)block(p,cut==IntroShot.Cut.BUILD?Blocks.BRICKS:Blocks.CYAN_CONCRETE,
                    at.add(i*.65-.65,-.35,0),.6f,(i+1)*.45f,.6f);
            }
            case RISE->{
                for(int i=-1;i<=1;i++)block(p,Blocks.QUARTZ_PILLAR,at.add(i,-2,0),.55f,1+beat*.65f,.55f);
            }
            case RAIN->block(p,Blocks.ANVIL,at.add(0,1-beat,0),1,1,1);
            case COLOR,PAINT->{
                for(int i=0;i<3;i++)block(p,switch((i+beat)%3){case 0->Blocks.YELLOW_CONCRETE;case 1->Blocks.LIME_CONCRETE;default->Blocks.CYAN_CONCRETE;},
                    at.add(i-1,0,0),.95f,.1f,.95f);
            }
            case PASS->{
                var item=EntityType.ITEM_DISPLAY.create(p.level(),EntitySpawnReason.COMMAND);
                if(item!=null){item.setItemStack(new ItemStack(Items.BAKED_POTATO));item.setBillboardConstraints(Display.BillboardConstraints.CENTER);add(item,at.add(beat-1,0,0));}
            }
            default->{}
        }
        show(p);
    }
}
