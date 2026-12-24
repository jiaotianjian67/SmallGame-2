package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.resources.Identifier;
import java.nio.file.*;
import java.io.IOException;
import com.mojang.authlib.SignatureState;

/** The game resolves Java profiles. No server-provided URLs, player IDs or texture packets. */
final class CharmSkins {
    record Skin(Identifier texture,boolean slim){}
    private static final Map<String,CompletableFuture<Skin>> cache=new LinkedHashMap<>();
    private static final Map<String,Long> retry=new HashMap<>();
    private record Avatar(String hash,boolean slim){
        Avatar{if(!hash.matches("[0-9a-f]{40,64}"))throw new IllegalArgumentException("texture");}
    }
    private static Path directory(){return Minecraft.getInstance().gameDirectory.toPath().resolve(".smallgame/avatars");}
    private static Avatar saved(String key){
        var path=directory().resolve("player-"+key+".txt");
        try{
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>90)return null;
            String[] info=Files.readString(path).split(" ");
            if(info.length!=2)return null;
            var avatar=new Avatar(info[0],Boolean.parseBoolean(info[1]));
            return Files.isRegularFile(directory().resolve(avatar.hash+".png"),LinkOption.NOFOLLOW_LINKS)?avatar:null;
        }catch(IOException|IllegalArgumentException ex){return null;}
    }
    private static void remember(String key,Avatar avatar){
        try{
            Path tmp=Files.createTempFile(directory(),"avatar-", ".tmp");
            try{
                Files.writeString(tmp,avatar.hash+" "+avatar.slim);
                Files.move(tmp,directory().resolve("player-"+key+".txt"),StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
        }catch(IOException ignored){} // Skin still usable for this session.
    }
    private static Avatar profile(Minecraft client,String name){
        var services=client.services();
        var entry=services.profileRepository().findProfileByName(name).orElseThrow();
        var result=services.sessionService().fetchProfile(entry.id(),true);
        if(result==null)throw new CompletionException(new IOException("profile unavailable"));
        var textures=services.sessionService().getTextures(result.profile());
        if(textures.signatureState()!=SignatureState.SIGNED||textures.skin()==null)throw new NoSuchElementException();
        var skin=textures.skin();
        return new Avatar(skin.getHash(),"slim".equals(skin.getMetadata("model")));
    }
    private static CompletableFuture<Skin> download(Minecraft client,Avatar avatar){
        var loader=new SkinTextureDownloader(client.getProxy(),client.getTextureManager(),client);
        return loader.downloadAndRegisterSkin(Identifier.parse("smallgame:avatar/"+avatar.hash),
            directory().resolve(avatar.hash+".png"),"https://textures.minecraft.net/texture/"+avatar.hash,true)
            .thenApply(t->new Skin(t.texturePath(),avatar.slim));
    }
    private static CompletableFuture<Skin> fresh(Minecraft client,String name,String key){
        return CompletableFuture.supplyAsync(()->profile(client,name))
            .thenComposeAsync(info->download(client,info).thenApplyAsync(skin->{remember(key,info);return skin;}),client);
    }
    static CompletableFuture<Skin> resolve(String name){return resolve(name,true);}
    private static CompletableFuture<Skin> resolve(String name,boolean manual){
        if(!CharmSet.valid(name))throw new IllegalArgumentException();
        var key=name.toLowerCase(Locale.ROOT);
        var old=cache.get(key);
        if(old!=null&&(!old.isCompletedExceptionally()||!manual&&System.nanoTime()<retry.getOrDefault(key,Long.MAX_VALUE)))return old;
        var client=Minecraft.getInstance();
        if(cache.size()>=32){
            for(var id:List.copyOf(cache.keySet())){
                if(cache.get(id).isDone()&&CharmSet.items().stream().noneMatch(e->e.name().equalsIgnoreCase(id))){
                    cache.remove(id);retry.remove(id);break;
                }
            }
        }
        var preset=PlayerPresets.find(key);
        CompletableFuture<Skin> request;
        if(!manual&&preset!=null&&!preset.hash().isEmpty())request=download(client,new Avatar(preset.hash(),preset.slim()));
        else{
            request=CompletableFuture.supplyAsync(()->saved(key)).thenComposeAsync(previous->{
                if(previous==null)return fresh(client,name,key)
                    .exceptionallyComposeAsync(first->fresh(client,name,key),CompletableFuture.delayedExecutor(800,TimeUnit.MILLISECONDS));
                var cached=download(client,previous);
                cached.thenAcceptAsync(skin->fresh(client,name,key).thenAcceptAsync(updated->{
                    var existing=cache.get(key);
                    if(existing!=null&&existing.state()==Future.State.SUCCESS&&existing.resultNow()==skin)
                        cache.put(key,CompletableFuture.completedFuture(updated));
                },client),client);
                return cached.exceptionallyComposeAsync(error->fresh(client,name,key),client);
            },client);
        }
        request.orTimeout(35,TimeUnit.SECONDS);
        cache.put(key,request);
        request.whenCompleteAsync((skin,error)->{
            if(error!=null&&cache.get(key)==request)retry.put(key,System.nanoTime()+30_000_000_000L);
        },client);
        return request;
    }
    static Skin lookup(String name){
        var future=cache.get(name.toLowerCase(Locale.ROOT));
        if(future==null&&cache.size()>=32&&cache.values().stream().filter(f->!f.isDone()).count()>=24)return null;
        if(future==null||future.isCompletedExceptionally())future=resolve(name,false);
        return future.state()==Future.State.SUCCESS?future.resultNow():null;
    }
}
