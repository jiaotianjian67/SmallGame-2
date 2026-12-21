package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.LoggerFactory;
import io.github.jiaotianjian67.smallgame.Api.*;

/** All session state belongs to the server thread. No reference to client classes. */
public final class Wire {
    record Pin() implements CustomPacketPayload {
        static final Type<Pin> TYPE=new Type<>(Identifier.parse("smallgame:pin_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Pin> CODEC=StreamCodec.unit(new Pin());
        public Type<Pin> type(){return TYPE;}
    }
    static boolean pinKey(ServerPlayer p){return enhanced(p)&&ServerPlayNetworking.canSend(p,Pin.TYPE);}
    record Up(byte[] data) implements CustomPacketPayload {
        static final Type<Up> TYPE=new Type<>(Identifier.parse("smallgame:in_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Up> CODEC=StreamCodec.of(
            (buf,p)->buf.writeByteArray(p.data),buf->new Up(buf.readByteArray(Frames.MAX_UP)));
        public Type<Up> type(){return TYPE;}
    }
    record Down(byte[] data) implements CustomPacketPayload {
        static final Type<Down> TYPE=new Type<>(Identifier.parse("smallgame:out_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Down> CODEC=StreamCodec.of(
            (buf,p)->buf.writeByteArray(p.data),buf->new Down(buf.readByteArray(Frames.MAX)));
        public Type<Down> type(){return TYPE;}
    }

    private static final Map<ServerGamePacketListenerImpl,Session> sessions=new IdentityHashMap<>();
    private static final Map<Integer,long[]> traffic=new TreeMap<>();
    private static final class Session {
        Frames.State base;
        int lastRequest, window, count;
        boolean resend,hidden;
        final boolean roomPvp;
        Session(byte[] hello){roomPvp=(hello[3]&Frames.ROOM_PVP)!=0;}
    }

    private static void count(byte[] bytes) {
        if(bytes.length==0) return;
        var pair=traffic.computeIfAbsent((int)bytes[0],k->new long[2]);
        pair[0]++; pair[1]+=bytes.length;
    }
    public static String stats() {
        String[] names={"?","full","delta","clear","ack","hello","action","closed","resync"};
        return "应用帧 次/字节 "+traffic.entrySet().stream().map(e->{
            int op=e.getKey();
            return (op>0&&op<names.length?names[op]:"?")+"="+e.getValue()[0]+"/"+e.getValue()[1];
        }).collect(Collectors.joining(" "));
    }
    private static void send(ServerPlayer p,byte[] message) {
        ServerPlayNetworking.send(p,new Down(message));
        count(message);
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Pin.TYPE,Pin.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Pin.TYPE,Pin.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Pin.TYPE,(msg,ctx)->{
            var p=ctx.player();
            var r=SmallGame.live==null?null:SmallGame.live.seats.get(p.getUUID());
            if(r!=null&&r.search!=null&&pinKey(p))r.search.pin(p);
        });
        PayloadTypeRegistry.serverboundPlay().register(Up.TYPE,Up.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Down.TYPE,Down.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Up.TYPE,(payload,ctx)->{
            ServerPlayer p=ctx.player();
            receive(p,ctx.server().getTickCount(),payload.data);
        });
    }
    private static void receive(ServerPlayer p,int tick,byte[] data) {
        count(data);
        if(!ServerPlayNetworking.canSend(p,Down.TYPE)) return;
        Session session=sessions.get(p.connection);
        if(session==null) {
            if(!Frames.hello(data))return;
            sessions.put(p.connection,new Session(data));
            send(p,Frames.ACCEPT);
            SmallGame.refresh(p);
            return;
        }
        if(tick-session.window>=20) {session.window=tick; session.count=0;}
        if(++session.count>20) return;
        if(Frames.hello(data)){
            // Re-ack without replacing the connection's sequence or replay protection.
            send(p,Frames.ACCEPT);
            session.resend=true;
            SmallGame.refresh(p);
            return;
        }
        if(Arrays.equals(data,Frames.RESET)) {
            session.base=null;
            SmallGame.refresh(p);
            return;
        }
        try {
            var q=Frames.readRequest(data);
            if(q.seq()<=session.lastRequest || session.base==null) return;
            session.lastRequest=q.seq();
            View v=session.base.view();
            if(!v.key().equals(q.key())) {
                session.resend=true;
                SmallGame.refresh(p);
                return;
            }
            if(q.op()==Frames.CLOSED) {
                session.hidden=true;
                SmallGame.closed(p,q.key());
            } else if(!session.hidden && Frames.permits(v,q.action())) {
                session.resend=true;
                SmallGame.intent(p,q.key(),q.action());
            }
        } catch(IOException ignored) {
            // Malformed and unsolicited requests never reach a command dispatcher.
        }
    }

    static String negotiation(ServerPlayer p){
        if(!ServerPlayNetworking.canSend(p,Down.TYPE))return "downstream unavailable";
        return sessions.containsKey(p.connection)?"accepted":"waiting for hello";
    }
    public static boolean enhanced(ServerPlayer p) {
        return sessions.containsKey(p.connection) && ServerPlayNetworking.canSend(p,Down.TYPE);
    }
    public static void show(ServerPlayer p,View view) {
        Session session=sessions.get(p.connection);
        if(session==null || !enhanced(p)) return;
        var fields=Frames.compatibleFields(view,session.roomPvp).stream().map(f->view.started()>0 && "time".equals(f.id())
            ?new Field(f.id(),f.label(),"",f.icon(),f.region()):f).toList();
        var v=new View(view.key(),view.page(),view.title(),fields,List.copyOf(view.buttons()),
            view.now(),view.deadline(),view.started());
        try {
            byte[] data=Frames.encode(session.base,v,session.resend||session.hidden);
            if(data==null) return;
            send(p,data);
            session.base=new Frames.State(session.base==null?1:session.base.seq()+1,v);
            session.resend=false;
            session.hidden=false;
        } catch(IOException ex) {
            LoggerFactory.getLogger("smallgame").warn("Enhanced view rejected, using vanilla",ex);
            clear(p);
            disconnect(p);
            SmallGame.refresh(p);
        }
    }
    public static void clear(ServerPlayer p) {
        var session=sessions.get(p.connection);
        if(session!=null && session.base!=null) {
            if(enhanced(p)) send(p,Frames.ERASE);
            session.base=null;
        }
    }
    public static void disconnect(ServerPlayer p) {
        sessions.remove(p.connection);
    }
}
