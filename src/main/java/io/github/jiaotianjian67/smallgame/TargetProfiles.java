package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Validated room choices, independent of the selected scoring mode. */
record TargetProfiles(String initial,Map<String,Profile> choices){
    record Look(String entity,String name,String variant,int color,boolean particle){}
    record Profile(String id,String label,Map<String,Look> looks){}
    private static final Set<String> CATS=Set.of("tabby","black","red","siamese","british_shorthair","calico",
        "persian","ragdoll","white","jellie","all_black");

    private static String key(JsonObject obj,String field){
        String key=str(obj,field);
        check(key.matches("[a-z][a-z0-9_]{0,23}"),"外观短键无效");
        return key;
    }
    private static String label(JsonObject obj,String field,int limit){
        String value=text(obj.get(field),limit,field);
        check(!value.contains("§"),"外观文本不允许格式码");
        return value;
    }
    private static void collect(JsonObject targets,Set<String> union,boolean enabled){
        var seen=new HashSet<String>();
        for(var raw:targets.getAsJsonArray("templates")){
            var template=raw.getAsJsonObject();
            check(enabled==template.has("key"),"外观与模板 key 需同时声明");
            if(!enabled)continue;
            String key=key(template,"key");
            check(seen.add(key),"模式内重复目标 key");
            union.add(key);
        }
    }
    static TargetProfiles read(JsonObject rules){
        if(rules==null||!rules.has("targets"))return null;
        boolean enabled=rules.has("targetProfiles");
        var all=new HashSet<String>();
        collect(rules.getAsJsonObject("targets"),all,enabled);
        if(rules.has("modes"))for(var item:rules.getAsJsonArray("modes")){
            var mode=item.getAsJsonObject();
            if(mode.has("targets"))collect(mode.getAsJsonObject("targets"),all,enabled);
        }
        if(!enabled)return null;
        var profiles=rules.getAsJsonObject("targetProfiles");
        keys(profiles,"default choices");
        String initial=key(profiles,"default");
        var choices=new LinkedHashMap<String,Profile>();
        var entries=profiles.getAsJsonArray("choices");
        check(entries.size()>=1&&entries.size()<=8,"目标预设需要 1–8 项");
        for(var raw:entries){
            var p=raw.getAsJsonObject();
            keys(p,"id label entity looks");
            String id=key(p,"id"),entity=str(p,"entity");
            check(Set.of("minecraft:wolf","minecraft:cat","minecraft:fox","minecraft:fish","minecraft:chicken").contains(entity),"不支持的目标物种");
            var looks=new HashMap<String,Look>();
            for(var entry:p.getAsJsonArray("looks")){
                var o=entry.getAsJsonObject();
                keys(o,"key name variant color particle");
                String k=key(o,"key"),variant=o.has("variant")?str(o,"variant"):"";
                check(switch(entity){
                    case "minecraft:fish"->Set.of("cod","salmon","tropical_fish","pufferfish").contains(variant);
                    case "minecraft:chicken"->Set.of("warm","cold","temperate").contains(variant);
                    case "minecraft:cat"->CATS.contains(variant);
                    case "minecraft:fox"->Set.of("red","snow").contains(variant);
                    default->!o.has("variant");
                },"目标物种和变种不匹配");
                String color=o.has("color")?str(o,"color"):"";
                check(!o.has("color")||color.matches("[0-9a-fA-F]{6}"),"目标颜色须为六位 RGB");
                var flag=o.get("particle");
                check(flag==null||flag.isJsonPrimitive()&&flag.getAsJsonPrimitive().isBoolean(),"particle 须为布尔");
                boolean particle=flag!=null&&flag.getAsBoolean();
                check(!particle||!color.isEmpty(),"粒子需要 color");
                check(looks.putIfAbsent(k,new Look(entity,label(o,"name",32),variant,
                    color.isEmpty()?-1:Integer.parseInt(color,16),particle))==null,"外观 key 重复");
            }
            check(looks.keySet().equals(all),"外观需完整覆盖各模式模板");
            check(choices.putIfAbsent(id,new Profile(id,label(p,"label",16),Map.copyOf(looks)))==null,"目标预设重复");
        }
        check(choices.containsKey(initial),"默认目标预设不存在");
        return new TargetProfiles(initial,Collections.unmodifiableMap(choices));
    }
}
