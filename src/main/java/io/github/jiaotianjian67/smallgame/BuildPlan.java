package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

public record BuildPlan(int min,int max,int grace,int stride,String template,ThemeBank topics,int voteTicks,
        int buildTicks,int reviewTicks,int statsTicks,int revealTicks,int minimumBlocks,int archiveDays){
    public static final Set<String> EXTRA=Set.of("arena:plots","items:creative","actors:floor","rules:topics",
        "rules:jury","rules:podium","views:plot_screen","storage:exhibits");
    public static BuildPlan read(Api.Pack pack){
        var data=pack.data();
        var required=new HashSet<String>();
        for(var e:data.getAsJsonObject("manifest").getAsJsonArray("requires"))required.add(e.getAsString());
        var expected=new HashSet<>(EXTRA);expected.addAll(Set.of("core:1","room:large"));
        check(required.equals(expected)&&pack.min()>=4&&pack.max()<=32,"建筑赛依赖或席位错误");
        var arena=data.getAsJsonObject("arena");keys(arena,"plots");
        var p=arena.getAsJsonObject("plots");keys(p,"stride template");
        String template=str(p,"template");
        check(template.matches("[a-z][a-z0-9_]{0,31}"),"非法模板标识");
        var r=data.getAsJsonObject("rules");keys(r,"topics contest");
        var o=r.getAsJsonObject("contest");
        keys(o,"voteTicks buildTicks reviewTicks statsTicks revealTicks minimumBlocks archiveDays");
        return new BuildPlan(pack.min(),pack.max(),pack.grace()*20,exact(p,"stride",48,128),template,new ThemeBank(r.getAsJsonObject("topics")),
            exact(o,"voteTicks",100,1200),exact(o,"buildTicks",200,12000),exact(o,"reviewTicks",100,600),
            exact(o,"statsTicks",20,400),exact(o,"revealTicks",20,400),exact(o,"minimumBlocks",1,729*32),exact(o,"archiveDays",1,90));
    }
}
