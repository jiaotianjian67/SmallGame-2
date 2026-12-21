package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonObject;
import static io.github.jiaotianjian67.smallgame.Schema.*;

record RoleShop(int min,int max,Map<Good,Integer> prices){
    enum Good {
        SPEED("疾跑糖"),INVISIBLE("隐身药水"),SMOKE("烟雾弹"),FLASH("闪光弹"),
        PEARL("传送珍珠"),RADAR("侦查雷达"),CHARM("护身符"),BOX("幸运盲盒");
        final String label;
        Good(String label){this.label=label;}
    }
    static RoleShop read(JsonObject o){
        keys(o,"min max prices");
        int min=exact(o,"min",1,10);
        var prices=new EnumMap<Good,Integer>(Good.class);
        var raw=o.getAsJsonObject("prices");
        keys(raw,"speed invisible smoke flash pearl radar charm box");
        for(var good:Good.values()){
            var id=good.name().toLowerCase(Locale.ROOT);
            if(raw.has(id))prices.put(good,exact(raw,id,1,99));
        }
        check(prices.size()>=3,"至少配置三种商品");
        return new RoleShop(min,exact(o,"max",min,10),Map.copyOf(prices));
    }
    List<Good> offers(Random random){
        var all=new ArrayList<>(EnumSet.copyOf(prices.keySet()));
        Collections.shuffle(all,random);
        return List.copyOf(all.subList(0,3));
    }
    Good draw(Random random){
        var options=EnumSet.copyOf(prices.keySet());options.remove(Good.BOX);
        return List.copyOf(options).get(random.nextInt(options.size()));
    }
}
