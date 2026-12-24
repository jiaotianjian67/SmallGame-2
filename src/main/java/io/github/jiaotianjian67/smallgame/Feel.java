package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;

/** Server-side, per connection. Only confirmed outcomes may enqueue a cue. */
final class Feel {
    enum Event {
        JOIN(4,6,1.4f), LEAVE(4,6,.9f), CLICK(1,3,1.15f), WAIT(2,10,.9f), ALREADY(2,10,.95f), UNAVAILABLE(3,10,.75f),
        MISS(3,8,.8f), COOLDOWN(3,6,.9f), FAILED(4,8,.7f), READY(5,4,1.3f),
        PURCHASE(6,5,1.45f), SCORE(6,4,1.5f), HIT(7,3,1.7f), START(9,10,1.6f);
        final int priority,gap;
        final float pitch;
        Event(int priority,int gap,float pitch){this.priority=priority;this.gap=gap;this.pitch=pitch;}
    }
    private final EnumMap<Event,Long> next=new EnumMap<>(Event.class);
    private Event pending;
    private long tick=-1;
    private UUID scope;
    private String message="",visible="";
    private int priority;
    private long until;
    private boolean played;
    void offer(UUID match,long now,Event event,String text){
        if(!Objects.equals(scope,match)){
            scope=match;next.clear();until=0;
            pending=null;
        }
        if(tick!=now||played){
            if(played||tick!=now-1)pending=null;
            tick=now;played=false;
        }
        if(pending!=null&&pending.priority>=event.priority||now<next.getOrDefault(event,0L))return;
        pending=event;
        message=text;
    }
    Event take(UUID match,long now){
        if((tick!=now&&tick!=now-1)||played||pending==null||!Objects.equals(scope,match))return null;
        played=true;
        next.put(pending,now+pending.gap);
        if(!message.isEmpty()&&(until<=now||pending.priority>=priority)){
            visible=message;priority=pending.priority;
            until=now+Math.min(18,pending.gap+8);
        }
        return pending;
    }
    String notice(UUID match,long now){
        return now<until&&Objects.equals(scope,match)?visible:"";
    }
    static void personal(ServerPlayer p,Event event){personal(p,event,"");}
    static void personal(ServerPlayer p,Event event,String text){
        var live=SmallGame.live;
        if(live==null)return;
        var session=live.sessions.get(p.getUUID());
        var r=live.seats.get(p.getUUID());
        if(session!=null&&(!session.quiet||event==Event.START||event==Event.SCORE||!text.isEmpty()))session.feel.offer(r==null?null:r.match,live.now,event,text);
    }
    private long renewReady;
    void readyPrompt(ServerPlayer p,Room room,long now,boolean loaded){
        if(room==null||!room.needsReady(p.getUUID())){
            if(renewReady!=0&&(room==null||room.game==null&&!room.building&&!room.finished&&room.contest==null))
                p.connection.send(new ClientboundClearTitlesPacket(true));
            renewReady=0;
            return;
        }
        if(!loaded||now<renewReady)return;
        var c=p.connection;
        c.send(new ClientboundSetTitlesAnimationPacket(renewReady==0?4:0,100,0));
        c.send(new ClientboundSetSubtitleTextPacket(Component.empty()));
        c.send(new ClientboundSetTitleTextPacket(Component.literal("请准备开始游戏").withColor(0xffdc82)));
        renewReady=now+80;
    }
    void flush(ServerPlayer p,Room r,long now){
        var event=take(r==null?null:r.match,now);
        if(event==null||p.hasDisconnected()||r!=null&&(r.finished||r.returnAt!=0))return;
        // Direct packets at the listener's position never disclose a remote player.
        var session=SmallGame.live.sessions.get(p.getUUID());
        if(event==Event.SCORE||session!=null&&session.quiet&&event!=Event.START)return; // the till sound is already emitted by the field
        var tone=switch(event){
            case FAILED,UNAVAILABLE,MISS -> SoundEvents.NOTE_BLOCK_BASS;
            case HIT,START,PURCHASE -> SoundEvents.NOTE_BLOCK_PLING;
            default -> SoundEvents.NOTE_BLOCK_HAT;
        };
        p.connection.send(new ClientboundSoundPacket(tone,Wire.audio(p)?SoundSource.UI:SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),
            event==Event.CLICK?.22f:.4f,event.pitch,now));
    }
    static boolean count(boolean safe,boolean vote,long seconds){
        return safe&&!vote&&seconds>=1&&seconds<=3;
    }
    static void pulse(ServerPlayer p,long seconds){
        p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_HAT,Wire.audio(p)?SoundSource.UI:SoundSource.PLAYERS,
            p.getX(),p.getY(),p.getZ(),.24f,1.7f-.06f*seconds,seconds));
    }
    static void count(ServerPlayer p,long seconds){
        var c=p.connection;
        c.send(new ClientboundSetTitlesAnimationPacket(1,12,4));
        c.send(new ClientboundSetSubtitleTextPacket(Component.empty()));
        c.send(new ClientboundSetTitleTextPacket(Component.literal("§e"+seconds)));
        c.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_HAT,Wire.audio(p)?SoundSource.UI:SoundSource.PLAYERS,
            p.getX(),p.getY(),p.getZ(),.45f,1.5f-.2f*seconds,seconds));
    }
}
