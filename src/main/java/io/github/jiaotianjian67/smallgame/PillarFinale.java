package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.chat.Component;

/** Temporary arena geometry. The moving shell has its own undo layer over player edits. */
final class PillarFinale {
    final Map<BlockPos,BlockState> wall=new HashMap<>();
    private final PillarPlay plot;
    private final ServerLevel level;
    private final SurvivalPlan plan;
    private final BlockPos center;
    private final ArrayDeque<BlockPos> changes=new ArrayDeque<>();
    private final Set<BlockPos> columns=new HashSet<>();
    private int radius;
    private Dragon dragon;
    private ServerPlayer target;
    private double fromX,fromZ,fromY,toX,toZ,toY;
    PillarFinale(PillarPlay plot){
        this.plot=plot;level=plot.level;plan=plot.room.game.supply.survival;
        center=new BlockPos(plot.room.centerX(),136,plot.room.shiftZ);
    }
    static boolean ring(int x,int z,int r){
        int sq=x*x+z*z;
        return sq>r*r&&sq-2*Math.max(Math.abs(x),Math.abs(z))+1<=r*r;
    }
    private void floor(){
        var type=plot.room.floor;
        if(type==Room.Floor.NONE)return;
        var block=switch(type){
            case GLASS->Blocks.GLASS;case BEDROCK->Blocks.BEDROCK;case STONE->Blocks.STONE;
            case TRAPDOOR->Blocks.OAK_TRAPDOOR;case VINES->Blocks.NETHERRACK;
            default->throw new IllegalStateException();
        };
        int r=plot.radius;
        for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(x*x+z*z>r*r)continue;
            var q=center.offset(x,0,z);
            if(type==Room.Floor.VINES){
                if(x%3!=0||z%3!=0)continue;
                put(q.above(5),block.defaultBlockState());
                for(int i=4;i>0;i--)put(q.above(i),Blocks.WEEPING_VINES_PLANT.defaultBlockState());
                put(q,Blocks.WEEPING_VINES.defaultBlockState());
            }else put(q,block.defaultBlockState());
        }
    }
    private void put(BlockPos p,BlockState state){
        if(!level.getBlockState(p).isAir())return;
        plot.original.putIfAbsent(p,level.getBlockState(p));
        level.setBlock(p,state,2|16|32);
    }
    private void resize(int r){
        if(radius==0)floor();
        radius=r;
        var next=new HashSet<BlockPos>();
        for(int x=-r-1;x<=r+1;x++)for(int z=-r-1;z<=r+1;z++)
            if(ring(x,z,r))next.add(center.offset(x,0,z));
        for(var p:next)if(!columns.contains(p))changes.add(p);
        for(var p:columns)if(!next.contains(p))changes.add(p);
        columns.clear();columns.addAll(next);
    }
    private void stripe(){
        for(int i=0;i<8&&!changes.isEmpty();i++){
            var q=changes.remove();
            boolean add=columns.contains(q);
            for(int y=0;y<=88;y++){
                var p=q.above(y);
                if(add){
                    var state=level.getBlockState(p);
                    if(state.hasBlockEntity())continue;
                    wall.putIfAbsent(p,state);
                    level.setBlock(p,Blocks.BEDROCK.defaultBlockState(),2|16|32);
                }else{
                    var old=wall.remove(p);
                    if(old!=null)level.setBlock(p,old,2|16|32);
                }
            }
        }
    }
    void tick(Collection<ServerPlayer> players,long time){
        int next=(int)Math.ceil(plan.radius(time,plot.radius));
        plot.internal=true;
        try{
            if(radius!=next&&changes.isEmpty())resize(next);
            stripe();
        }finally{plot.internal=false;}
        for(var p:players){
            double x=p.getX()-center.getX()-.5,z=p.getZ()-center.getZ()-.5,d=Math.hypot(x,z);
            if(d<=radius-.4)continue;
            for(double r=radius-1;r>=0;r--){
                double tx=center.getX()+.5+x*r/d,tz=center.getZ()+.5+z*r/d;
                if(level.noCollision(p,p.getBoundingBox().move(tx-p.getX(),0,tz-p.getZ()))){
                    p.connection.teleport(tx,p.getY(),tz,p.getYRot(),p.getXRot());break;
                }
            }
        }
        if(time>=plan.duration()&&!players.isEmpty())attack(players,time-plan.duration());
    }
    // Script the dragon's flight locally. Vanilla fight AI would target the world origin and destroy blocks.
    static final class Dragon extends EnderDragon {
        Dragon(ServerLevel world){super(EntityType.ENDER_DRAGON,world);setInvulnerable(true);setNoGravity(true);}
        @Override public void aiStep(){}
        @Override public boolean shouldBeSaved(){return false;}
    }
    private void attack(Collection<ServerPlayer> players,long elapsed){
        int step=(int)(elapsed%80);
        if(dragon==null||dragon.isRemoved()){
            dragon=new Dragon(level);
            dragon.setPos(center.getX()+.5,173,center.getZ()+.5);
            if(!level.addFreshEntity(dragon)){dragon=null;return;}
            for(var p:players)RoleRuntime.title(p,"§5末影龙绝杀","§e躲开俯冲，留在圈内");
            target=null;
        }
        if(step==0||target==null){
            var list=List.copyOf(players);
            target=list.get((int)(elapsed/80%list.size()));
            toX=target.getX();toZ=target.getZ();toY=target.getY();
            double a=elapsed/80*2.4;
            fromX=center.getX()+.5+Math.cos(a)*radius;fromZ=center.getZ()+.5+Math.sin(a)*radius;
            fromY=toY+12;
            target.sendOverlayMessage(Component.literal("§c末影龙锁定了你，快离开当前位置！"));
        }
        double t=Math.clamp((step-24)/24.0,0,2);
        double x=fromX+(toX-fromX)*t,z=fromZ+(toZ-fromZ)*t,y=toY+(fromY-toY)*Math.abs(1-t);
        dragon.setYRot((float)Math.toDegrees(Math.atan2(toX-fromX,fromZ-toZ)));
        dragon.setPos(x,y,z);
        if(step==48)for(var p:players)if(p.distanceToSqr(x,y,z)<=16){
            p.knockback(1.2,x-p.getX(),z-p.getZ());
            if(plan.damage())p.hurtServer(level,level.damageSources().mobAttack(dragon),6);
        }
    }
    void close(){
        if(dragon!=null)dragon.discard();
        wall.forEach((p,s)->level.setBlock(p,s,2|16|32));
        wall.clear();changes.clear();columns.clear();target=null;
    }
}
