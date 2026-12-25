package io.github.jiaotianjian67.smallgame;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.client.resources.language.I18n;

/** Local packs remain usable. Missing albums use the verified server cache. */
final class MusicPlayer {
    private static final class Song extends AbstractTickableSoundInstance {
        boolean fade;
        Song(Identifier id){
            super(SoundEvent.createVariableRangeEvent(id),SoundSource.RECORDS,RandomSource.create());
            relative=true;attenuation=Attenuation.NONE;volume=.02f;
        }
        @Override public net.minecraft.client.sounds.WeighedSoundEvents resolve(net.minecraft.client.sounds.SoundManager mgr){
            var t=MusicCache.lookup(getIdentifier());
            if(!MusicCache.has(t))return super.resolve(mgr);
            var unit=net.minecraft.util.valueproviders.ConstantFloat.of(1);
            sound=new net.minecraft.client.resources.sounds.Sound(Identifier.parse("smallgame:cache/"+t.name()),
                unit,unit,1,net.minecraft.client.resources.sounds.Sound.Type.FILE,true,false,16);
            var event=new net.minecraft.client.sounds.WeighedSoundEvents(getIdentifier(),null);
            event.addSound(sound);return event;
        }
        public void tick(){
            if(fade){volume-=.035f;if(volume<=0){volume=0;stop();}}
            else volume=Math.min(.3f,volume+.018f);
        }
    }
    private static String scene="";
    private static int last,wait,available;
    private static String album="";
    private static final java.util.Map<String,Integer> positions=new java.util.HashMap<>();
    static int slots(String key){
        for(int i=Playlist.SIZE;i>1;i--)if(id(key,i)!=null)return i;
        return 1;
    }
    private static long retry;
    private static boolean once;
    private static Song song;
    private static Object resources;
    static Identifier id(String key,int slot){
        var mgr=Minecraft.getInstance().getSoundManager();
        var event=Identifier.parse("smallgame:music."+key+"."+slot);
        if(mgr.getSoundEvent(event)!=null||(MusicCache.enabled()&&MusicCache.lookup(event)!=null))return event;
        if(slot!=1)return null;
        String fallback=key.startsWith("play.")?"arcade":key.equals("event.awards")?"podium":"";
        if(fallback.isEmpty())return null;
        event=Identifier.parse("smallgame:"+fallback);
        return mgr.getSoundEvent(event)!=null||MusicCache.enabled()?event:null;
    }
    static String title(Identifier event,int slot){
        if(event==null)return "曲位 "+slot+" · 待添加";
        String name="smallgame."+event.getPath();
        if(I18n.exists(name))return I18n.get(name);
        var entry=MusicCache.lookup(event);if(entry!=null&&!entry.title().isEmpty())return entry.title();
        return switch(event.getPath()){
            case "arcade"->"像素赛场";case "podium"->"登上领奖台";default->"曲目 "+slot;
        };
    }
    static void enter(String key){
        if(!key.isEmpty()&&(!key.contains(".")||!Playlist.valid(key)))return;
        if(scene.equals(key))return;
        if(key.isEmpty())positions.clear();
        scene=key;last=positions.getOrDefault(key,0);reload();
    }
    static void reload(){
        if(song!=null){song.fade=true;song=null;}
        once=false;wait=0;retry=0;
    }
    static void tick(Minecraft mc){
        if(scene.isEmpty())return;
        if(resources!=mc.getResourceManager()){resources=mc.getResourceManager();reload();}
        if(wait-->0)return;
        wait=10;
        var mgr=mc.getSoundManager();
        if(song!=null&&mgr.isActive(song)){
            int playing=SuiteStream.playing;
            if(playing>0&&playing<=Playlist.SIZE&&(available&(1<<playing))!=0){
                if(last!=playing){last=playing;positions.put(album,last);}
                int next=PanelPrefs.mix.pick(album,available,last);
                if(next!=0&&next!=last)MusicCache.prepare(id(album,next));
            }
            return;
        }
        if(mc.options.getSoundSourceVolume(SoundSource.MASTER)<=0||mc.options.getSoundSourceVolume(SoundSource.RECORDS)<=0)return;
        if(System.nanoTime()<retry)return;
        song=null;
        if(once||!PanelPrefs.enabled(PanelPrefs.Channel.MUSIC)||!PanelPrefs.mix.allowed(scene))return;
        int bits=0;
        for(int i=1;i<=Playlist.SIZE;i++)if(id(scene,i)!=null)bits|=1<<i;
        int next=PanelPrefs.mix.pick(scene,bits,last);
        if(next==0){
            wait=100;
            if((scene.equals("event.christmas")||scene.equals("event.newyear"))&&bits==0){
                playHub(mc);
            }
            return;
        }
        if(!MusicCache.prepare(id(scene,next))){wait=1;return;}
        last=next;
        song=new Song(id(scene,next));
        if(!start(mc,scene,bits,next)){
            song=null;retry=System.nanoTime()+30_000_000_000L;return;
        }
        once=scene.equals("event.awards");
        wait=30;
    }
    private static boolean start(Minecraft mc,String key,int bits,int slot){
        for(int i=1;i<=Playlist.SIZE;i++)if(!PanelPrefs.mix.on(key,i))bits&=~(1<<i);
        album=key;available=PanelPrefs.mix.pinned(key)==slot?1<<slot:bits;
        SuiteStream.playing=slot;SuiteStream.selected=available;
        try{
            if(mc.getSoundManager().play(song)==net.minecraft.client.sounds.SoundEngine.PlayResult.NOT_STARTED)return false;
            positions.put(key,slot);return true;
        }
        finally{SuiteStream.selected=0;}
    }
    private static void playHub(Minecraft mc){
        if(!PanelPrefs.mix.allowed("hall.hub"))return;
        int bits=0;
        for(int i=1;i<=Playlist.SIZE;i++)if(id("hall.hub",i)!=null)bits|=1<<i;
        int slot=PanelPrefs.mix.pick("hall.hub",bits,last);
        if(slot!=0){if(!MusicCache.prepare(id("hall.hub",slot))){wait=1;return;}last=slot;song=new Song(id("hall.hub",slot));if(!start(mc,"hall.hub",bits,slot))retry=System.nanoTime()+30_000_000_000L;wait=30;}
    }
}
