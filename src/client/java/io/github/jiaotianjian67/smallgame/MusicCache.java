package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

/** Client thread owns transfer state. Only verified catalog entries are opened as audio. */
final class MusicCache {
    private static final Path ROOT=FabricLoader.getInstance().getGameDir().resolve("cache/smallgame-music");
    private static final Set<String> ready=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Map<String,Long> retry=new HashMap<>();
    private static MusicFiles.Track active;
    private static byte[] data;
    private static int offset,epoch;
    private static long deadline;
    static void clear(){epoch++;active=null;data=null;ready.clear();retry.clear();}
    static boolean enabled(){return ClientPlayNetworking.canSend(MusicFiles.Ask.TYPE);}
    static MusicFiles.Track lookup(Identifier id){
        return id!=null&&id.getNamespace().equals("smallgame")?MusicFiles.events.get(id.getPath()):null;
    }
    static boolean has(MusicFiles.Track t){return t!=null&&ready.contains(t.name());}
    private static Path file(MusicFiles.Track t){return ROOT.resolve(t.hash()+".ogg");}
    static InputStream open(String name)throws IOException{
        var t=MusicFiles.files.get(name);
        if(!has(t))throw new IOException("Unverified track");
        return Files.newInputStream(file(t));
    }
    static boolean prepare(Identifier id){
        var t=lookup(id);
        if(t==null||has(t)||!enabled()||Minecraft.getInstance().getSoundManager().getSoundEvent(id)!=null)return true;
        long now=System.nanoTime();
        if(active!=null&&now>deadline)finish(active,false,"timeout");
        if(active!=null||now<retry.getOrDefault(t.name(),Long.MIN_VALUE))return false;
        active=t;deadline=now+30_000_000_000L;
        int token=++epoch;
        var mc=Minecraft.getInstance();
        CompletableFuture.supplyAsync(()->{
            try{return Files.size(file(t))==t.size()&&t.valid(Files.readAllBytes(file(t)));}
            catch(IOException ex){return false;}
        }).whenCompleteAsync((hit,ex)->{
            if(epoch!=token||active!=t)return;
            if(Boolean.TRUE.equals(hit)){finish(t,true,"cache");return;}
            if(!enabled()){clear();return;}
            data=new byte[t.size()];offset=0;
            ClientPlayNetworking.send(new MusicFiles.Ask(t.name()));
        },mc);
        return false;
    }
    static void receive(MusicFiles.Data part){
        var t=active;
        if(t==null||data==null||!t.name().equals(part.name()))return;
        int n=part.bytes().length;
        if(part.offset()!=offset||n==0||n>data.length-offset){finish(t,false,"invalid");return;}
        System.arraycopy(part.bytes(),0,data,offset,n);offset+=n;
        deadline=System.nanoTime()+30_000_000_000L;
        if(offset!=data.length)return;
        byte[] bytes=data;data=null;
        int token=epoch;
        CompletableFuture.supplyAsync(()->{
            if(!t.valid(bytes))return false;
            try{
                Files.createDirectories(ROOT);
                var temp=Files.createTempFile(ROOT,"track",".part");
                try{
                    Files.write(temp,bytes);
                    Files.move(temp,file(t),StandardCopyOption.REPLACE_EXISTING);
                    return true;
                }finally{Files.deleteIfExists(temp);}
            }catch(IOException ex){return false;}
        }).whenCompleteAsync((ok,ex)->{
            if(epoch==token&&active==t)finish(t,Boolean.TRUE.equals(ok),"network");
        },Minecraft.getInstance());
    }
    private static void finish(MusicFiles.Track t,boolean ok,String source){
        active=null;data=null;
        if(ok)ready.add(t.name());else retry.put(t.name(),System.nanoTime()+60_000_000_000L);
        LoggerFactory.getLogger("SmallGame").info("Music {} {} {}",t.name(),source,ok?"ready":"unavailable");
    }
}
