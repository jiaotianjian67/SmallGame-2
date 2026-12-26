package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Bounded contract for hidden factions on administrator-provided maps. */
record RolePlan(MapVote.Policy maps,Map<String,Counts> modes,Map<String,List<Step>> steps,Map<String,RoleShop> shops,Clock clock,Drops drops,String waterDeath,boolean blockUse,Pursuit pursuit,Field field,boolean retainFigure) {
    long disconnectUntil(long now,int grace,boolean livingInMatch){
        return retainFigure&&livingInMatch?Long.MAX_VALUE:now+20L*grace;
    }
    record Field(int interval,int chance,boolean swordSpeed){
        static Field read(JsonObject o){
            keys(o,"interval chance swordSpeed");
            check(o.get("swordSpeed") instanceof JsonPrimitive flag&&flag.isBoolean(),"swordSpeed 须为布尔值");
            return new Field(exact(o,"interval",100,2400),exact(o,"chance",1,100),o.get("swordSpeed").getAsBoolean());
        }
    }
    record Pursuit(int swordDelay,int compassTicks,int bladeCost,boolean bladeUnlock,Map<String,String> sourceTitles){
        static Pursuit read(JsonObject o,Clock clock){
            keys(o,"swordDelay compassTicks bladeCost bladeUnlock sourceTitles");
            boolean unlock=o.has("bladeUnlock");
            if(unlock)check(o.get("bladeUnlock") instanceof JsonPrimitive f&&f.isBoolean()&&f.getAsBoolean()
                &&Set.of(5,10).contains(exact(o,"bladeCost",1,99))&&exact(o,"swordDelay",0,clock.reveal()+clock.protect())==200,
                "bladeUnlock 须为 true，bladeCost=5 或 10 且 swordDelay=200");
            var titles=new HashMap<String,String>();
            if(o.has("sourceTitles")){
                var map=o.getAsJsonObject("sourceTitles");
                check(map.size()<=64,"原投影名超过 64 项");
                for(var entry:map.entrySet()){
                    check(entry.getKey().matches("[a-z0-9_-]{1,40}"),"分区 ID 无效");
                    titles.put(entry.getKey(),text(entry.getValue(),32,"sourceTitles"));
                }
            }
            return new Pursuit(exact(o,"swordDelay",0,clock.reveal()+clock.protect()),
                exact(o,"compassTicks",0,clock.reveal()+clock.protect()+clock.play()),o.has("bladeCost")?exact(o,"bladeCost",1,99):0,unlock,Map.copyOf(titles));
        }
        String title(MapVote.Card card){return sourceTitles.getOrDefault(card.id(),card.title());}
    }
    record Step(int from,Counts counts){}
    Counts counts(String mode,int players){
        var count=modes.get(mode);
        for(var step:steps.getOrDefault(mode,List.of()))if(players>=step.from)count=step.counts;
        return count;
    }
    record Counts(int attackers,int investigators){
        int minimum(){return 2*(attackers+investigators);}
    }
    record Clock(int prepare,int reveal,int protect,int play,int result){}
    record Band(int min,int initial,int batch,int cap){}
    record Drops(int interval,int cooldown,int lifetime,int spacing,List<Band> bands){
        Band forCount(int alive){
            for(var b:bands.reversed())if(alive>=b.min)return b;
            throw new IllegalArgumentException("无存活者");
        }
    }
    static RolePlan read(Api.Pack pack){
        var data=pack.data();
        var arena=data.getAsJsonObject("arena");
        keys(arena,"mapPool");
        var policy=MapVote.Policy.parse(arena.getAsJsonObject("mapPool"));
        var rules=data.getAsJsonObject("rules");
        keys(rules,"modes roundTicks groundDrops environment pursuit field retainFigure");
        if(rules.has("retainFigure"))
            check(rules.get("retainFigure") instanceof JsonPrimitive flag&&flag.isBoolean(),"retainFigure 须为布尔值");
        String waterDeath="";
        boolean blockUse=true;
        if(rules.has("environment")){
            var env=rules.getAsJsonObject("environment");
            keys(env,"waterDeath blockUse");
            if(env.has("waterDeath"))waterDeath=text(env.get("waterDeath"),48,"waterDeath");
            if(env.has("blockUse")){
                var flag=env.get("blockUse");
                check(flag.isJsonPrimitive()&&flag.getAsJsonPrimitive().isBoolean(),"blockUse 必须为布尔值");
                blockUse=flag.getAsBoolean();
            }
            check(!waterDeath.isBlank()||!blockUse,"缺少环境限制");
        }
        var modes=new LinkedHashMap<String,Counts>();
        var steps=new HashMap<String,List<Step>>();
        var shops=new HashMap<String,RoleShop>();
        for(var elem:rules.getAsJsonArray("modes")){
            var m=elem.getAsJsonObject();
            keys(m,"id label description roles shop");
            String id=str(m,"id");
            check(id.matches("[a-z0-9_-]{1,24}"),"模式标识无效");
            str(m,"label");
            if(m.has("description"))text(m.get("description"),160,"description");
            var r=m.getAsJsonObject("roles");
            keys(r,"attackers investigators steps");
            var count=new Counts(exact(r,"attackers",1,4),exact(r,"investigators",1,4));
            if(r.has("steps")){
                check(r.get("steps").isJsonArray()&&r.getAsJsonArray("steps").size()>0&&r.getAsJsonArray("steps").size()<=4,"身份档位须有 1–4 项");
                var bands=new ArrayList<Step>();
                int last=count.minimum();
                for(var v:r.getAsJsonArray("steps")){
                    var band=v.getAsJsonObject();
                    keys(band,"from attackers investigators");
                    last=exact(band,"from",last+1,pack.max());
                    var next=new Counts(exact(band,"attackers",1,4),exact(band,"investigators",1,4));
                    check(next.minimum()<=last,"身份档人数不足");
                    bands.add(new Step(last,next));
                }
                steps.put(id,List.copyOf(bands));
            }
            if(m.has("shop"))shops.put(id,RoleShop.read(m.getAsJsonObject("shop")));
            check(modes.putIfAbsent(id,count)==null&&count.minimum()<=pack.max(),"身份人数越界或模式重复");
        }
        check(!modes.isEmpty()&&modes.size()<=8&&pack.min()>=modes.firstEntry().getValue().minimum()
            &&pack.max()<=32,"默认身份人数不符");
        var t=rules.getAsJsonObject("roundTicks");
        keys(t,"prepare reveal protect play result");
        var clock=new Clock(exact(t,"prepare",20,1200),exact(t,"reveal",20,400),exact(t,"protect",0,1200),
            exact(t,"play",200,12000),exact(t,"result",20,600));
        check(clock.prepare==pack.countdown()*20,"准备时间与清单不一致");
        var g=rules.getAsJsonObject("groundDrops");
        keys(g,"interval pointCooldown lifetime spacing steps");
        var bands=new ArrayList<Band>();
        for(var raw:g.getAsJsonArray("steps")){
            var step=raw.getAsJsonObject();
            keys(step,"min initial batch cap");
            var b=new Band(exact(step,"min",1,32),exact(step,"initial",1,64),exact(step,"batch",1,8),exact(step,"cap",1,64));
            check((bands.isEmpty()?b.min==1:b.min>bands.getLast().min)&&b.initial<=b.cap&&b.batch<=b.cap,"掉落档位无效");
            bands.add(b);
        }
        check(!bands.isEmpty(),"缺少掉落档位");
        return new RolePlan(policy,Map.copyOf(modes),Map.copyOf(steps),Map.copyOf(shops),clock,new Drops(exact(g,"interval",20,1200),
            exact(g,"pointCooldown",0,1200),exact(g,"lifetime",20,6000),exact(g,"spacing",1,32),List.copyOf(bands)),waterDeath,blockUse,
            rules.has("pursuit")?Pursuit.read(rules.getAsJsonObject("pursuit"),clock):new Pursuit(0,0,0,false,Map.of()),
            rules.has("field")?Field.read(rules.getAsJsonObject("field")):null,
            rules.has("retainFigure")&&rules.get("retainFigure").getAsBoolean());
    }
}
