package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;

/** One decoder at a time. The audio queue receives the next track in the same read. */
public final class SuiteStream implements AudioStream {
    private final ResourceProvider source;
    private final String prefix;
    private final int slots;
    private int slot;
    private AudioStream stream;
    private final AudioFormat format;
    static int selected;
    static volatile int playing;
    SuiteStream(ResourceProvider source,String prefix,int slots,int slot,AudioStream first){
        this.source=source;this.prefix=prefix;this.slots=slots;this.slot=slot;
        stream=first;format=first.getFormat();playing=slot;
    }
    public static CompletableFuture<AudioStream> cached(Identifier path){
        if(selected==0||!path.getNamespace().equals("smallgame")||!path.getPath().startsWith("sounds/cache/"))return null;
        String name=path.getPath().substring(13);
        if(!name.endsWith(".ogg"))return null;
        String track=name.substring(0,name.length()-4);
        if(!MusicFiles.files.containsKey(track))return null;
        int mask=selected;
        return CompletableFuture.supplyAsync(()->{
            try{
                var input=MusicCache.open(track);
                try{
                    AudioStream first=new JOrbisAudioStream(input);
                    if(!track.startsWith("ost/"))return first;
                    int end=track.lastIndexOf('_')+1;
                    return new SuiteStream(null,track.substring(0,end),mask,Integer.parseInt(track.substring(end)),first);
                }catch(IOException|RuntimeException ex){input.close();throw ex;}
            }catch(IOException e){throw new java.io.UncheckedIOException(e);}
        });
    }
    public static CompletableFuture<AudioStream> attach(ResourceProvider source,Identifier path,CompletableFuture<AudioStream> first){
        int mask=selected;
        String name=path.getPath();
        if(mask==0||!path.getNamespace().equals("smallgame")||!name.matches("sounds/ost/a[0-9]{2}_([1-9]|1[0-9]|20)[.]ogg"))return first;
        int pos=name.lastIndexOf('_')+1;
        int start=Integer.parseInt(name.substring(pos,name.length()-4));
        if((mask&(1<<start))==0)return first;
        return first.thenApply(s->new SuiteStream(source,name.substring(7,pos),mask,start,s));
    }
    public AudioFormat getFormat(){return format;}
    public ByteBuffer read(int bytes)throws IOException{
        ByteBuffer data=stream.read(bytes);
        if(data.hasRemaining()||bytes<=0)return data;
        do{slot=slot%Playlist.SIZE+1;}while((slots&(1<<slot))==0);
        String name=prefix+slot;
        var local=Identifier.parse("smallgame:sounds/"+name+".ogg");
        boolean packed=source!=null&&source.getResource(local).isPresent();
        if(!packed&&!MusicCache.has(MusicFiles.files.get(name)))return data;
        stream.close();
        var input=packed?source.open(local):MusicCache.open(name);
        try{stream=new JOrbisAudioStream(input);}
        catch(IOException|RuntimeException ex){input.close();throw ex;}
        if(!format.matches(stream.getFormat()))throw new IOException("OST audio format changed");
        playing=slot;
        return stream.read(bytes);
    }
    public void close()throws IOException{stream.close();}
}
