package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** Compiled once per run. No registry access from the standalone pack validator. */
final class SupplyPlan {
    record Entry(String key,String category,int tier,int min,int max,int weight,int after,int until) {}
    record Phase(int from,int interval,int[] weights) {}
    record Award(Stack stack,int tier) {}
    final List<Entry> entries=new ArrayList<>();
    final List<Phase> phases=new ArrayList<>();
    final List<Stack> initial=new ArrayList<>();
    final Map<Integer,List<Stack>> bySeat=new HashMap<>();
    final int buildReduction,guaranteedBuild,eventInterval;
    final SurvivalPlan survival;
    final Map<String,Item> allowed=new HashMap<>();
    final boolean shared,building,rewards;
    static final Set<String> chain=Set.of("coin","kit","dice","box","hourglass","star");
    static final Set<String> powers=Set.of("coin","kit","feather","cloud","hourglass","dice","rewind","guard","magnet","wand","swap","rescue","box","miracle","star");
    static final Set<String> effects=Set.of("sprint","spring","drift","glide","air_step","dash","slow","repel");
    final Map<String,String> labels=new HashMap<>();
    static final Set<String> ordinary=Set.of(("""
        stone cobblestone oak_planks spruce_planks birch_planks dirt glass snow_block stone_bricks polished_andesite
        quartz_block bricks calcite ladder hay_block oak_leaves cherry_leaves moss_block pumpkin slime_block honey_block
        packed_ice ice cobweb wind_charge arrow apple bread carrot baked_potato cooked_chicken golden_apple poppy
        dandelion blue_orchid allium azure_bluet red_tulip white_tulip pink_tulip oxeye_daisy cornflower
        lily_of_the_valley clock carved_pumpkin note_block
        """).strip().split("\\s+"));
    static Item item(String key){
        if(powers.contains(key))return new Item(1,0);
        if(effects.contains(key))return new Item(2,0);
        if(ordinary.contains(key)||key.matches("(white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_(wool|concrete)"))
            return new Item(64,0);
        if(key.matches("(leather|chainmail|iron)_(helmet|chestplate|leggings|boots)"))
            return new Item(1,HEAD+List.of("helmet","chestplate","leggings","boots").indexOf(key.substring(key.indexOf('_')+1)));
        return switch(key){
            case "wooden_sword","stone_sword","iron_sword","water_bucket","bow","crossbow","shield","cake" -> new Item(1,0);
            case "egg","ender_pearl","snowball" -> new Item(16,0);
            default -> throw new IllegalArgumentException("rules.supply.pool 未授权物品 "+key);
        };
    }
    private static JsonArray array(JsonObject o,String key,int min,int max){
        check(o.has(key)&&o.get(key).isJsonArray(),"rules.supply."+key+" 须为数组");
        var a=o.getAsJsonArray(key);
        check(a.size()>=min&&a.size()<=max,"rules.supply."+key+" 数量 "+min+"–"+max);
        return a;
    }
    SupplyPlan(JsonObject spec,JsonObject mode,String modeId,Set<String> modes){
        this(spec,mode,modeId,modes,false);
    }
    private SupplyPlan(JsonObject spec,JsonObject mode,String modeId,Set<String> modes,boolean pillars){
        keys(spec,"eventInterval pool initial phases shared building survival rewards");
        rewards=spec.has("rewards");
        if(rewards)check(spec.get("rewards") instanceof JsonPrimitive p&&p.isBoolean()&&p.getAsBoolean(),"rewards 须显式为 true");
        building=spec.has("building");
        if(building)check(spec.get("building") instanceof JsonPrimitive b&&b.isBoolean()&&b.getAsBoolean(),"building 只能显式启用");
        if(mode!=null)keys(mode,"eventInterval phases shared initial buildReduction survival");
        if(mode!=null&&mode.has("survival"))check(spec.has("survival"),"模式生存规则需基础 survival");
        var eventSpec=mode!=null&&mode.has("eventInterval")?mode:spec;
        eventInterval=eventSpec.has("eventInterval")?exact(eventSpec,"eventInterval",300,72000):0;
        check(eventInterval==0||spec.has("eventInterval")&&exact(spec,"eventInterval",300,72000)%100==0&&eventInterval%100==0,
            "事件间隔需基础配置和整百 tick");
        var survivalSpec=mode!=null&&mode.has("survival")?mode:spec;
        survival=survivalSpec.has("survival")?SurvivalPlan.read(survivalSpec.getAsJsonObject("survival"),pillars):null;
        if(survival!=null&&survival.risingLava())check(spec.getAsJsonObject("survival").has("risingLava"),"模式熔岩需要基础 risingLava");
        if(rewards)check(survival!=null,"rewards 需要 survival");
        if(survival!=null)check(building,"生存曲线需启用 building");
        buildReduction=mode!=null&&mode.has("buildReduction")?exact(mode,"buildReduction",0,63):0;
        var selected=mode!=null&&mode.has("shared")?mode:spec;
        check(selected.get("shared") instanceof JsonPrimitive p && p.isBoolean(),"rules.supply.shared 须为布尔");
        shared=selected.get("shared").getAsBoolean();
        Set<String> ids=new HashSet<>();
        for(var e:array(spec,"pool",1,150)){
            var o=e.getAsJsonObject();
            keys(o,"id category tier min max weight after until modes label");
            String id=str(o,"id"),category=str(o,"category");
            var type=item(id);
            check(ids.add(id)&&category.matches("[a-z_]{1,20}"),"rules.supply.pool ID 重复或类别非法");
            int lo=exact(o,"min",1,type.limit()),hi=exact(o,"max",lo,type.limit());
            int after=o.has("after")?exact(o,"after",0,72000):0;
            int until=o.has("until")?exact(o,"until",after+1,72001):Integer.MAX_VALUE;
            if(id.equals("rescue")&&survival!=null)until=Math.min(until,survival.duration());
            var entry=new Entry(id,category,exact(o,"tier",0,4),lo,hi,exact(o,"weight",1,10000),after,until);
            if(o.has("modes")){
                var included=new HashSet<String>();
                for(var m:array(o,"modes",1,8)){
                    check(m.isJsonPrimitive()&&m.getAsJsonPrimitive().isString()&&modes.contains(m.getAsString())
                        &&included.add(m.getAsString()),"rules.supply.pool.modes 未知或重复模式");
                }
                if(!included.contains(modeId))continue;
            }
            if(powers.contains(id)||effects.contains(id)){
                check(rewards&&o.has("label"),"能力需要 rewards 和 label");
                check(!shared||!chain.contains(id),"同步补给不可有个人改池或额外抽取道具");
            }
            if(o.has("label"))labels.put(id,text(o.get("label"),16,"补给名称"));
            entries.add(entry);
            allowed.put(id,type);
        }
        if(rewards)check(entries.stream().anyMatch(x->x.category.equals("build")&&!chain.contains(x.key)&&x.after==0&&x.until==Integer.MAX_VALUE),
            "奖励需要常驻基础建筑");
        for(var e:array(mode!=null&&mode.has("initial")?mode:spec,"initial",0,3)){
            var o=e.getAsJsonObject();
            if(o.has("bySeat")){
                keys(o,"bySeat count");var keys=array(o,"bySeat",16,16);
                var row=new ArrayList<Stack>();
                for(var val:keys){
                    check(val instanceof JsonPrimitive p&&p.isString(),"bySeat 须用物品ID");
                    String id=val.getAsString();
                    check(!powers.contains(id)&&!effects.contains(id),"初始能力非法");
                    row.add(new Stack(id,exact(o,"count",1,allowed.computeIfAbsent(id,SupplyPlan::item).limit())));
                }
                bySeat.put(initial.size(),row);initial.add(row.getFirst());continue;
            }
            keys(o,"id count");
            String key=str(o,"id");
            check(!powers.contains(key)&&!effects.contains(key),"初始能力非法");
            initial.add(new Stack(key,exact(o,"count",1,allowed.computeIfAbsent(key,SupplyPlan::item).limit())));
        }
        // Apply after mode filtering. Mixed pools retain the original stack guarantee.
        guaranteedBuild=entries.stream().allMatch(x->x.min==1&&x.max==1)?1:12;
        int prev=-1;
        for(var e:array(mode!=null&&mode.has("phases")?mode:spec,"phases",1,5)){
            var o=e.getAsJsonObject();keys(o,"from interval weights");
            int from=exact(o,"from",prev+1,72000);
            check(prev>=0||from==0,"rules.supply.phases 须从 0 开始");prev=from;
            var a=array(o,"weights",5,5);int[] w=new int[5];
            for(int i=0;i<5;i++){
                var tmp=new JsonObject();tmp.add("weight",a.get(i));w[i]=exact(tmp,"weight",0,10000);
            }
            phases.add(new Phase(from,exact(o,"interval",30,100),w));
            // A permanent build fallback and a non-build option guarantee progress.
            var base=entries.stream().filter(x->x.after==0&&x.until==Integer.MAX_VALUE&&x.tier<3&&w[x.tier]>0).toList();
            check(base.stream().anyMatch(x->x.category.equals("build")&&x.max>=guaranteedBuild)
                && base.stream().anyMatch(x->!Set.of("build","fun").contains(x.category)),
                "rules.supply 每阶段须有常驻低档建筑(≥"+guaranteedBuild+")与非娱乐非建筑候选");
        }
        if(eventInterval!=0)check(initial.isEmpty()&&guaranteedBuild==1&&!allowed.containsKey("hourglass")
            &&phases.stream().allMatch(x->x.interval==100),"事件需要空初始、单件池、100 tick 间隔且不含 hourglass");
    }
    static SupplyPlan read(JsonObject rules,String mode,boolean pillars){
        var ids=new HashSet<String>();
        JsonObject options=null;
        if(rules.has("modes"))for(var m:rules.getAsJsonArray("modes")){
            var obj=m.getAsJsonObject();
            String id=str(obj,"id");ids.add(id);
            if(id.equals(mode)&&obj.has("supply"))options=obj.getAsJsonObject("supply");
        }
        return new SupplyPlan(rules.getAsJsonObject("supply"),options,mode,ids,pillars);
    }
    List<Stack> initial(int seat){
        var items=new ArrayList<>(initial);
        bySeat.forEach((index,row)->items.set(index,row.get(seat%row.size())));
        return List.copyOf(items);
    }
    Phase phase(long t){
        for(var p:phases.reversed())if(t>=p.from)return p;
        throw new IllegalArgumentException("补给时钟非法");
    }
    Stack kit(Random rng,long tick){
        var selected=extra(rng,tick,-1,true,"");
        return selected==null?null:new Stack(selected.key(),Math.min(16,allowed.get(selected.key()).limit()));
    }
    Stack extra(Random rng,long tick,int tier,boolean build,String exclude){
        int requested=tier;
        var candidates=entries.stream().filter(x->!chain.contains(x.key)&&!x.key.equals(exclude)
            &&tick>=x.after&&tick<x.until&&(requested<0||x.tier==requested)&&(!build||x.category.equals("build"))).toList();
        int[] weights=phase(tick).weights.clone();
        if(tier<0){
            var tiers=candidates.stream().map(Entry::tier).distinct().toList();
            int total=tiers.stream().mapToInt(i->weights[i]).sum();
            if(total==0)return null;
            int ticket=rng.nextInt(total),chosen=-1;
            for(int i:tiers)if((ticket-=weights[i])<0){chosen=i;break;}
            int group=chosen;
            candidates=candidates.stream().filter(x->x.tier==group).toList();
        }
        if(candidates.isEmpty())return null;
        int draw=rng.nextInt(candidates.stream().mapToInt(Entry::weight).sum());
        for(var x:candidates)if((draw-=x.weight)<0){
            int high=x.category.equals("build")?Math.max(x.min,x.max-buildReduction):x.max;
            return new Stack(x.key,rng.nextInt(x.min,high+1));
        }
        throw new IllegalStateException("奖励池异常");
    }
    final class Deck {
        final Random rng;
        final Deque<Entry> history=new ArrayDeque<>();
        Deck(long seed){rng=new Random(seed);}
        int lucky;
        boolean needsBuild(){
            return history.size()>=2&&history.stream().limit(2).noneMatch(e->e.category.equals("build"));
        }
        Award take(Entry x){
            history.addFirst(x);
            if(history.size()>6)history.removeLast();
            return new Award(new Stack(x.key,1),x.tier);
        }
        Award draw(long tick){
            var last=history.peekFirst();
            var previous=history.stream().skip(1).findFirst().orElse(null);
            boolean force=needsBuild();
            int[] w=phase(tick).weights.clone(),totals=new int[5];
            if(lucky>0){lucky--;for(int i=2;i<5;i++)w[i]*=2;}
            var eligible=new ArrayList<Entry>();
            for(var x:entries){
                if(tick<x.after||tick>=x.until||w[x.tier]==0||last==x)continue;
                if(force&&(!x.category.equals("build")||x.max<guaranteedBuild))continue;
                if(previous!=null&&last.category.equals(x.category)&&previous.category.equals(x.category))continue;
                if(x.category.equals("fun")&&history.stream().limit(3).anyMatch(y->y.category.equals("fun")))continue;
                if(x.tier>=3&&history.stream().limit(x.tier==3?2:6).anyMatch(y->y.tier==x.tier))continue;
                eligible.add(x);totals[x.tier]+=x.weight;
            }
            int sum=0;
            for(int i=0;i<5;i++)if(totals[i]>0)sum+=w[i];
            int n=rng.nextInt(sum),tier=0;
            while(totals[tier]==0||(n-=w[tier])>=0)tier++;
            n=rng.nextInt(totals[tier]);
            for(var x:eligible)if(x.tier==tier&&(n-=x.weight)<0){
                history.addFirst(x);if(history.size()>6)history.removeLast();
                int low=force?Math.max(x.min,guaranteedBuild):x.min;
                int high=x.category.equals("build")?Math.max(low,x.max-buildReduction):x.max;
                return new Award(new Stack(x.key,rng.nextInt(low,high+1)),tier);
            }
            throw new IllegalStateException("补给池耗尽");
        }
    }
}
