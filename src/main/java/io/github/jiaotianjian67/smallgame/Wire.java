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
    record Roster(int offset,boolean more,List<String> names) implements CustomPacketPayload {
        static final Type<Roster> TYPE=new Type<>(Identifier.parse("smallgame:players_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Roster> CODEC=StreamCodec.of(
            (buf,p)->{
                buf.writeVarInt(p.offset);buf.writeBoolean(p.more);buf.writeVarInt(p.names.size());
                for(String name:p.names)buf.writeUtf(name,16);
            },buf->{
                int start=buf.readVarInt();boolean more=buf.readBoolean();int n=buf.readVarInt();
                if(start<0||n<1||n>PlayerRoster.BATCH)throw new IllegalArgumentException("invalid roster batch");
                var names=new ArrayList<String>(n);
                for(int i=0;i<n;i++)names.add(buf.readUtf(16));
                return new Roster(start,more,List.copyOf(names));
            });
        public Type<Roster> type(){return TYPE;}
    }
    static void syncRoster(ServerPlayer p,PlayerRoster roster){
        var session=sessions.get(p.connection);
        if(session==null||session.rosterOffset>=roster.size()||!ServerPlayNetworking.canSend(p,Roster.TYPE))return;
        int start=session.rosterOffset;
        var batch=roster.batch(start);
        ServerPlayNetworking.send(p,new Roster(start,start+batch.size()<roster.size(),batch));
        session.rosterOffset+=batch.size();
    }
    record Notice(long flags) implements CustomPacketPayload {
        static final Type<Notice> TYPE=new Type<>(Identifier.parse("smallgame:fair_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Notice> CODEC=StreamCodec.of(
            (buf,v)->buf.writeLong(v.flags),buf->new Notice(buf.readLong()&FairPlay.VALID));
        public Type<Notice> type(){return TYPE;}
    }
    record Music(String scene) implements CustomPacketPayload {
        static final Type<Music> TYPE=new Type<>(Identifier.parse("smallgame:music_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Music> CODEC=StreamCodec.of(
            (b,v)->b.writeUtf(v.scene,32),b->new Music(b.readUtf(32)));
        public Type<Music> type(){return TYPE;}
    }
    record Gallery(String game,String ids) implements CustomPacketPayload {
        static final Type<Gallery> TYPE=new Type<>(Identifier.parse("smallgame:gallery_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Gallery> CODEC=StreamCodec.of(
            (b,v)->b.writeUtf(v.game,24).writeUtf(v.ids,1320),b->new Gallery(b.readUtf(24),b.readUtf(1320)));
        public Type<Gallery> type(){return TYPE;}
    }
    record Browse(String id) implements CustomPacketPayload {
        static final Type<Browse> TYPE=new Type<>(Identifier.parse("smallgame:browse_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Browse> CODEC=StreamCodec.of(
            (b,v)->b.writeUtf(v.id,40),b->new Browse(b.readUtf(40)));
        public Type<Browse> type(){return TYPE;}
    }
    static void gallery(ServerPlayer p,Platform live,View view){
        var s=sessions.get(p.connection);
        if(s==null||!ServerPlayNetworking.canSend(p,Gallery.TYPE))return;
        var scenes=live.arenas.scenes;
        if(s.source==scenes.previews&&s.catalog==live.catalog&&s.maps.get()==scenes.maps)return;
        var old=s.source;
        s.source=scenes.previews;s.catalog=live.catalog;s.maps=new java.lang.ref.WeakReference<>(scenes.maps);
        s.allowed.clear();
        for(var pack:live.catalog.values()){
            List<String> ids=new ArrayList<>();
            if(pack.mapped())for(var entry:scenes.maps.copies().values()){
                var row=entry.entry();
                if(row.enabled()&&row.pool().equals(pack.mapPool())&&scenes.previews.containsKey(row.card().id()))ids.add(row.card().id());
            }
            if(ids.isEmpty()&&!s.gallery.contains(pack.id()))continue;
            Collections.sort(ids);
            s.allowed.addAll(ids);
            String list=String.join(",",ids);
            if(list.equals(s.galleryIds.get(pack.id()))&&old instanceof Map<?,?> previous
                &&ids.stream().allMatch(id->previous.get(id)==scenes.previews.get(id)))continue;
            s.galleryIds.put(pack.id(),list);
            ids.forEach(s.sentImages::remove);
            if(!ids.isEmpty())s.gallery.add(pack.id());else s.gallery.remove(pack.id());
            ServerPlayNetworking.send(p,new Gallery(pack.id(),list));
        }
    }
    record Up(byte[] data) implements CustomPacketPayload {
        static final Type<Up> TYPE=new Type<>(Identifier.parse("smallgame:in_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Up> CODEC=StreamCodec.of(
            (buf,p)->buf.writeByteArray(p.data),buf->new Up(buf.readByteArray(Frames.MAX_UP)));
        public Type<Up> type(){return TYPE;}
    }
    record Preview(String id,int[] pixels) implements CustomPacketPayload {
        static final Type<Preview> TYPE=new Type<>(Identifier.parse("smallgame:vote_image"));
        static final StreamCodec<RegistryFriendlyByteBuf,Preview> CODEC=StreamCodec.of(
            (buf,p)->{buf.writeUtf(p.id,40);for(int color:p.pixels)buf.writeInt(color);},
            buf->{String id=buf.readUtf(40);int[] pixels=new int[MapPreview.W*MapPreview.H];
                for(int i=0;i<pixels.length;i++)pixels[i]=buf.readInt();return new Preview(id,pixels);});
        public Type<Preview> type(){return TYPE;}
    }
    static void previews(ServerPlayer p,View view,Map<String,MapPreview.Image> images){
        var s=sessions.get(p.connection);
        if(s==null||!ServerPlayNetworking.canSend(p,Preview.TYPE))return;
        for(var field:view.fields()){
            String id=field.id().substring(4);
            var image=images.get(id);
            if(image==s.sentImages.get(id))continue;
            if(image==null)s.sentImages.remove(id);else s.sentImages.put(id,image);
            ServerPlayNetworking.send(p,new Preview(id,image==null?new int[MapPreview.W*MapPreview.H]:image.pixels()));
        }
    }
    record Down(byte[] data) implements CustomPacketPayload {
        static final Type<Down> TYPE=new Type<>(Identifier.parse("smallgame:out_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Down> CODEC=StreamCodec.of(
            (buf,p)->buf.writeByteArray(p.data),buf->new Down(buf.readByteArray(Frames.MAX)));
        public Type<Down> type(){return TYPE;}
    }

    private static final Map<ServerGamePacketListenerImpl,Session> sessions=new IdentityHashMap<>();
    private static final Map<Integer,long[]> traffic=new TreeMap<>();
    record Hat(UUID id,int style) implements CustomPacketPayload {
        static final Type<Hat> TYPE=new Type<>(Identifier.parse("smallgame:hat"));
        static final StreamCodec<RegistryFriendlyByteBuf,Hat> CODEC=StreamCodec.of(
            (b,v)->b.writeUUID(v.id).writeByte(v.style),b->new Hat(b.readUUID(),b.readUnsignedByte()));
        public Type<Hat> type(){return TYPE;}
        static void show(ServerPlayer viewer,UUID id,int style){
            if(ServerPlayNetworking.canSend(viewer,TYPE))ServerPlayNetworking.send(viewer,new Hat(id,style));
        }
    }
    private static final class Session {
        int hat,hatTick=-10;
        Frames.State base;
        Object source,catalog;
        final Map<String,String> galleryIds=new HashMap<>();
        java.lang.ref.WeakReference<Object> maps=new java.lang.ref.WeakReference<>(null);
        long browseAfter;
        final Set<String> allowed=new HashSet<>(),gallery=new HashSet<>();
        final Map<String,MapPreview.Image> sentImages=new HashMap<>();
        int lastRequest, window, count, rosterOffset;
        boolean resend,hidden;
        final boolean roomPvp,integrated,audio;
        String game="";
        Session(byte[] hello){audio=(hello[3]&Frames.AUDIO)!=0;integrated=(hello[3]&Frames.INTEGRATED)!=0;roomPvp=(hello[3]&Frames.ROOM_PVP)!=0;}
    }

    private static void count(byte[] bytes) {
        if(bytes.length==0) return;
        var pair=traffic.computeIfAbsent((int)bytes[0],k->new long[2]);
        pair[0]++; pair[1]+=bytes.length;
    }
    public static String stats() {
        String[] names={"?","full","delta","clear","ack","hello","action","closed","resync","audio"};
        return "应用帧 次/字节 "+traffic.entrySet().stream().map(e->{
            int op=e.getKey();
            return (op>0&&op<names.length?names[op]:"?")+"="+e.getValue()[0]+"/"+e.getValue()[1];
        }).collect(Collectors.joining(" "));
    }
    private static void send(ServerPlayer p,byte[] message) {
        ServerPlayNetworking.send(p,new Down(message));
        count(message);
    }

    public static void register(boolean dedicated) {
        MusicFiles.register(dedicated);
        PayloadTypeRegistry.clientboundPlay().register(Hat.TYPE,Hat.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Hat.TYPE,Hat.CODEC);
        if(dedicated)ServerPlayNetworking.registerGlobalReceiver(Hat.TYPE,(msg,ctx)->{
            var p=ctx.player();var s=sessions.get(p.connection);int now=ctx.server().getTickCount();
            if(s==null||msg.style>2||!msg.id.equals(p.getUUID())||now-s.hatTick<2||s.hat==msg.style)return;
            s.hatTick=now;s.hat=msg.style;
            for(var viewer:ctx.server().getPlayerList().getPlayers())if(viewer!=p)Hat.show(viewer,p.getUUID(),s.hat);
        });
        PayloadTypeRegistry.clientboundPlay().register(Music.TYPE,Music.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Gallery.TYPE,Gallery.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Browse.TYPE,Browse.CODEC);
        if(dedicated)ServerPlayNetworking.registerGlobalReceiver(Browse.TYPE,(req,ctx)->{
            var p=ctx.player();var s=sessions.get(p.connection);var app=SmallGame.live;
            if(app==null||s==null||s.hidden||s.base==null||!s.base.view().page().equals("lobby")
                ||app.now<s.browseAfter||!s.allowed.contains(req.id)||s.source!=app.arenas.scenes.previews
                ||!ServerPlayNetworking.canSend(p,Preview.TYPE))return;
            var image=app.arenas.scenes.previews.get(req.id);
            if(image!=null){
                s.browseAfter=app.now+10;
                s.sentImages.put(req.id,image);
                ServerPlayNetworking.send(p,new Preview(req.id,image.pixels()));
            }
        });
        PayloadTypeRegistry.serverboundPlay().register(Notice.TYPE,Notice.CODEC);
        if(dedicated)ServerPlayNetworking.registerGlobalReceiver(Notice.TYPE,(msg,ctx)->{
            var live=SmallGame.live;
            if(live!=null&&enhanced(ctx.player())&&msg.flags()!=0)
                live.session(ctx.player()).fair.report(ctx.player(),msg.flags(),live);
        });
        PayloadTypeRegistry.serverboundPlay().register(Up.TYPE,Up.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Preview.TYPE,Preview.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Roster.TYPE,Roster.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Down.TYPE,Down.CODEC);
        if(dedicated)ServerPlayNetworking.registerGlobalReceiver(Up.TYPE,(payload,ctx)->{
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
            for(var peer:p.level().getServer().getPlayerList().getPlayers()){
                var state=sessions.get(peer.connection);
                if(state!=null&&state.hat!=0)Hat.show(p,peer.getUUID(),state.hat);
            }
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
                if(session.base!=null&&session.resend)SmallGame.refresh(p);
            }
        } catch(IOException ignored) {
            var live=SmallGame.live;
            if(live!=null)live.session(p).fair.incident(p,live,IncidentWindow.Kind.PROTOCOL);
        }
    }

    static String negotiation(ServerPlayer p){
        if(!ServerPlayNetworking.canSend(p,Down.TYPE))return "downstream unavailable";
        return sessions.containsKey(p.connection)?"accepted":"waiting for hello";
    }
    static boolean audio(ServerPlayer p){
        var s=p==null?null:sessions.get(p.connection);
        return s!=null&&s.audio;
    }
    static void audioContext(ServerPlayer p,Room room){
        var s=sessions.get(p.connection);
        if(s==null||!s.audio)return;
        String game=room!=null&&(room.contest!=null||room.game!=null&&!room.building)&&!room.finished?room.pack.id():"";
        if(s.game.equals(game)||!enhanced(p))return;
        byte[] bytes=new byte[1+game.length()];bytes[0]=Frames.AUDIO_CONTEXT;
        for(int i=0;i<game.length();i++)bytes[i+1]=(byte)game.charAt(i);
        send(p,bytes);s.game=game;
    }
    static boolean integrated(ServerPlayer p){
        var s=p==null?null:sessions.get(p.connection);
        return s!=null&&s.integrated;
    }
    public static boolean enhanced(ServerPlayer p) {
        return sessions.containsKey(p.connection) && ServerPlayNetworking.canSend(p,Down.TYPE);
    }
    public static void show(ServerPlayer p,View view) {
        Session session=sessions.get(p.connection);
        if(session==null || !enhanced(p)) return;
        var fields=Frames.compatibleFields(view,session.roomPvp);
        if(view.started()>0){
            ArrayList<Field> adjusted=null;
            for(int i=0;i<fields.size();i++){
                var f=fields.get(i);
                if(!"time".equals(f.id())||f.value().isEmpty())continue;
                if(adjusted==null)adjusted=new ArrayList<>(fields);
                adjusted.set(i,new Field(f.id(),f.label(),"",f.icon(),f.region()));
            }
            if(adjusted!=null)fields=adjusted;
        }
        if(session.base!=null&&!session.resend&&!session.hidden){
            var prev=session.base.view();
            if(view.deadline()==prev.deadline()&&view.started()==prev.started()&&view.key().equals(prev.key())
                &&view.page().equals(prev.page())&&view.title().equals(prev.title())
                &&fields.equals(prev.fields())&&view.buttons().equals(prev.buttons()))return;
        }
        var v=new View(view.key(),view.page(),view.title(),List.copyOf(fields),List.copyOf(view.buttons()),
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
        MusicFiles.leave(p);var old=sessions.remove(p.connection);
        if(old!=null&&old.hat!=0)for(var peer:p.level().getServer().getPlayerList().getPlayers())
            if(peer!=p)Hat.show(peer,p.getUUID(),0);
    }
}
