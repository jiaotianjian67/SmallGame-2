package io.github.jiaotianjian67.smallgame;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;

/** Scene changes select albums. Enhanced clients fetch missing tracks via MusicFiles. */
final class SceneMusic {
    private static final Identifier PLAY=Identifier.parse("smallgame:arcade");
    private static final Identifier WIN=Identifier.parse("smallgame:podium");
    private Identifier current;
    private Room owner;
    private long replay;
    private String sent="";
    private boolean own;
    private static String scene(ServerPlayer p,Room room){
        if(room!=null){
            if(room.finished||!room.members.containsKey(p.getUUID()))return "";
            if(room.returnAt!=0||room.awards!=null)return room.awards!=null&&room.awards.hasWinners?"event.awards":"";
            return (room.liveMatch()||room.contest!=null?"play.":"ready.")+room.pack.id();
        }
        var host=SmallGame.live;
        String hall=host.arenas.hall(p.getUUID());
        if(!hall.isEmpty())return "hall."+hall;
        if(!host.inHub(p))return "";
        return switch(HubSeason.current()){
            case CHRISTMAS->"event.christmas";case NEW_YEAR->"event.newyear";default->"hall.hub";
        };
    }
    private final Carol carol=new Carol();
    private boolean welcoming;
    void tick(ServerPlayer p,Room room,long now,boolean hub,boolean ready){
        boolean playing=carol.play(p,hub,ready);
        if(now%5==0||room!=owner||playing!=welcoming){
            welcoming=playing;
            own=Wire.enhanced(p)&&net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,Wire.Music.TYPE);
            if(own){
                if(current!=null){p.connection.send(new ClientboundStopSoundPacket(current,SoundSource.RECORDS));current=null;}
                String key=playing?"":scene(p,room);
                if(!sent.equals(key)){
                    net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new Wire.Music(key));
                    sent=key;
                }
                owner=room;
            }else sent="";
        }
        if(own)return;
        Identifier next=null;
        if(room!=null&&!room.finished&&room.members.containsKey(p.getUUID())){
            if(room.returnAt!=0||room.awards!=null)next=room.awards!=null&&room.awards.hasWinners?WIN:null;
            else if(room.liveMatch()||room.contest!=null)next=PLAY;
        }
        if(next==current&&(next==null||room==owner&&now<replay))return;
        if(current!=null)p.connection.send(new ClientboundStopSoundPacket(current,SoundSource.RECORDS));
        current=next;owner=next==null?null:room;
        if(next==null)return;
        replay=next==PLAY?now+720:Long.MAX_VALUE;
        p.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(next)),
            SoundSource.RECORDS,p.getX(),p.getY(),p.getZ(),next==PLAY?.3f:.22f,1f,now));
    }
}
