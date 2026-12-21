package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.component.ResolvableProfile;

/** Separate from placement so older servers can still read the original entrances. */
final class NpcSettings {
    record Look(String skin,String pose,String hand){
        static final Look DEFAULT=new Look("-","stand","auto");
        Look{
            if(skin.matches("[0-9a-fA-F]{32}"))skin=skin.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})","$1-$2-$3-$4-$5");
            Social.require(skin.equals("-")||skin.matches("[a-zA-Z0-9_]{1,16}")||
                skin.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"),"皮肤须为正版用户名、UUID 或 -");
            Social.require(Set.of("stand","crouch","swim","glide","wave").contains(pose),"姿势 stand / crouch / swim / glide / wave");
            Social.require(hand.equals("auto")||hand.equals("off"),"手持 auto / off");
        }
        ResolvableProfile profile(){
            return skin.length()==36?ResolvableProfile.createUnresolved(UUID.fromString(skin)):ResolvableProfile.createUnresolved(skin);
        }
        Pose stance(){
            return switch(pose){
                case "crouch"->Pose.CROUCHING;
                case "swim"->Pose.SWIMMING;
                case "glide"->Pose.FALL_FLYING;
                default->Pose.STANDING;
            };
        }
        Look change(String key,String value){
            return switch(key){
                case "skin"->new Look(value,pose,hand);
                case "pose"->new Look(skin,value,hand);
                case "hand"->new Look(skin,pose,value);
                default->throw new IllegalArgumentException("使用 skin / pose / hand");
            };
        }
        String line(){return skin+" "+pose+" "+hand;}
    }
    private final Path file;
    private final Map<String,Look> looks=new TreeMap<>();
    private int distance=64;
    private boolean invalid;
    NpcSettings(Path root){
        file=root.resolve("hub-npcs.properties");
        if(Files.notExists(file))return;
        try(var in=Files.newBufferedReader(file)){
            var settings=new Properties();
            settings.load(in);
            distance=parseDistance(settings.getProperty("distance","64"));
            settings.remove("distance");
            Social.require(settings.size()<=256,"外观记录过多");
            for(var key:settings.stringPropertyNames()){
                var a=settings.getProperty(key).split(" ");
                Social.require(key.matches("npc\\.[a-z0-9_-]{1,40}")&&a.length==3,"外观记录错误");
                looks.put(key.substring(4),new Look(a[0],a[1],a[2]));
            }
        }catch(IOException|RuntimeException e){
            invalid=true;looks.clear();distance=64;
            SmallGame.LOG.error("入口外观配置异常，保留原件，使用默认外观");
        }
    }
    private static int parseDistance(String value){
        Social.require(value.matches("[0-9]{1,3}")&&Integer.parseInt(value)>=8&&Integer.parseInt(value)<=128,"显示距离须为 8–128 格");
        return Integer.parseInt(value);
    }
    int distance(){return distance;}
    Look look(String game){return looks.getOrDefault(game,Look.DEFAULT);}
    void change(String id,String key,String value){
        Social.require(!invalid,"请先检查 hub-npcs.properties 并重启");
        var copy=new TreeMap<>(looks);
        int next=distance;
        if(id==null)next=parseDistance(value);
        else{
            Look look=look(id).change(key,value);
            if(look.equals(Look.DEFAULT))copy.remove(id);else copy.put(id,look);
            Social.require(copy.size()<=256,"外观记录过多");
        }
        var data=new Properties();
        data.setProperty("distance",Integer.toString(next));
        copy.forEach((game,look)->data.setProperty("npc."+game,look.line()));
        try{
            Path tmp=Files.createTempFile(file.getParent(),"hub-npcs-",".tmp");
            try{
                try(var out=Files.newBufferedWriter(tmp)){data.store(out,"SmallGame");}
                Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
        }catch(IOException e){throw new IllegalStateException("保存失败，原入口外观未更改",e);}
        looks.clear();looks.putAll(copy);distance=next;
    }
}
