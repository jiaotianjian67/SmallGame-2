package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.AreaTools.*;

final class AreaDisplay {
    static void use(Room r,ServerPlayer p){
        var tools=r.game.territory.tools;
        var id=p.getUUID();
        Tool tool=tools.held.get(id);
        if(tool!=Tool.SHOT&&tool!=Tool.DASH){tools.use(id);return;}
        if(tools.queued.containsKey(id)||!p.onGround())return;
        var c=Arenas.center(r.slot);
        if(Math.abs(p.getY()-c.getY()-1)>.05)return;
        var tiles=new ArrayList<Pos>();
        Vec3 dir=p.getLookAngle();
        if(tool==Tool.SHOT){
            var arc=new ArrayList<Point>();
            Vec3 a=p.getEyePosition(),v=dir.scale(.9);
            for(int i=0;i<36;i++){
                Vec3 b=a.add(v);
                var hit=r.matchLevel.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
                var end=hit.getLocation();
                Pos tile=Zones.cell(end.x-c.getX(),end.z-c.getZ());
                if(!tools.board.cells.contains(tile))return;
                tiles.add(tile);
                arc.add(new Point(end.x,end.y,end.z));
                if(hit.getType()!=HitResult.Type.MISS){
                    if(hit.getBlockPos().getY()!=c.getY()||hit.getDirection()!=net.minecraft.core.Direction.UP)return;
                    tools.paths.put(id,new Path(List.copyOf(tiles),tools.board.now+tiles.size()));
                    if(!tools.use(id))tools.paths.remove(id);
                    else tools.arcs.put(id,List.copyOf(arc));
                    return;
                }
                a=b;
                v=v.scale(.99).add(0,-.06,0);
            }
            return;
        }
        Vec3 step=new Vec3(dir.x,0,dir.z).normalize().scale(.25);
        if(step.lengthSqr()<.01)return;
        Vec3 delta=Vec3.ZERO;
        for(int i=1;i<=24;i++){
            Vec3 next=step.scale(i);
            Pos tile=Zones.cell(p.getX()+next.x-c.getX(),p.getZ()+next.z-c.getZ());
            if(!tools.board.cells.contains(tile)||!r.matchLevel.noCollision(p,p.getBoundingBox().move(next))
                ||!r.matchLevel.getBlockState(c.offset(tile.x(),0,tile.z())).isCollisionShapeFullBlock(r.matchLevel,c.offset(tile.x(),0,tile.z())))break;
            if(!tiles.contains(tile))tiles.add(tile);
            delta=next;
        }
        if(delta.lengthSqr()<1)return;
        tools.paths.put(id,new Path(List.copyOf(tiles),0));
        if(!tools.use(id)){tools.paths.remove(id);return;}
        Arenas.teleport(p,r.matchLevel,p.getX()+delta.x,p.getY(),p.getZ()+delta.z,p.getYRot(),p.getXRot());
    }
    static void show(Room r,ServerPlayer p,Foot f){
        var t=r.game.territory.tools;
        int now=t.board.now;
        var c=Arenas.center(r.slot);
        if(t.board.ended)return;
        var prior=t.lastFeet.put(p.getUUID(),f);
        if(t.event==Event.ICE&&f.grounded()&&prior!=null&&now%4==0){
            double x=f.x()-prior.x(),z=f.z()-prior.z(),d=Math.hypot(x,z);
            if(d>.03&&d<.6){
                p.setDeltaMovement(x*.85,p.getDeltaMovement().y,z*.85);
                p.hurtMarked=true;
            }
        }
        if(t.winter&&now%400==0)
            p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME,SoundSource.PLAYERS,
                p.getX(),p.getY(),p.getZ(),.6f,1.4f,now));
        int budget=16;
        if(t.winter&&now%5==1){
            r.matchLevel.sendParticles(p,ParticleTypes.SNOWFLAKE,false,false,p.getX(),p.getY()+3,p.getZ(),6,2,1,2,.01);
            budget-=6;
        }
        if(now%5==0)for(Pos cell:t.drops.keySet()){
            r.matchLevel.sendParticles(p,t.winter?ParticleTypes.END_ROD:ParticleTypes.HAPPY_VILLAGER,false,false,
                c.getX()+cell.x()+.5,c.getY()+1.35,c.getZ()+cell.z()+.5,2,.1,.1,.1,0);
            budget-=2;
        }
        for(var entry:t.arcs.entrySet()){
            if(budget--<=0)break;
            var arc=entry.getValue();
            int left=t.airborne.get(entry.getKey()).due()-now;
            Point q=arc.get(Math.clamp(arc.size()-left-1,0,arc.size()-1));
            r.matchLevel.sendParticles(p,ParticleTypes.ITEM_SNOWBALL,false,false,q.x(),q.y(),q.z(),1,0,0,0,0);
        }
    }
}
