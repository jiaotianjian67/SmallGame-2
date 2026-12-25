package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import com.mojang.math.Transformation;
import org.joml.Vector3f;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.core.particles.ParticleTypes;

/** Viewer-only winter flyby. Never attach the models to a level or write to the hub. */
final class Sleigh {
    static final int STEP=20,FRAMES=10;
    private final StageDisplay stage=new StageDisplay();
    private final List<Display.BlockDisplay> parts=new ArrayList<>();
    private final Vec3 right,origin;
    private final ServerPlayer viewer;
    private final long start;
    private int frame;

    static Vec3 offset(int step){
        double t=step/(double)FRAMES;
        return new Vec3(30*t-15,4.5+2.8*Math.cos(t*Math.PI*2),0);
    }
    Sleigh(ServerPlayer p,long now){
        viewer=p;start=now;
        var dir=p.getDirection();
        var front=new Vec3(dir.getStepX(),0,dir.getStepZ());
        right=new Vec3(-front.z,0,front.x);
        origin=p.getEyePosition().add(front.scale(13));
        // Golden runner, curved bow, cargo and ribbons.
        box(GOLD_BLOCK,-1.3,0,0,3.8,.13,.84);
        box(RED_CONCRETE,-1.3,.18,0,3.4,.52,1.02);
        box(RED_CONCRETE,.42,.46,0,.28,.59,1);
        box(GOLD_BLOCK,.57,.96,0,.36,.12,1);
        box(GREEN_WOOL,-2.55,.7,0,.83,.8,.86);
        box(YELLOW_WOOL,-2.55,.7,0,.17,.85,.9);
        box(YELLOW_WOOL,-2.55,1.04,0,.88,.14,.9);
        // Red coat, cuff, mittens, beard, tilted cap and pompom.
        box(RED_WOOL,-1.04,.7,0,1.12,1.15,.87);
        box(BLACK_WOOL,-1.04,.94,0,1.17,.18,.9);
        box(GOLD_BLOCK,-1.04,.91,-.48,.22,.23,.1);
        box(WHITE_WOOL,-1.04,1.67,0,1.04,.95,.92);
        box(PINK_TERRACOTTA,-1.04,2.02,-.23,.86,.56,.6);
        for(double x:new double[]{-1.26,-.82})box(BLACK_CONCRETE,x,2.28,-.55,.12,.13,.08);
        box(PINK_WOOL,-1.04,2.09,-.59,.26,.19,.19);
        box(WHITE_WOOL,-1.04,1.78,-.53,.73,.33,.21);
        box(WHITE_WOOL,-1.04,1.53,-.54,.4,.28,.18);
        box(WHITE_WOOL,-1.04,2.55,0,1.2,.2,1.04);
        box(RED_WOOL,-1.09,2.75,0,1.01,.38,.89);
        box(RED_WOOL,-1.4,3.12,0,.84,.26,.59);
        box(WHITE_WOOL,-1.89,2.99,0,.33,.34,.34);
        box(RED_WOOL,-.36,1.21,0,.32,.77,.41);
        box(WHITE_WOOL,-.36,1.91,0,.36,.16,.44);
        box(SPRUCE_PLANKS,-.36,2.06,0,.31,.32,.37);
        // Harness and a broad-antlered moose.
        box(GOLD_BLOCK,1.19,.89,0,1.49,.065,.09);
        box(BROWN_WOOL,2.47,.65,0,1.81,.85,.75);
        box(SPRUCE_PLANKS,3.04,1.24,0,.56,.85,.64);
        box(RED_WOOL,3.04,1.44,0,.63,.17,.73);
        box(GOLD_BLOCK,3.04,1.31,-.4,.21,.22,.15);
        box(BROWN_WOOL,3.28,1.87,0,.94,.71,.7);
        box(BROWN_TERRACOTTA,3.87,1.82,0,.55,.44,.62);
        box(REDSTONE_BLOCK,4.16,2.01,0,.27,.26,.4);
        for(int side:new int[]{-1,1}){
            box(BLACK_CONCRETE,3.44,2.26,side*.36,.14,.15,.08);
            box(OAK_PLANKS,3.11+side*.24,2.54,side*.28,.13,.49,.16);
            box(OAK_PLANKS,3.11+side*.51,2.9,side*.28,.67,.19,.18);
            for(int i=0;i<2;i++)box(OAK_PLANKS,3.11+side*(.44+i*.34),3.08,side*.28,.13,.21+i*.17,.16);
            for(double x:new double[]{1.83,3.04})box(SPRUCE_PLANKS,x+side*.17,.05,side*.25,.18,.69,.19);
        }
        stage.show(p);
    }
    private void box(Block block,double x,double y,double z,double width,double height,double depth){
        var model=EntityType.BLOCK_DISPLAY.create(viewer.level(),EntitySpawnReason.COMMAND);
        if(model==null)return;
        float w=(float)(right.x==0?depth:width),d=(float)(right.x==0?width:depth);
        model.setBlockState(block.defaultBlockState());
        model.setTransformation(new Transformation(new Vector3f(-w/2,0,-d/2),null,new Vector3f(w,(float)height,d),null));
        model.setPosRotInterpolationDuration(STEP);
        var at=origin.add(right.scale(x+offset(0).x)).add(right.z*z,y+offset(0).y,-right.x*z);
        stage.add(model,at);
        parts.add(model);
    }
    boolean advance(ServerPlayer p,long now,int intensity){
        if(p!=viewer||now-start>=FRAMES*STEP+5)return false;
        if(frame==FRAMES||now-start<5L+frame*STEP)return true;
        var a=offset(frame);var b=offset(++frame);
        var delta=right.scale(b.x-a.x).add(0,b.y-a.y,0);
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
        for(var model:parts){
            model.setPos(model.position().add(delta));
            packets.add(ClientboundEntityPositionSyncPacket.of(model));
        }
        p.connection.send(new ClientboundBundlePacket(packets));
        var trail=origin.add(right.scale(a.x-2.8)).add(0,a.y,0);
        p.level().sendParticles(p,frame%2==0?ParticleTypes.END_ROD:ParticleTypes.SNOWFLAKE,false,false,trail.x,trail.y,trail.z,5*intensity,.55,.3,.28,.025);
        return true;
    }
    void clear(){stage.clear(viewer);}
}
