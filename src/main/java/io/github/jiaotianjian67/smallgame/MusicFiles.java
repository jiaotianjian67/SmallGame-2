package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Only the bundled catalog can select bytes. No network paths, URLs or arbitrary pack installation. */
final class MusicFiles {
    static final int BLOCK=49152;
    static final Map<String,Track> events=new HashMap<>(), files=new HashMap<>();
    static {
        try(var in=new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                MusicFiles.class.getResourceAsStream("/smallgame-music.tsv")),StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                String[] f=line.split("\t",-1);
                Track t=new Track(f[1],f[2],Integer.parseInt(f[3]),f[4]);
                var existing=files.putIfAbsent(t.name,t);
                if(existing!=null&&!existing.equals(t))throw new IOException("同名音乐摘要冲突");
                if(events.putIfAbsent(f[0],existing==null?t:existing)!=null)throw new IOException("音乐事件重复");
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    record Track(String name,String hash,int size,String title){
        boolean valid(byte[] bytes){
            try{return bytes.length==size&&HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)).equals(hash);}
            catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
        }
        byte[] read(){
            Path dir=FabricLoader.getInstance().getConfigDir().resolve("smallgame/music");
            try(var z=new ZipFile(dir.resolve(name.startsWith("ost/")?"SmallGame-OST.zip":"SmallGame-Music.zip").toFile())){
                var e=z.getEntry("assets/smallgame/sounds/"+name+".ogg");
                if(e!=null&&e.getSize()==size)try(var in=z.getInputStream(e)){
                    byte[] b=in.readNBytes(size);
                    if(valid(b))return b;
                }
            }catch(IOException ignored){}
            return new byte[0];
        }
    }
    record Ask(String name) implements CustomPacketPayload {
        static final Type<Ask> TYPE=new Type<>(Identifier.parse("smallgame:track_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Ask> CODEC=StreamCodec.of(
            (b,v)->b.writeUtf(v.name,24),b->new Ask(b.readUtf(24)));
        public Type<Ask> type(){return TYPE;}
    }
    record Data(String name,int offset,byte[] bytes) implements CustomPacketPayload {
        static final Type<Data> TYPE=new Type<>(Identifier.parse("smallgame:track_data_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,Data> CODEC=StreamCodec.of(
            (b,v)->b.writeUtf(v.name,24).writeVarInt(v.offset).writeByteArray(v.bytes),
            b->new Data(b.readUtf(24),b.readVarInt(),b.readByteArray(BLOCK)));
        public Type<Data> type(){return TYPE;}
    }
    private static final class Transfer {
        final ServerPlayer player;
        final Track track;
        final CompletableFuture<byte[]> data;
        int offset;
        Transfer(ServerPlayer p,Track t){
            player=p;track=t;
            data=pending.stream().filter(x->x.track==t).map(x->x.data).findFirst()
                .orElseGet(()->CompletableFuture.supplyAsync(t::read).exceptionally(ex->new byte[0]));
        }
    }
    private static final ArrayDeque<Transfer> pending=new ArrayDeque<>();
    private static final Map<UUID,Long> next=new HashMap<>();
    static void register(boolean dedicated){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Data.TYPE,Data.CODEC);
        if(!dedicated)return;
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(req,ctx)->{
            var p=ctx.player();var t=files.get(req.name);var app=SmallGame.live;
            if(app==null||t==null||!Wire.enhanced(p)||!ServerPlayNetworking.canSend(p,Data.TYPE)
                ||pending.size()>=64||next.getOrDefault(p.getUUID(),0L)>app.now
                ||pending.stream().anyMatch(x->x.player==p))return;
            next.put(p.getUUID(),app.now+2);
            pending.add(new Transfer(p,t));
        });
    }
    static void leave(ServerPlayer p){
        next.remove(p.getUUID());pending.removeIf(x->x.player==p);
    }
    static void clear(){next.clear();pending.clear();}
    static void tick(){
        int budget=10;
        for(int i=pending.size();i>0&&budget>0;i--){
            var x=pending.remove();
            if(x.player.hasDisconnected())continue;
            byte[] b=x.data.getNow(null);
            if(b==null){pending.add(x);continue;}
            for(int j=0;j<2&&budget>0;j++){
                int end=Math.min(b.length,x.offset+BLOCK);
                ServerPlayNetworking.send(x.player,new Data(x.track.name,x.offset,Arrays.copyOfRange(b,x.offset,end)));
                budget--;x.offset=end;
                if(end==b.length)break;
            }
            if(x.offset<b.length)pending.add(x);
        }
    }
}
