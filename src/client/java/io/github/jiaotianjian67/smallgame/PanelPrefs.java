package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

final class PanelPrefs {
    enum Part{
        BACK("面板背景"),BUTTON("按钮和列表"),DECISION("确认与取消"),HOME("返回主城"),TOP("标题和礼物"),HUD("局内右侧提示"),SNOW("覆雪和飘雪"),
        NAV("左侧导航"),FILTER("分类标签"),CARDS("游戏卡片"),PREVIEW("首页预览"),
        SCROLL("滚动条"),TIMER("倒计时和进度条"),TIPS("悬浮提示"),FOOT("底角装饰");
        final String title;
        Part(String title){this.title=title;}
        boolean winter(){return skin()==PanelSkin.CHRISTMAS;}
        boolean newYear(){return skin()==PanelSkin.NEW_YEAR;}
        PanelSkin skin(){var fixed=skins.get(this);return fixed==null||fixed==PanelSkin.AUTO?PanelSkin.current():fixed;}
        void toggle(){skins.put(this,skin().next());save();}
    }
    static final Playlist mix=new Playlist();
    enum Channel{CLICK,GAME,MUSIC}
    static final EnumMap<Part,PanelSkin> skins=new EnumMap<>(Part.class);
    private static final EnumSet<Channel> muted=EnumSet.noneOf(Channel.class);
    private static final Map<String,Boolean> overrides=new LinkedHashMap<>();
    private static Path file;
    static boolean english,reduce,temporary,compact;
    static void load(Path dir){
        file=dir.resolve("smallgame-controls.properties");
        UiLayout.values.clear();skins.clear();muted.clear();overrides.clear();compact=english=reduce=temporary=false;
        var p=new Properties();
        try{
            if(!Files.isRegularFile(file)||Files.size(file)>32768)return;
            try(var reader=Files.newBufferedReader(file)){p.load(reader);}
            UiLayout.load(p);mix.read(p);
            for(String key:p.stringPropertyNames())if(key.matches("MUSIC[.][a-z][a-z0-9_]{0,23}")&&"off".equals(p.getProperty(key))){
                String scene="play."+key.substring(6);
                if(!p.containsKey("mix."+scene)&&mix.on(scene,0))mix.toggle(scene,0);
            }
            for(var item:Part.values())if(p.containsKey(item.name()))skins.put(item,PanelSkin.valueOf(p.getProperty(item.name())));
            for(var channel:Channel.values())if("off".equals(p.getProperty(channel.name())))muted.add(channel);
            for(String key:p.stringPropertyNames())if(overrides.size()<256&&key.matches("(MUSIC|GAME)[.][a-z][a-z0-9_]{0,23}")){
                String v=p.getProperty(key);
                if("on".equals(v)||"off".equals(v))overrides.put(key,"on".equals(v));
            }
            english="en".equals(p.getProperty("language"));
            compact=Boolean.parseBoolean(p.getProperty("compact"));
            reduce=Boolean.parseBoolean(p.getProperty("reduce"));
        }catch(Exception ignored){temporary=true;}
    }
    static boolean enabled(Channel channel){return !muted.contains(channel);}
    static boolean enabled(Channel channel,String id){return overrides.getOrDefault(channel+"."+id,enabled(channel));}
    static boolean custom(Channel channel,String id){return overrides.containsKey(channel+"."+id);}
    static void cycle(Channel channel,String id){
        if(channel==Channel.CLICK||!id.matches("[a-z][a-z0-9_]{0,23}"))return;
        String key=channel+"."+id;
        if(!overrides.containsKey(key)){
            if(overrides.size()>=256)overrides.remove(overrides.keySet().iterator().next());
            overrides.put(key,!enabled(channel));
        }else if(overrides.get(key)!=enabled(channel))overrides.put(key,enabled(channel));
        else overrides.remove(key);
        save();
    }
    static void toggle(Channel channel){if(!muted.remove(channel))muted.add(channel);save();}
    static void click(){
        if(enabled(Channel.CLICK))Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(),1.15f,.22f));
    }
    static void save(){
        var p=new Properties();
        mix.write(p);UiLayout.save(p);p.setProperty("compact",""+compact);
        overrides.forEach((key,on)->{if(!key.startsWith("MUSIC."))p.setProperty(key,on?"on":"off");});
        skins.forEach((part,skin)->p.setProperty(part.name(),skin.name()));
        for(var channel:muted)p.setProperty(channel.name(),"off");
        p.setProperty("language",english?"en":"zh");p.setProperty("reduce",""+reduce);
        temporary=true;
        try{
            Files.createDirectories(file.getParent());
            var temp=Files.createTempFile(file.getParent(),"controls-",".tmp");
            try{
                try(var out=Files.newBufferedWriter(temp)){p.store(out,null);}
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                temporary=false;
            }finally{Files.deleteIfExists(temp);}
        }catch(Exception ignored){}
    }
}
