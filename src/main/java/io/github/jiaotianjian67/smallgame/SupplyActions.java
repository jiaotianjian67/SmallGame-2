package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** Server-only trajectories. Nothing is spawned in the world or left in a player's save. */
final class SupplyActions {
    record Shot(UUID owner,String key,Vec3 pos,Vec3 velocity,long born){}
    private final List<Shot> shots=new ArrayList<>();
    private final Map<UUID,Long> ready=new HashMap<>(),blocking=new HashMap<>();
    private final SupplyRuntime run;
    SupplyActions(SupplyRuntime run){this.run=run;}
    static int healing(String key){
        return switch(key){
            case "carrot" -> 2;
            case "apple","baked_potato" -> 4;
            case "bread","cooked_chicken" -> 5;
            case "golden_apple" -> 8;
            default -> 0;
        };
    }
    boolean blocks(UUID id,long tick){
        if(blocking.getOrDefault(id,0L)<=tick||!run.bags.active(id))return false;
        var p=run.present.get(id);if(p==null)return false;
        int slot=p.getInventory().getSelectedSlot();
        var stack=run.bags.get(id,slot);
        if(stack==null||!stack.key().equals("shield"))return false;
        run.bags.damage(id,slot,run.show(id,slot).getMaxDamage());
        return true;
    }
    boolean use(ServerPlayer p,int slot,Stack stack,long tick){
        var id=p.getUUID();String key=stack.key();
        if(tick<ready.getOrDefault(id,0L))return false;
        int healing=healing(key);
        if(healing>0){
            float hp=run.room.pvp()?p.getHealth():run.health.getOrDefault(id,20);
            if(hp>=20||!run.survival.damage()||!run.bags.spend(id,slot,stack,()->true))return false;
            if(run.room.pvp())p.setHealth(Math.min(20,hp+healing));
            else run.health.put(id,Math.min(20,(int)hp+healing));
        }else if(key.equals("shield")){
            blocking.put(id,tick+20);
        }else if(key.equals("wind_charge")){
            if(!run.bags.spend(id,slot,stack,()->true))return false;
            p.setDeltaMovement(p.getLookAngle().horizontal().normalize().scale(-.5).add(0,.72,0));p.hurtMarked=true;
        }else{
            boolean bow=key.equals("bow")||key.equals("crossbow");
            boolean pearl=key.equals("ender_pearl");
            if(!bow&&!pearl&&!key.equals("snowball")&&!key.equals("egg"))return false;
            if(shots.size()>=32||!pearl&&run.protectedAt(id,tick))return false;
            if(bow){
                int ammo=0;
                for(;ammo<=36;ammo++){
                    var s=run.bags.get(id,ammo);
                    if(s!=null&&s.key().equals("arrow"))break;
                }
                if(ammo>36||!run.bags.spend(id,ammo,run.bags.get(id,ammo),()->true))return false;
                run.bags.damage(id,slot,run.show(id,slot).getMaxDamage());
            }else if(!run.bags.spend(id,slot,stack,()->true))return false;
            shots.add(new Shot(id,key,p.getEyePosition(),p.getLookAngle().scale(bow?2.5:1.5),tick));
        }
        ready.put(id,tick+(key.equals("shield")?40:healing>0?20:10));
        return true;
    }
    void tick(long tick){
        var level=run.room.matchLevel;var bounds=MatchItems.bounds(run.room.slot,run.room.game.board());
        for(var it=shots.listIterator();it.hasNext();){
            var shot=it.next();var shooter=run.present.get(shot.owner);
            if(shooter==null||tick-shot.born>=40||!bounds.contains(shot.pos)){it.remove();continue;}
            Vec3 end=shot.pos.add(shot.velocity);
            var hit=level.clip(new ClipContext(shot.pos,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,shooter));
            boolean stop=hit.getType()!=HitResult.Type.MISS;
            if(stop)end=hit.getLocation();
            if(!bounds.contains(end)){it.remove();continue;}
            if(shot.key.equals("ender_pearl")){
                if(stop&&hit.getDirection()==net.minecraft.core.Direction.UP){
                    var to=Vec3.atBottomCenterOf(hit.getBlockPos().above());
                    if(run.rewards.valid(shooter,to,tick))run.rewards.warp(shooter,to);
                }
            }else{
                ServerPlayer victim=null;
                for(var p:run.present.values()){
                    if(p==shooter||!run.room.game.alive(p.getUUID()))continue;
                    var point=MatchItems.contact(p.getBoundingBox(),shot.pos,end);
                    if(point.isPresent()){victim=p;end=point.get();}
                }
                if(victim!=null){
                    stop=true;var id=victim.getUUID();
                    if(!run.protectedAt(id,tick)&&!blocks(id,tick)){
                        int damage=switch(shot.key){case "bow"->4;case "crossbow"->6;default->0;};
                        run.hurt(id,damage,tick,"远程命中");
                        victim.push(Contact.knockback(shot.velocity));victim.hurtMarked=true;
                    }
                }
            }
            for(var p:run.present.values())if(p.position().distanceToSqr(end)<576&&run.particle())
                level.sendParticles(p,ParticleTypes.CRIT,false,false,end.x,end.y,end.z,1,0,0,0,0);
            if(stop)it.remove();
            else it.set(new Shot(shot.owner,shot.key,end,shot.velocity.scale(.99).add(0,-.03,0),shot.born));
        }
    }
}
