package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.ai.attributes.*;
import static io.github.jiaotianjian67.smallgame.Api.Field;

/** Changes to room roles drive presentation; no token or deadline in an inventory. */
final class HolderDisplay {
    private static final Identifier SPEED=Identifier.parse("smallgame:holder_speed");
    private static final Identifier REACH=Identifier.parse("smallgame:holder_reach");
    private final Map<UUID,ServerPlayer> boosted=new HashMap<>();
    private final Set<UUID> seenExpired=new HashSet<>();
    private Set<UUID> last=Set.of();
    private int danger=-1,round;
    private long soundTick=-1,particleTick=-1;

    static void speed(AttributeInstance attribute,int percent){
        if(attribute==null)return;
        attribute.removeModifier(SPEED);
        if(percent>0)attribute.addTransientModifier(new AttributeModifier(SPEED,percent/100.0,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    static void reach(AttributeInstance attribute,int tenths){
        if(attribute==null)return;
        attribute.removeModifier(REACH);
        if(tenths<=30)return;
        // Vanilla uses strict < at the edge. Contact.Ray still enforces the exact pack limit.
        double extra=Math.nextUp(tenths/10.0)-attribute.getValue();
        if(extra>0)attribute.addTransientModifier(new AttributeModifier(REACH,extra,AttributeModifier.Operation.ADD_VALUE));
    }
    boolean active(){return !last.isEmpty();}
    boolean marked(UUID id){return last.contains(id);}
    private void outlines(Room r,Set<UUID> owners){
        if(last.equals(owners))return;
        var changed=new HashSet<>(last);
        for(var id:owners)if(!changed.add(id))changed.remove(id);
        last=Set.copyOf(owners);
        var players=r.matchLevel.getServer().getPlayerList();
        for(var id:changed){
            var target=players.getPlayer(id);
            if(target==null)continue;
            for(var viewerId:r.viewers()){
                var viewer=players.getPlayer(viewerId);
                if(viewer!=null&&viewer!=target&&!viewer.hasDisconnected()&&viewer.level()==r.matchLevel)
                    Hotbar.holderFlags(target,viewer);
            }
        }
    }
    void remove(UUID id){
        var player=boosted.remove(id);
        if(player!=null){
            speed(player.getAttribute(Attributes.MOVEMENT_SPEED),0);
            reach(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE),0);
        }
    }
    void clear(Room r){
        outlines(r,Set.of());
        for(var id:List.copyOf(boosted.keySet()))remove(id);
    }
    static String status(Ownership state,UUID id,long now){
        String level=switch(state.danger(now)){
            case 0->state.hidden()?"时限未知":"进行中";
            case 1->"危险";
            default->"极度危险";
        };
        return (state.holds(id)?"你持有 · ":"")+level;
    }
    static void fields(Room r,UUID id,long now,List<Field> fields){
        var state=r.game.ownership();
        if(state==null||r.game.done()||r.building)return;
        fields.add(new Field("sg_round","第 "+state.round()+" 轮",status(state,id,now),state.item(),"left"));
        int i=0;
        for(var holder:state.holders())
            fields.add(new Field("sg_holder"+(++i),"持有者 "+i,r.members.getOrDefault(holder,"已离场"),state.item(),"right"));
    }
    static <T> T closest(T viewer,List<T> sources,java.util.function.ToDoubleFunction<T> distance){
        T nearest=null;
        double best=Double.POSITIVE_INFINITY;
        for(var source:sources){
            if(source==viewer)return viewer;
            double d=distance.applyAsDouble(source);
            if(d<best){best=d;nearest=source;}
        }
        return nearest;
    }
    private int lastRange=-1;
    boolean sync(Room r,long now){return sync(r,now,null);}
    boolean sync(Room r,long now,ServerPlayer receiver){
        var state=r.game.ownership();
        if(state==null)return false;
        var owners=state.holders();
        int level=state.danger(now);
        boolean rangeChanged=lastRange!=state.rangeTenths();lastRange=state.rangeTenths();
        boolean changed=rangeChanged||level!=danger||round!=state.round()||!owners.equals(last);
        boolean pulse=!owners.isEmpty()&&now%5==0&&particleTick!=now;
        boolean beat=!r.game.done()&&soundTick!=now&&state.warningBeat(now);
        if(!changed&&!pulse&&!beat&&!r.game.done())return false;
        if(pulse)particleTick=now;
        var server=r.matchLevel.getServer().getPlayerList();
        var viewers=new ArrayList<ServerPlayer>();
        for(var id:r.members.keySet()){
            var p=server.getPlayer(id);
            if(p!=null&&p.level()==r.matchLevel&&!p.hasDisconnected())viewers.add(p);
        }
        if(receiver!=null&&owners.contains(receiver.getUUID())){
            boolean sound=soundTick!=now;
            soundTick=now;
            for(var viewer:viewers){
                viewer.connection.send(new ClientboundLevelParticlesPacket(ParticleTypes.CRIT,false,false,
                    receiver.getX(),receiver.getY()+1.25,receiver.getZ(),.24f,.25f,.24f,.12f,8));
                if(sound)viewer.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME,
                    SoundSource.PLAYERS,receiver.getX(),receiver.getY()+1,receiver.getZ(),1f,1.45f,now));
            }
        }
        for(var id:last)if(!owners.contains(id))remove(id);
        boolean expired=false;
        for(var p:viewers){
            UUID id=p.getUUID();
            if(owners.contains(id)){
                if(rangeChanged&&boosted.get(id)==p)reach(p.getAttribute(Attributes.ENTITY_INTERACTION_RANGE),state.rangeTenths());
                if(boosted.get(id)!=p&&(state.speedPercent()>0||state.rangeTenths()>30)){
                    remove(id);
                    boosted.put(id,p);
                    reach(p.getAttribute(Attributes.ENTITY_INTERACTION_RANGE),state.rangeTenths());
                    speed(p.getAttribute(Attributes.MOVEMENT_SPEED),state.speedPercent());
                }
                if(changed&&(!last.contains(id)||round!=state.round()||danger!=level))
                    Platform.tell(p,"你正持有标记 · 左键点中其他玩家传出 · "+status(state,id,now));
                if(pulse&&p!=receiver)particles(viewers,p,false,level);
            }else if(state.expired(id)&&seenExpired.add(id)){
                expired=true;
                particles(viewers,p,true,level);
            }
        }
        if(beat&&!expired&&soundTick!=now){
            var sources=viewers.stream().filter(p->owners.contains(p.getUUID())).toList();
            soundTick=now;
            for(var listener:viewers){
                var source=closest(listener,sources,listener::distanceToSqr);
                if(source!=null)listener.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_HAT,
                    SoundSource.PLAYERS,source.getX(),source.getY()+1,source.getZ(),.8f,level==1?1.15f:1.7f,now));
            }
        }
        if((expired||changed&&receiver==null&&level==0)&&soundTick!=now){
            soundTick=now;
            var tone=expired?SoundEvents.NOTE_BLOCK_BASS:SoundEvents.NOTE_BLOCK_PLING;
            for(var p:viewers)p.connection.send(new ClientboundSoundPacket(tone,SoundSource.PLAYERS,
                p.getX(),p.getY(),p.getZ(),.65f,expired?.6f:1f,p.getRandom().nextLong()));
        }
        if(changed){
            outlines(r,owners);
            danger=level;
            round=state.round();
        }
        return changed;
    }
    private static void particles(List<ServerPlayer> viewers,ServerPlayer p,boolean expired,int level){
        var type=expired?ParticleTypes.EXPLOSION:level>0?ParticleTypes.FLAME:ParticleTypes.END_ROD;
        var packet=new ClientboundLevelParticlesPacket(type,true,true,p.getX(),p.getY()+(expired?1:2.3),p.getZ(),
            .15f,.1f,.15f,.01f,expired?1:4);
        for(var viewer:viewers)viewer.connection.send(packet);
    }
}
