package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import com.google.gson.stream.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Structural checks are shared by imports and command drafts. */
final class Schema {
    private static final Set<String> CAPABILITIES = Set.of("core:1","arena:underlay","views:hotbar","arena:patterns","rules:exclude_previous",
                "arena:circle","effects:step_sound","items:retained_pool","items:timed","items:double_jump_feather",
                "arena:scatter","rules:repeat_chance","items:repeat_from","room:sparse_stages",
                "rules:kit","room:large","arena:radius_steps","arena:cover","items:field_pickups","items:loadout","arena:segmented_cover","room:target_distance",
                "room:modes","items:knockback_snowball","arena:inner_margin","rules:ownership","rules:holder_reach","rules:transfer_assist","items:holder_speed",
                "items:supply_events","targets:effects","targets:events","targets:agility","targets:pick","targets:wander","targets:armor","targets:wolf","room:target_profiles","targets:species","targets:feedback","targets:self_status","targets:capture","scores:events","items:rewards","rules:rising_lava","rules:survival_curve","items:building","items:storage","items:supply","arena:cover_terrain","arena:shape_pool","arena:size_steps","arena:large_cover","arena:harvest_base","effects:zone_materials","arena:pillars","arena:islands","arena:enclosure","arena:large_enclosure","arena:expanded_enclosure","arena:landing","rules:landing","arena:seat_seals","rules:landing_penalty","rules:landing_life","rules:mixed_landing","rules:landing_health","rules:landing_capture","arena:territory","items:floor_tool","rules:territory","rules:territory_expansion","rules:search","arena:search_pool","rules:scored_capture","items:role_tools","views:disguise","views:extended_shapes","rules:free_look","items:area_tools","rules:area_events","arena:material_stages","rules:zones","rules:zone_terrain","effects:zone_projection","rules:survival_goal","rules:finish_on_last_alive","arena:map_pool","rules:private_roles","items:ground_drops","rules:role_environment","rules:role_pursuit","rules:blade_unlock","rules:role_field");
    static final Set<String> PARTS = Set.of("manifest", "arena", "rules", "views");
    private static final Set<String> BLOCKS = Set.of("sandstone","stone","glass","quartz_block","smooth_stone",
        "gold_block","red_wool","blue_wool","yellow_wool","lime_wool","white_wool","black_wool","purple_wool",
        "cyan_wool","orange_wool","magenta_wool","green_wool","gray_wool","brown_wool","light_blue_wool","pink_wool","light_gray_wool");

    static void check(boolean ok, String error) {
        if (!ok) throw new IllegalArgumentException(error);
    }

    static JsonElement parse(String text) throws IOException {
        try (var r = new JsonReader(new StringReader(text))) {
            r.setStrictness(Strictness.STRICT);
            JsonElement result = read(r, 0);
            check(r.peek() == JsonToken.END_DOCUMENT, "JSON 尾部多余内容");
            return result;
        }
    }

    private static JsonElement read(JsonReader r, int depth) throws IOException {
        check(depth <= 12, "JSON 嵌套超过 12");
        return switch (r.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject out = new JsonObject();
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    check(k.matches("[a-zA-Z][a-zA-Z0-9_]{0,31}") && !out.has(k), "非法或重复字段 " + k);
                    out.add(k, read(r, depth+1));
                }
                r.endObject();
                yield out;
            }
            case BEGIN_ARRAY -> {
                JsonArray out = new JsonArray();
                int cap=switch(r.getPath()){
                    case "$.topics.rows"->1024;
                    case "$.guess.rows"->GuessCycle.MAX_ROWS;
                    case "$.supply.pool"->150;
                    case "$.enclosure.obstacles","$.search.compact.enclosure.obstacles"->96;
                    case "$.search.decor","$.search.compact.decor"->192;
                    default->64;
                };
                r.beginArray();
                while (r.hasNext()) {
                    check(out.size() < cap, "数组超过 "+cap);
                    out.add(read(r, depth+1));
                }
                r.endArray();
                yield out;
            }
            case STRING -> new JsonPrimitive(r.nextString());
            case BOOLEAN -> new JsonPrimitive(r.nextBoolean());
            case NUMBER -> new JsonPrimitive(Integer.parseInt(r.nextString()));
            default -> throw new IllegalArgumentException("JSON 字段不支持 " + r.getPath());
        };
    }

    static String text(JsonElement v, int len, String key) {
        check(v instanceof JsonPrimitive p && p.isString() && !p.getAsString().isBlank()
            && p.getAsString().length() <= len && p.getAsString().chars().noneMatch(Character::isISOControl), key+" 文本无效");
        return v.getAsString();
    }

    static String str(JsonObject o, String key) {
        return text(o.get(key), 48, key);
    }

    static int number(JsonObject o, String key, int min, int max) {
        check(o.get(key) instanceof JsonPrimitive p && p.isNumber(), key + " 须为整数");
        int n = o.get(key).getAsInt();
        check(n >= min && n <= max, key+" 范围 "+min+".."+max);
        return n;
    }

    private static String id(String value) {
        check(value.matches("[a-z][a-z0-9_]{0,23}"), "非法标识 "+value);
        return value;
    }

    private static String icon(JsonObject o) {
        String s = str(o, "icon");
        check(s.matches("minecraft:[a-z0-9_]+"), "非法物品资源 "+s);
        return s;
    }

    static void keys(JsonObject o,String allowed) {
        var names = List.of(allowed.split(" "));
        for (String key : o.keySet()) check(names.contains(key), "未定义字段 "+key);
    }

    private static final Pattern FORMULA = Pattern.compile("(players|[0-9]{1,4})(?:\\s*([+*\\-])\\s*([0-9]{1,4}))?");
    static int layers(JsonElement value, int players) {
        return layerCount(value,players,16);
    }
    static int effectiveLayers(JsonObject arena,int players){
        if(!arena.has("shape"))return layers(arena.get("layers"),players);
        int cap=arena.has("maxLayers")?number(arena,"maxLayers",1,20):20;
        return Math.min(cap,layerCount(arena.get("layers"),players,20));
    }
    private static int layerCount(JsonElement value,int players,int limit){
        Matcher m = FORMULA.matcher(value.getAsString());
        check(m.matches(), "arena.layers 表达式无效");
        int a = m.group(1).equals("players") ? players : Integer.parseInt(m.group(1));
        if (m.group(2) != null) {
            int b = Integer.parseInt(m.group(3));
            a = switch (m.group(2)) { case "+" -> a+b; case "-" -> a-b; default -> a*b; };
        }
        check(a >= 1 && (a <= limit || limit==20 && m.group(1).equals("players")), "arena.layers 超出 1.."+limit+"，人次 " + players);
        return a;
    }

    static Pack validate(JsonObject data, String hash) {
        JsonObject m = data.getAsJsonObject("manifest");
        keys(m,"format id name version mode description icon alias min max countdown grace level requires optional depends");
        number(m,"format",1,1);
        check(str(m,"level").equals("L1"), "当前仅支持 L1");
        Set<String> required = new HashSet<>();
        for (var v:m.getAsJsonArray("requires")) {
            String capability=text(v,48,"requires");
            check(CAPABILITIES.contains(capability)||BuildPlan.EXTRA.contains(capability)||GuessPlan.REQUIRED.contains(capability), "缺少必需能力 "+v);
            required.add(capability);
        }
        for (var v:m.getAsJsonArray("optional")) text(v,48,"optional");
        for (var v:m.getAsJsonArray("depends")) check(!id(text(v,24,"depends")).equals(str(m,"id")), "自依赖");
        check(str(m,"version").matches("\\d+\\.\\d+\\.\\d+"),"version 需要 x.y.z");
        int min=m.has("min")?exact(m,"min",1,128):2;
        int max=m.has("max")?exact(m,"max",1,128):16;
        check(min<=max,"最低人数不能超过上限");
        var pack = new Pack(id(str(m,"id")),str(m,"version"),hash,str(m,"name"),str(m,"mode"),
            text(m.get("description"),160,"description"),icon(m),id(str(m,"alias")),min,max,
            number(m,"countdown",1,60),number(m,"grace",0,60),data);
        JsonObject a = data.getAsJsonObject("arena");
        boolean kit=data.getAsJsonObject("rules").has("kit");
        check(kit==required.contains("rules:kit"),"rules:kit 能力与配置不符");
        if(kit)check(Collections.disjoint(a.keySet(),Set.of("plots","mapPool","searchPool","enclosure","landing","islands","cover","territory")),
            "kit 仅支持通用地板玩法");
        if(a.has("plots")){
            if(data.getAsJsonObject("rules").has("guess"))GuessPlan.validate(pack);
            else BuildPlan.read(pack);
            return validateViews(pack,required,a,Set.of(),false);
        }
        check(Collections.disjoint(required,GuessPlan.SPECIAL),"猜题能力需要 plots");
        check(Collections.disjoint(required,BuildPlan.EXTRA),"建筑赛能力需要 plots");
        check(required.contains("arena:search_pool")==a.has("searchPool"),"寻找地图池能力不匹配");
        if(a.has("searchPool")){
            boolean chase=a.has("shape")&&required.contains("rules:ownership")&&pack.max()<=32
                &&pack.ruleHas("modes")&&!data.getAsJsonObject("rules").getAsJsonArray("modes").isEmpty()
                &&data.getAsJsonObject("rules").getAsJsonArray("modes").asList().stream().allMatch(v->v.isJsonObject()&&v.getAsJsonObject().has("ownership"))
                &&!a.has("cover")&&!a.has("underlay");
            check(!a.has("mapPool")&&(chase||a.has("enclosure")&&(pack.ruleHas("search")||pack.ruleHas("targets"))),"投影地图需要寻找、捕捉或限时归属玩法");
            SearchMatch.policy(pack);
        }
        if(a.has("mapPool")){
            var needs=new java.util.HashSet<>(Set.of("core:1","room:modes","room:large","arena:map_pool",
                "rules:private_roles","items:ground_drops"));
            if(pack.data().getAsJsonObject("rules").has("environment"))needs.add("rules:role_environment");
            if(data.getAsJsonObject("rules").has("pursuit")){
                needs.add("rules:role_pursuit");
                if(data.getAsJsonObject("rules").getAsJsonObject("pursuit").has("bladeUnlock"))needs.add("rules:blade_unlock");
            }
            if(data.getAsJsonObject("rules").has("field"))needs.add("rules:role_field");
            check(required.equals(needs),"地图身份模式能力不匹配");
            RolePlan.read(pack);
            return validateViews(pack,required,a,Set.of(),false);
        }
        check(Collections.disjoint(required,Set.of("arena:map_pool","rules:private_roles","items:ground_drops","rules:role_environment","rules:role_pursuit","rules:blade_unlock","rules:role_field")),
            "缺少地图池配置");
        boolean expanded=required.contains("arena:expanded_enclosure");
        if(expanded)check(a.has("enclosure")&&required.contains("arena:large_enclosure")&&data.getAsJsonObject("rules").has("search"),
            "扩展街巷须声明大场地并启用寻找阵营");
        boolean stepped=a.has("radiusSteps"),covered=a.has("cover");
        if(a.has("shape")){
            keys(a,"shape radius radiusSteps maxLayers outerMargin innerMargin layers spacing palette underlay cover startDelay searchPool");
            if(a.has("startDelay"))check(exact(a,"startDelay",100,100)==100&&"tnt".equals(str(a,"underlay")),"开场保护仅适用 TNT 地板");
            check(required.contains("arena:circle") && str(a,"shape").equals("circle"),"圆形需声明 arena:circle");
            if(stepped){
                check(required.contains("arena:radius_steps"),"缺少 arena:radius_steps");
                check(!a.has("radius")&&!a.has("maxLayers"),"半径表与固定半径、层数上限互斥");
                check(a.get("radiusSteps").isJsonArray()&&!a.getAsJsonArray("radiusSteps").isEmpty(),"半径表不能为空");
                var rules=data.getAsJsonObject("rules");
                boolean staticZones=rules.has("zones")&&rules.get("zones").isJsonObject()
                    &&!rules.getAsJsonObject("zones").has("terrain")&&!covered&&!a.has("underlay")
                    &&!a.has("innerMargin")&&(!a.has("outerMargin")||exact(a,"outerMargin",0,6)==0);
                int radiusLimit=covered&&required.contains("arena:large_cover")?51:staticZones?20:17;
                int last=0,radius=4;
                for(var raw:a.getAsJsonArray("radiusSteps")){
                    check(raw.isJsonObject(),"半径档位须为对象");
                    var step=raw.getAsJsonObject();
                    keys(step,"from radius");
                    last=number(step,"from",last==0?min:last+1,last==0?min:max);
                    radius=number(step,"radius",radius,radiusLimit);
                }
            }else number(a,"radius",4,16);
            if(a.has("outerMargin"))number(a,"outerMargin",0,6);
        }else{
            if(a.has("territory")){
                keys(a,"territory layers spacing palette");
                check(min>=2&&max<=32&&exact(a,"layers",1,1)==1&&required.contains("arena:territory"),"领地需 arena:territory，2–32人");
                Territory.validate(a,max);
            }else if(a.has("landing")){
                keys(a,"size layers spacing palette landing");
                check(max<=32&&exact(a,"layers",1,1)==1&&required.contains("arena:landing"),"跳台需 arena:landing、单层、至多32席");
                LandingMatch.validate(a);
                if(a.getAsJsonObject("landing").has("seatSeals")){
                    check(required.contains("arena:seat_seals"),"缺少 arena:seat_seals");
                    check(a.getAsJsonObject("landing").getAsJsonArray("seatSeals").size()>=max,"seatSeals 不足最大席数");
                }
            }else if(a.has("islands")){
                if(a.has("pillars")){
                    keys(a,"islands pillars palette layers spacing");
                    check(required.contains("arena:pillars")&&new JsonPrimitive(true).equals(a.get("pillars")),"单格柱须声明 arena:pillars 并启用");
                }else keys(a,"islands center body tops palette layers spacing");
                check(required.contains("arena:islands")&&max<=(a.has("pillars")?32:16) && exact(a,"layers",1,1)==1,
                        "柱群需声明 arena:islands，单柱最多32人，岛屿最多16人");
                if(!a.has("pillars")){
                    var palette=a.getAsJsonObject("palette");
                    check(palette.has(str(a,"center")) && palette.has(str(a,"body")),"柱身或中心材质不在色板");
                    var tops=a.getAsJsonArray("tops");
                    var unique=new HashSet<String>();
                    for(var top:tops){
                        String key=text(top,32,"tops");
                        check(palette.has(key)&&unique.add(key),"柱顶材质重复或不在色板");
                    }
                    check(tops.size()==16,"柱顶材质需要16种");
                }
                var rules=data.getAsJsonObject("rules");
                check(!rules.has("zones")&&!rules.has("targets")&&Zones.goal(rules),"柱群需要独立生存终局");
            }else if(a.has("enclosure")){
                keys(a,"size layers spacing palette enclosure searchPool");
                check(required.contains("arena:enclosure") && exact(a,"layers",1,1)==1 && max<=(a.has("searchPool")?32:16),
                        "封闭场地需 arena:enclosure、单层，投影最多32人，内置场地最多16人");
                check(!data.getAsJsonObject("rules").has("zones"),"封闭场地禁止区域陷阱");
                check(exact(a,"size",9,expanded?63:39)<=25||required.contains("arena:large_enclosure"),"大场地需 arena:large_enclosure");
                var plan=enclosure(a,Math.min(max,16),expanded);
                var rule=data.getAsJsonObject("rules");
                if(plan.terrain.size()!=plan.roads.size())
                    check(rule.has("targets")&&required.contains("targets:wander")
                        &&flagTerrain(rule.getAsJsonObject("targets")),"一格障碍仅限地形移动目标");
                if(rule.has("search")){
                    check(min>=2&&required.containsAll(Set.of("rules:search","views:disguise")),"寻找阵营需两人及规则和外观能力");
                    var search=rule.getAsJsonObject("search");
                    for(String key:List.of("scoredCapture","roleTools","extendedShapes","freeLook"))if(search.has(key)){
                        String capability=switch(key){
                            case "scoredCapture"->"rules:scored_capture";
                            case "extendedShapes"->"views:extended_shapes";
                            case "freeLook"->"rules:free_look";
                            default->"items:role_tools";
                        };
                        check(required.contains(capability)&&search.get(key).isJsonPrimitive()
                            &&search.getAsJsonPrimitive(key).isBoolean(),"需布尔选项及能力 "+capability);
                    }
                    SearchMatch.validate(a,search,plan);
                }
            }else keys(a,"size sizeSteps shapePool layers spacing palette underlay cover materialStages");
            int size=a.has("islands")||a.has("territory")?9:number(a,"size",9,expanded?63:a.has("enclosure")?39:25);
            check(size%2==1,"arena.size 需要奇数");
            if(a.has("shapePool")){
                check(a.has("sizeSteps")&&required.contains("arena:shape_pool")&&required.contains("arena:patterns")
                    &&max<=32&&a.get("shapePool").isJsonArray(),"arena.shapePool 需要单层人数图案地板及 arena:shape_pool，最多 32 人");
                var pool=a.getAsJsonArray("shapePool");
                var used=new HashSet<String>();
                check(pool.size()>0&&pool.size()<=4,"arena.shapePool 需 1–4 个轮廓");
                for(var item:pool){
                    String shape=text(item,16,"shapePool");
                    check(FloorMask.TYPES.contains(shape)&&used.add(shape),"arena.shapePool 未知或重复轮廓");
                }
            }
            if(a.has("sizeSteps")){
                check(required.contains("arena:size_steps")&&required.contains("room:sparse_stages")
                    &&exact(a,"layers",1,1)==1&&!covered&&!a.has("underlay"),"人数边长仅限单层稀疏图案");
                var steps=a.getAsJsonArray("sizeSteps");
                check(!steps.isEmpty()&&steps.size()<=9,"边长档位 1–9");
                int last=0,side=7;
                for(var raw:steps){
                    var step=raw.getAsJsonObject();
                    keys(step,"from size timeBonusTicks");
                    if(step.has("timeBonusTicks"))check(a.has("shapePool")&&exact(step,"timeBonusTicks",0,40)>=0,"限时补偿只适用于形状池");
                    last=exact(step,"from",last+1,last==0?1:128);
                    side=exact(step,"size",side+2,a.has("shapePool")?37:25);
                    check(side%2==1&&side>=a.getAsJsonObject("palette").size()*2-2,"边长或调色板不匹配");
                    if(a.has("shapePool"))check(side>=19&&a.getAsJsonObject("palette").size()<=8,
                        "arena.shapePool 边长须 19–37 且颜色不超过 8");
                    ArenaGeometry.validateSpawns(side,last);
                }
            }
        }
        boolean backed=a.has("underlay");
        if(covered){
            check(required.contains("arena:cover")&&backed,"覆盖层需声明 arena:cover 并设置支撑");
            check(a.get("cover").isJsonObject(),"cover 须为对象");
            var cover=a.getAsJsonObject("cover");
            keys(cover,"material min max cooldownTicks lowerLayers holdTicks layersPerHarvest relief baseLayers terrain plan");
            if(cover.has("plan")){
                check(cover.has("terrain")&&cover.get("plan").isJsonObject()&&pack.max()<=32,
                    "多轮廓需立体地形、plan 对象、最多 32 人");
                var plan=CoverPlan.read(a);
                if(plan.schedule()!=null){
                    var end=pack.data().getAsJsonObject("rules").get("end");
                    var s=plan.schedule();
                    check(end.isJsonObject()&&end.getAsJsonObject().has("timeout")
                        &&s.first()+(s.steps()-1)*s.interval()+100<=end.getAsJsonObject().get("timeout").getAsInt(),
                        "塌陷结束需在限时前至少 100 刻");
                }
            }
            if(cover.has("terrain")){
                check(required.contains("arena:cover_terrain")&&stepped&&cover.has("baseLayers")&&cover.has("lowerLayers")
                    &&cover.get("terrain").isJsonObject(),"arena.cover.terrain 需分段底雪、半径表与 arena:cover_terrain");
                var terrain=cover.getAsJsonObject("terrain");
                keys(terrain,"hills spires");
                for(String key:List.of("hills","spires")){
                    check(terrain.has(key)&&terrain.get(key).isJsonArray()&&terrain.getAsJsonArray(key).size()==2,"terrain."+key+" 需要高度范围");
                    int last=key.equals("hills")?2:3;
                    for(var value:terrain.getAsJsonArray(key)){
                        var range=new JsonObject();range.add(key,value);
                        last=exact(range,key,last,key.equals("hills")?4:6);
                    }
                }
                for(var step:a.getAsJsonArray("radiusSteps"))
                    check(step.getAsJsonObject().get("radius").getAsInt()>=36,"地形需要半径至少 36");
            }
            if(cover.has("baseLayers"))check(required.contains("arena:harvest_base")&&Set.of(0,8).contains(exact(cover,"baseLayers",0,8))
                    &&exact(cover,"layersPerHarvest",2,2)==2,"底雪需声明能力且每次采集两片");
            if(cover.has("relief"))check(required.contains("arena:large_cover")&&stepped&&cover.get("relief").isJsonPrimitive()&&cover.getAsJsonPrimitive("relief").isBoolean(),"起伏需声明扩展覆盖层");
            check(str(cover,"material").equals("minecraft:snow"),"覆盖材质仅支持 minecraft:snow");
            number(cover,"max",number(cover,"min",1,8),8);
            if(cover.has("lowerLayers")||cover.has("holdTicks")||cover.has("layersPerHarvest")){
                if(cover.has("layersPerHarvest")){
                    int layers=number(cover,"layersPerHarvest",1,2);
                    check(cover.get("layersPerHarvest").getAsBigDecimal().compareTo(java.math.BigDecimal.valueOf(layers))==0,
                        "layersPerHarvest 须为整数 1 或 2");
                }
                check(required.contains("arena:segmented_cover"),"缺少 arena:segmented_cover");
                check(!cover.has("cooldownTicks"),"持续采集不能叠加 cooldownTicks");
                number(cover,"lowerLayers",8,8);
                number(cover,"holdTicks",1,40);
            }else number(cover,"cooldownTicks",1,40);
        }
        if(backed) {
            check(required.contains("arena:underlay"),"底层需声明 arena:underlay");
            check(str(a,"underlay").equals(covered?"minecraft:snow_block":"tnt"),"支撑与地表不匹配");
        }
        int spacing=exact(a,"spacing",4,7);
        int cells=0;
        if(a.has("territory")){
            cells=2025;
        }else if(a.has("islands")){
            for(int n=1;n<=Math.max(max,16);n++)cells=Math.max(cells,IslandPlan.read(a,n).cells.size());
        }else for(int n=min;n<=max;n++){
            int layers=effectiveLayers(a,n);
            ArenaGeometry.validateHeight(a.has("shape"),layers,spacing);
            if(stepped||covered)check(layers==1,"动态半径和覆盖层仅支持单层");
            int radius=ArenaGeometry.radius(a,n);
            int size=radius==0?a.get("size").getAsInt():radius*2+1;
            if(a.has("innerMargin")){
                check(required.contains("arena:inner_margin")&&radius>=6&&layers==1&&!backed&&!covered
                    &&exact(a,"outerMargin",0,0)==0,"安全内界要求声明能力、实心单层圆场、半径至少 6、外扩 0");
                ArenaGeometry.validateSpawns(size,n,exact(a,"innerMargin",1,2));
            }else if(!a.has("enclosure")&&!a.has("landing"))ArenaGeometry.validateSpawns(size,n);
            cells=Math.max(cells,layers*(radius==0?size*size:ArenaGeometry.count(radius)));
        }
        JsonObject palette = a.getAsJsonObject("palette");
        check(!palette.isEmpty(),"arena.palette 为空");
        for(String key:palette.keySet()) {
            check(covered?key.equals("snow"):BLOCKS.contains(key) || (a.has("landing")||a.has("territory"))&&key.endsWith("_concrete")&&BLOCKS.contains(key.replace("_concrete","_wool")) || backed && Set.of("sand","gravel").contains(key), "不支持的地板 "+key);
            text(palette.get(key),20,key);
        }
        if(a.has("materialStages")){
            check(required.contains("arena:material_stages"),"arena.materialStages 缺少 arena:material_stages");
            new RoundMaterials(a,0);
        }
        var variables = rules(data.getAsJsonObject("rules"),backed ? cells*2 : cells,required,a);
        JsonObject views = data.getAsJsonObject("views");
        validateOwnership(data.getAsJsonObject("rules"),required,a,pack,views);
        return validateViews(pack,required,a,variables,covered);
    }
    private static Pack validateViews(Pack pack,Set<String> required,JsonObject a,Set<String> variables,boolean covered){
        var data=pack.data();
        var views=data.getAsJsonObject("views");
        keys(views,"goal title fields buttons hotbar");
        if(views.has("hotbar")){
            check(!covered,"工具栏与目标投影互斥");
            check(required.contains("views:hotbar"),"快捷栏需声明 views:hotbar");
            check(str(views,"hotbar").equals("target"),"快捷栏仅支持 target");
        }
        str(views,"title");
        str(views,"goal");
        Set<String> fields = new HashSet<>();
        for(var f:views.getAsJsonArray("fields")) {
            var row=f.getAsJsonObject();
            keys(row,"id label icon visible region");
            if (row.has("icon")) icon(row);
            if (row.has("visible")) check(Set.of("always","alive","eliminated").contains(str(row,"visible")),
                "views.fields.visible 应为 always、alive 或 eliminated");
            if (row.has("region")) check(Set.of("left","right").contains(str(row,"region")),
                "views.fields.region 应为 left 或 right");
            String key=str(row,"id");
            check(fields.add(key) && (Set.of("alive","time","target").contains(key)||variables.contains(key)||a.has("territory")&&Set.of("points","remaining","rank","color","countdown","share","lead","standing","event").contains(key)||data.getAsJsonObject("rules").has("search")&&SearchMatch.FIELDS.contains(key)||a.has("landing")&&LandingMatch.FIELDS.contains(key)||data.getAsJsonObject("rules").has("targets")&&key.equals("points")), "非法或重复字段 "+key);
            if(key.equals("captureScore")&&data.getAsJsonObject("rules").has("search")){
                var search=data.getAsJsonObject("rules").getAsJsonObject("search");
                check(search.has("scoredCapture")&&search.get("scoredCapture").getAsBoolean(),"captureScore 需启用捕捉分");
            }
            str(row,"label");
        }
        check(fields.containsAll(Set.of("target","alive","time")) && fields.size()<=8, "HUD 必须有 target, alive, time，总数不超过 8");
        var buttons=views.getAsJsonArray("buttons");
        check(buttons.size()<=2,"HUD 按钮超过 2");
        Set<String> actions = new HashSet<>();
        for(var b:buttons) {
            var row=b.getAsJsonObject();
            keys(row,"action label icon");
            String action=str(row,"action");
            check(Set.of("leave","room").contains(action)&&actions.add(action),"非法或重复按钮");
            str(row,"label");
            icon(row);
        }
        return pack;
    }

    private static void stages(JsonObject mode,Set<String> required,JsonObject arena){
        check(required.contains("room:sparse_stages"),"缺少 room:sparse_stages");
        check(arena.has("size"),"阶段稀疏仅允许方形图案");
        int size=arena.get("size").getAsInt(), colors=arena.getAsJsonObject("palette").size();
        check(colors>=2,"阶段稀疏需要至少两种颜色");
        check(mode.get("sparseStages").isJsonArray(),"sparseStages 须为数组");
        var stages=mode.getAsJsonArray("sparseStages");
        check(!stages.isEmpty()&&stages.size()<=16,"稀疏阶段数量须为 1–16");
        int tiles=(size+4)/5, lastRound=0, lastCount=size*size/colors+1;
        for(var raw:stages){
            check(raw.isJsonObject(),"阶段须为对象");
            var stage=raw.getAsJsonObject();
            keys(stage,"from safeCells minDistanceTenths");
            if(stage.has("minDistanceTenths")){
                check(required.contains("room:target_distance"),"缺少 room:target_distance");
                number(stage,"minDistanceTenths",0,28);
            }
            int from=number(stage,"from",1,1000000);
            int count=number(stage,"safeCells",tiles*tiles,size*size/colors);
            check(from>lastRound&&count<lastCount,"阶段轮次须递增，安全格数须递减");
            lastRound=from;lastCount=count;
        }
    }

    private static boolean flagTerrain(JsonObject targets){
        return targets.has("terrainWalk")&&targets.get("terrainWalk").getAsBoolean();
    }
    static EnclosedLayout enclosure(JsonObject arena,int max,boolean expanded){
        var spec=arena.getAsJsonObject("enclosure");
        keys(spec,"wall obstacles starts floor barrier");
        int radius=exact(arena,"size",9,expanded?63:39)/2-1;
        var palette=arena.getAsJsonObject("palette");
        for(String key:List.of("floor","barrier"))
            check(palette.has(str(spec,key)) && BLOCKS.contains(str(spec,key)),"封闭场地材质必须在调色板内");
        var rects=new ArrayList<EnclosedLayout.Rect>();
        var starts=new ArrayList<Api.Pos>();
        for(var value:spec.getAsJsonArray("obstacles")){
            var r=value.getAsJsonObject();
            keys(r,"x0 z0 x1 z1 height");
            rects.add(new EnclosedLayout.Rect(exact(r,"x0",-radius,radius),exact(r,"z0",-radius,radius),
                    exact(r,"x1",-radius,radius),exact(r,"z1",-radius,radius),exact(r,"height",1,6)));
        }
        for(var value:spec.getAsJsonArray("starts")){
            var p=value.getAsJsonObject();
            keys(p,"x z");
            starts.add(new Api.Pos(exact(p,"x",-radius,radius),0,exact(p,"z",-radius,radius)));
        }
        check(starts.size()>=max,"封闭场地出生点不足");
        return new EnclosedLayout(radius,exact(spec,"wall",2,6),rects,starts,expanded);
    }
    static int exact(JsonObject obj,String key,int min,int max){
        int n=number(obj,key,min,max);
        check(obj.get(key).getAsBigDecimal().compareTo(java.math.BigDecimal.valueOf(n))==0,key+" 须为整数");
        return n;
    }
    private static void validateOwnership(JsonObject rules,Set<String> required,JsonObject arena,Pack pack,JsonObject views){
        var modes=rules.has("modes")?rules.getAsJsonArray("modes"):new JsonArray();
        boolean enabled=modes.asList().stream().anyMatch(v->v.getAsJsonObject().has("ownership"));
        if(arena.has("innerMargin")||enabled){
            var events=rules.getAsJsonArray("events");
            check(events.size()==1&&str(events.get(0).getAsJsonObject(),"on").equals("fall"),
                "内界或归属模式只支持静态地面及 fall 淘汰");
        }
        if(!enabled)return;
        check(!rules.has("zones")&&rules.get("end").isJsonPrimitive()&&required.contains("rules:ownership")&&pack.grace()==0&&"lastAlive".equals(str(rules,"end"))
            &&!views.has("hotbar")&&!arena.has("cover")&&rules.getAsJsonObject("variables").isEmpty(),
            "限时归属需要 rules:ownership、grace=0、lastAlive、空变量且不占用其他物品栏");
        for(var value:modes){
            var mode=value.getAsJsonObject();
            keys(mode,"id label description ownership");
            check(mode.has("ownership")&&mode.get("ownership").isJsonObject(),"各模式均须配置 ownership");
            var c=mode.getAsJsonObject("ownership");
            keys(c,"startTicks decreaseTicks minTicks randomMinPercent hidden counts rangeTenths cooldownTicks immunityTicks duelImmunityTicks speedPercent item warningTicks assist");
            if(c.has("assist")){
                check(required.contains("rules:transfer_assist")&&c.get("assist").isJsonObject(),"需要 rules:transfer_assist 和 assist 对象");
                var a=c.getAsJsonObject("assist");
                keys(a,"horizontal vertical rewind angle overlapLock feedbackTicks");
                exact(a,"horizontal",0,25);
                exact(a,"vertical",0,15);
                exact(a,"rewind",0,3);
                exact(a,"angle",0,8);
                exact(a,"feedbackTicks",1,20);
                check(a.has("overlapLock")&&a.get("overlapLock").isJsonPrimitive()
                    &&a.getAsJsonPrimitive("overlapLock").isBoolean(),"overlapLock 须为布尔");
            }
            int initial=exact(c,"startTicks",1,72000);
            exact(c,"minTicks",1,initial);
            exact(c,"decreaseTicks",0,72000);
            exact(c,"randomMinPercent",1,100);
            check(c.has("hidden")&&c.get("hidden").isJsonPrimitive()&&c.getAsJsonPrimitive("hidden").isBoolean(),"hidden 须为布尔");
            exact(c,"rangeTenths",1,required.contains("rules:holder_reach")?40:30);
            for(String k:List.of("cooldownTicks","immunityTicks","duelImmunityTicks"))exact(c,k,0,100);
            if(c.has("speedPercent")){
                check(required.contains("items:holder_speed"),"缺少 items:holder_speed");
                exact(c,"speedPercent",0,30);
            }
            check(Set.of("minecraft:baked_potato","minecraft:blaze_powder","minecraft:amethyst_shard").contains(str(c,"item")),"不支持的持有标记");
            var steps=c.getAsJsonArray("counts");
            check(steps!=null&&!steps.isEmpty()&&steps.size()<=15,"counts 需要 1–15 档");
            int last=0;
            for(var step:steps){
                var s=step.getAsJsonObject();
                keys(s,"from count");
                last=exact(s,"from",last==0?2:last+1,last==0?2:pack.max());
                exact(s,"count",1,Math.min(4,last-1));
            }
            var warnings=c.getAsJsonArray("warningTicks");
            check(warnings!=null&&warnings.size()>=1&&warnings.size()<=4,"warningTicks 需要 1–4 档");
            int upper=initial;
            for(var warning:warnings){
                var entry=new JsonObject();
                entry.add("warningTicks",warning);
                upper=exact(entry,"warningTicks",1,upper)-1;
            }
        }
    }
    private static void targetCapabilities(TargetMatch.Settings settings,Set<String> required){
        if(settings.reachTenths()!=20||settings.pickPercent()!=100)
            check(required.contains("targets:pick"),"缺少 targets:pick");
        for(var t:settings.templates()){
            if(!t.feedback().isEmpty()||t.luckyBoth()||t.points()<0)check(required.contains("targets:feedback"),"缺少 targets:feedback");
            if(t.selfStatus()!=null)check(required.contains("targets:self_status"),"缺少 targets:self_status");
        }
        if(settings.wander())check(required.contains("targets:wander"),"缺少 targets:wander");
        if(settings.templates().stream().anyMatch(TargetMatch.Template::agile))
            check(required.contains("targets:agility"),"缺少 targets:agility");
        if(settings.templates().stream().anyMatch(t->t.armorColor()>=0))
            check(required.contains("targets:armor"),"缺少 targets:armor");
        if(!settings.events().isEmpty())check(required.contains("targets:events"),"缺少 targets:events");
        if(settings.templates().stream().anyMatch(t->!t.effect().equals("none")||t.scale()!=100||!t.tag().equals("normal")))
            check(required.contains("targets:effects"),"缺少 targets:effects");
    }
    private static boolean modes(JsonObject rules,Set<String> required,JsonObject arena){
        if(!rules.has("modes")){
            check(!arena.has("cover"),"覆盖层必须配置工具模式");
            return false;
        }
        check(required.contains("room:modes"),"缺少 room:modes");
        var modes=rules.getAsJsonArray("modes");
        check(modes.size()>=1 && modes.size()<=(arena.has("territory")?10:5),"领地模式数量须为 1–10，其他模式须为 1–5");
        Set<String> ids=new HashSet<>(),labels=new HashSet<>();
        boolean grants=false;
        for(var raw:modes){
            var mode=raw.getAsJsonObject();
            keys(mode,"id label description grant sparseStages loadout ownership targets supply landing territory caught pickups itemPool");
            if(mode.has("itemPool")){
                keys(mode,"id label description itemPool");
                check(required.containsAll(Set.of("items:retained_pool","items:double_jump_feather","items:knockback_snowball"))
                    &&arena.has("underlay")&&arena.has("radius")&&!arena.has("cover")&&!rules.has("zones")
                    &&rules.getAsJsonArray("events").asList().stream().anyMatch(e->str(e.getAsJsonObject(),"on").equals("step"))
                    &&mode.get("itemPool").isJsonObject(),"持续道具需要多层踩踏地板及道具声明");
                RetainedPool.parse(mode.getAsJsonObject("itemPool"));
            }
            if(mode.has("pickups")){
                check(required.contains("items:field_pickups")&&mode.has("loadout")&&arena.has("cover")
                    &&arena.getAsJsonObject("cover").has("baseLayers")&&mode.get("pickups").isJsonObject(),
                    "pickups 需 items:field_pickups、底雪与工具栏");
                FieldPickups.parse(mode.getAsJsonObject("pickups"));
            }
            check(mode.has("caught")==rules.has("search"),"阵营转换与规则不匹配");
            check(mode.has("territory")==arena.has("territory"),"领地模式与场地不一致");
            check(mode.has("landing")==arena.has("landing"),"跳台模式与场地不一致");
            if(mode.has("supply"))check(rules.has("supply")&&!mode.has("loadout"),"模式补给需基础 supply");
            if(mode.has("targets")){
                check(rules.has("targets"),"模式目标需基础 targets");
                targetCapabilities(TargetMatch.parse(rules,mode.getAsJsonObject("targets")),required);
            }
            if(rules.has("targets")||arena.has("islands"))check(!mode.has("grant")&&!mode.has("ownership")&&!mode.has("sparseStages"),"捕捉模式不支持地板或持有配置");
            if(mode.has("description"))text(mode.get("description"),160,"description");
            check(mode.has("loadout")==arena.has("cover"),"每种模式的 loadout 与 cover 须成对配置");
            if(mode.has("loadout")){
                check(required.containsAll(Set.of("items:loadout","items:knockback_snowball")),"工具模式缺少能力声明");
                check(!mode.has("grant")&&!mode.has("sparseStages"),"工具模式不支持自动发放或稀疏阶段");
                check(mode.get("loadout").isJsonObject(),"loadout 须为对象");
                var kit=mode.getAsJsonObject("loadout");
                keys(kit,"tool toolSlot item firstSlot lastSlot initial yield");
                check(str(kit,"tool").equals("wooden_shovel")&&str(kit,"item").equals("knockback_snowball"),"工具或道具未授权");
                int tool=number(kit,"toolSlot",1,8),first=number(kit,"firstSlot",1,8),last=number(kit,"lastSlot",first,8);
                check(tool<first||tool>last,"工具槽与消耗品重叠");
                number(kit,"initial",0,(last-first+1)*16);
                number(kit,"yield",1,16);
            }
            if(mode.has("sparseStages"))stages(mode,required,arena);
            check(ids.add(id(str(mode,"id")))&&labels.add(text(mode.get("label"),12,"label")),"重复模式或名称");
            if(!mode.has("grant"))continue;
            var grant=mode.getAsJsonObject("grant");
            if(grant.has("intervalTicks")||grant.has("pool")){
                keys(grant,"intervalTicks pool");
                check(required.contains("items:timed"),"缺少 items:timed");
                number(grant,"intervalTicks",20,72000);
                check(grant.has("pool")&&grant.get("pool").isJsonArray(),"缺少道具池");
                var pool=grant.getAsJsonArray("pool");
                check(pool.size()>=1&&pool.size()<=2,"道具池数量须为 1–2");
                Set<String> seen=new HashSet<>();
                for(var item:pool){
                    String name=text(item,24,"pool");
                    check(Set.of("knockback_snowball","double_jump_feather").contains(name)
                        &&required.contains("items:"+name)&&seen.add(name),"未声明、未知或重复道具 "+name);
                }
                continue;
            }
            grants=true;
            keys(grant,"item from every repeatFrom");
            check(required.contains("items:knockback_snowball")&&str(grant,"item").equals("knockback_snowball"),
                "未声明或未知道具，需 items:knockback_snowball");
            int first=number(grant,"from",1,1000000);
            if(grant.has("repeatFrom")){
                check(required.contains("items:repeat_from"),"缺少 items:repeat_from");
                check(number(grant,"repeatFrom",1,1000000)>first,"repeatFrom 必须晚于 from");
            }
            if(grant.has("every"))number(grant,"every",1,1000000);
        }
        return grants;
    }

    private static boolean selection(JsonObject action,Set<String> required,JsonObject arena,int cells){
        keys(action,"op patterns excludePrevious sparseFrom repeatChance");
        if(action.has("repeatChance")){
            check(required.contains("rules:repeat_chance"),"缺少 rules:repeat_chance");
            check(!action.has("excludePrevious"),"repeatChance 与 excludePrevious 互斥");
            number(action,"repeatChance",0,100);
        }
        if(action.has("excludePrevious")){
            check(required.contains("rules:exclude_previous"),"缺少 rules:exclude_previous");
            check(action.getAsJsonPrimitive("excludePrevious").isBoolean(),"excludePrevious 须为布尔");
        }
        if(action.has("sparseFrom")){
            check(action.has("patterns"),"sparseFrom 需要 patterns");
            number(action,"sparseFrom",1,1000000);
        }
        if(!action.has("patterns"))return false;
        check(required.contains("arena:patterns"),"缺少 arena:patterns");
        check(!arena.has("shape"),"图案仅允许方形");
        int size=arena.get("size").getAsInt();
        check(!arena.has("underlay") && cells==size*size,"图案仅允许单层且无底层");
        check(arena.getAsJsonObject("palette").size()<=Math.min(8,size/2+1),"图案调色板过大");
        JsonArray pool=action.getAsJsonArray("patterns");
        check(pool.size()>=1 && pool.size()<=4,"图案数量须为 1–4");
        Set<String> names=new HashSet<>();
        for(var raw:pool){
            String name=text(raw,16,"patterns");
            if(name.equals("scatter"))check(required.contains("arena:scatter"),"缺少 arena:scatter");
            check(Set.of("stripes","checker","rings","scatter").contains(name)&&names.add(name),"图案未知或重复 "+name);
        }
        return true;
    }

    private static Set<String> rules(JsonObject r,int cells,Set<String> required,JsonObject arena) {
        keys(r,"variables events end tie modes zones targets supply search targetProfiles kit");
        if(r.has("targetProfiles"))check(r.has("targets")&&required.containsAll(Set.of("room:target_profiles","targets:species")),"目标预设需声明房间和物种能力");
        if(r.has("search")){
            keys(r,"variables events end tie modes search");
            check(arena.has("enclosure")&&r.getAsJsonObject("variables").isEmpty()&&str(r,"end").equals("lastAlive")
                &&r.getAsJsonArray("events").size()==1,"寻找需封闭场地、空变量及单一 fall");
            var event=r.getAsJsonArray("events").get(0).getAsJsonObject();
            var actions=event.getAsJsonArray("actions");
            check(str(event,"on").equals("fall")&&actions.size()==1&&str(actions.get(0).getAsJsonObject(),"op").equals("eliminate"),"仅允许跌落淘汰");
            for(var raw:r.getAsJsonArray("modes")){
                var mode=raw.getAsJsonObject();
                keys(mode,"id label description caught");
                check(Set.of("watch","convert").contains(str(mode,"caught")),"caught 应为 watch 或 convert");
            }
        }
        if(arena.has("territory")){
            keys(r,"variables events end tie modes");
            check(required.containsAll(Set.of("items:floor_tool","rules:territory"))&&r.getAsJsonObject("variables").isEmpty()
                &&str(r,"end").equals("lastAlive")&&r.getAsJsonArray("events").size()==1,"领地须声明木锄及归属、静态地面、单一 fall");
            var event=r.getAsJsonArray("events").get(0).getAsJsonObject();
            keys(event,"on actions");
            check(str(event,"on").equals("fall")&&event.getAsJsonArray("actions").size()==1
                &&str(event.getAsJsonArray("actions").get(0).getAsJsonObject(),"op").equals("eliminate"),"仅支持 fall 淘汰");
            for(var item:r.getAsJsonArray("modes")){
                var mode=item.getAsJsonObject();
                keys(mode,"id label description territory");
                var territory=mode.getAsJsonObject("territory");
                Territory.validateMode(territory);
                if(territory.has("expandFromSpawn"))check(required.contains("rules:territory_expansion"),"缺少领地扩张能力");
                if(territory.has("festival"))check(required.containsAll(Set.of("items:area_tools","rules:area_events")),"活动模式缺少道具与事件能力");
            }
        }
        if(arena.has("landing")){
            keys(r,"variables events end tie modes");
            check(required.contains("rules:landing")&&r.getAsJsonObject("variables").isEmpty()&&str(r,"end").equals("lastAlive")
                &&r.getAsJsonArray("events").size()==1,"跳台需 rules:landing、空变量与单一 fall");
            var event=r.getAsJsonArray("events").get(0).getAsJsonObject();
            keys(event,"on actions");
            var actions=event.getAsJsonArray("actions");
            check(str(event,"on").equals("fall")&&actions.size()==1&&str(actions.get(0).getAsJsonObject(),"op").equals("eliminate"),"跳台仅允许 fall 淘汰");
            for(var item:r.getAsJsonArray("modes")){
                var m=item.getAsJsonObject();
                keys(m,"id label description landing");
                var options=m.getAsJsonObject("landing");
                if(options.has("penalty"))check(required.contains("rules:landing_penalty"),"缺少 rules:landing_penalty");
                if(options.has("health"))check(required.contains("rules:landing_health"),"缺少 rules:landing_health");
                if(options.has("mixedLanding"))check(required.contains("rules:mixed_landing"),"缺少 rules:mixed_landing");
                if(options.has("keepLifeOnBadLanding"))check(required.contains("rules:landing_life"),"缺少 rules:landing_life");
                var settings=LandingMatch.settings(options);
                if(options.has("capture"))check(required.contains("rules:landing_capture"),"缺少 rules:landing_capture");
                if(settings.capture())check(arena.getAsJsonObject("landing").has("seatSeals"),"覆盖需要分席配色");
            }
        }
        if(r.has("supply")){
            var supplyConfig=r.getAsJsonObject("supply");
            if(supplyConfig.has("eventInterval"))check(required.contains("items:supply_events"),"缺少 items:supply_events");
            if(supplyConfig.has("survival")&&supplyConfig.getAsJsonObject("survival").has("risingLava")){
                check(arena.has("pillars")&&required.contains("rules:rising_lava"),"熔岩需单格柱及 rules:rising_lava");
                SurvivalPlan.read(supplyConfig.getAsJsonObject("survival"));
            }
            if(r.getAsJsonObject("supply").has("rewards"))check(required.contains("items:rewards"),"缺少 items:rewards");
            if(r.getAsJsonObject("supply").has("survival"))
                check(required.contains("rules:survival_curve")&&r.get("end").isJsonObject()&&str(r.getAsJsonObject("end"),"type").equals("survivalGoal"),"生存曲线需要 rules:survival_curve 和 survivalGoal");
            if(r.getAsJsonObject("supply").has("building"))check(required.contains("items:building"),"缺少 items:building");
            check(arena.has("islands")&&!r.has("zones")&&required.containsAll(Set.of("items:storage","items:supply")),
                "rules.supply 需柱群、items:storage 和 items:supply");
            if(r.has("modes"))for(var m:r.getAsJsonArray("modes")){
                check(!m.getAsJsonObject().has("loadout"),"补给与腰带冲突");
                SupplyPlan.read(r,str(m.getAsJsonObject(),"id"),arena.has("pillars"));
            }else SupplyPlan.read(r,"",arena.has("pillars"));
        }
        if(r.has("targets")){
            check(arena.has("enclosure") && required.containsAll(Set.of("targets:wolf","targets:capture","scores:events"))
                    ,"捕捉需封闭场地与目标、捕捉和计分能力");
            targetCapabilities(TargetMatch.parse(r),required);
            TargetProfiles.read(r);
            check(!r.getAsJsonObject("variables").has("points"),"捕捉积分占用 points");
        }
        if(r.has("variables")&&r.getAsJsonObject("variables").has("sudden_round")){
            check(arena.has("materialStages"),"绝杀轮次仅用于材质地板");
            exact(r.getAsJsonObject("variables"),"sudden_round",2,100);
        }
        boolean grants=modes(r,required,arena);
        var plan=RuleKit.read(r);
        if(plan!=null){
            check(!r.has("zones")&&!r.has("supply")&&!r.has("targets")&&!r.has("search"),"kit 不支持专属规则");
            if(r.has("modes"))for(var row:r.getAsJsonArray("modes"))
                keys(row.getAsJsonObject(),"id label description sparseStages");
            for(String item:plan.grants())check(required.contains("items:"+item),"未声明道具 "+item);
            grants|=plan.hasRounds();
        }
        boolean staged=r.has("modes")&&r.getAsJsonArray("modes").asList().stream()
            .anyMatch(m->m.getAsJsonObject().has("sparseStages"));
        check(str(r,"tie").equals("none"),"平局策略不受支持");
        if(r.has("end") && r.get("end").isJsonObject()) {
            JsonObject end=r.getAsJsonObject("end");
            if(str(end,"type").equals("survivalGoal")){
                check(required.contains("rules:survival_goal"),"rules.end 缺少 rules:survival_goal");
                keys(end,"type soloTicks");
                if(end.has("soloTicks")){
                    try{exact(end,"soloTicks",20,72000);}
                    catch(IllegalArgumentException e){throw new IllegalArgumentException("rules.end."+e.getMessage(),e);}
                }
            }else{
                keys(end,"type timeout finishOnLastAlive");
                if(end.has("finishOnLastAlive")){
                    var flag=end.get("finishOnLastAlive");
                    check(flag.isJsonPrimitive()&&flag.getAsJsonPrimitive().isBoolean()
                        &&required.contains("rules:finish_on_last_alive")&&!r.has("targets"),
                        "rules.end.finishOnLastAlive 需要布尔、rules:finish_on_last_alive 且不支持目标计分");
                }
                check(str(end,"type").equals("survival"),"终局策略不受支持");
                number(end,"timeout",1,72000);
            }
        } else check(str(r,"end").equals("lastAlive"),"终局策略不受支持");
        JsonObject vars = r.getAsJsonObject("variables");
        for (String k:vars.keySet()) {
            check(!Set.of("alive","time","target","players").contains(id(k)), "变量占用内建字段");
            number(vars,k,-1000000,1000000);
        }
        JsonArray events = r.getAsJsonArray("events");
        Set<String> names = new HashSet<>(), refs = new HashSet<>();
        int cost=0, bulkWrites=0;
        boolean hasErase=false, patterned=false, plain=false, multiple=false;
        Map<String,String> timers=new HashMap<>();
        Set<String> selects=new HashSet<>(),filters=new HashSet<>();
        for(var entry:events) {
            JsonObject event=entry.getAsJsonObject();
            keys(event,"on when actions");
            String on = id(str(event,"on"));
            check(!arena.has("cover")||!on.equals("step"),"覆盖层禁止踩踏事件");
            check(names.add(on),"重复事件 "+on);
            if(event.has("when")) check(on.equals("step")&&str(event,"when").equals("unscheduled"), "仅 step 支持 unscheduled");
            boolean timer=false,sound=false;
            int bulk=0,choices=0;
            boolean layout=false;
            for(var item:event.getAsJsonArray("actions")) {
                check(++cost<=64, "动作超过 64");
                JsonObject action=item.getAsJsonObject();
                String op=str(action,"op");
                check(!(arena.has("enclosure")||arena.has("islands"))||!Set.of("erase","choose","removeOthers","restore").contains(op),"封闭场地不能改写街巷");
                check(!arena.has("cover")||!Set.of("choose","removeOthers","restore").contains(op),"覆盖层禁止换图或回填");
                if(Set.of("step","fall").contains(on)) {
                    check((on.equals("step") && Set.of("erase","particle","sound").contains(op))
                        || (on.equals("fall") && op.equals("eliminate")), "玩家事件不可执行 "+op);
                } else check(!Set.of("erase","particle","sound","eliminate").contains(op),"缺少玩家上下文");
                switch (op) {
                    case "sound" -> {
                        keys(action,"op sound");
                        check(required.contains("effects:step_sound")&&event.has("when")&&!sound
                            &&str(action,"sound").equals("minecraft:entity.tnt.primed"),"踩踏音效未授权、重复或不受支持");
                        sound=true;
                    }
                    case "erase" -> {
                        hasErase=true;
                        keys(action,"op delay");
                        number(action,"delay",1,200);
                    }
                    case "timer" -> {
                        keys(action,"op after event show");
                        check(!timer,"同一事件只支持一个定时器");
                        timer=true;
                        refs.add(str(action,"event"));
                        timers.put(on,str(action,"event"));
                        if (action.getAsJsonPrimitive("after").isString()) {
                            String key=str(action,"after");
                            check(vars.has(key),"未定义时长 "+key);
                            number(vars,key,1,72000);
                        } else number(action,"after",1,72000);
                        check(action.getAsJsonPrimitive("show").isBoolean(),"show 须为布尔");
                    }
                    case "increment" -> {
                        keys(action,"op key amount min");
                        check(vars.has(str(action,"key")),"变量不存在");
                        number(action,"amount",-10000,10000);
                        if(action.has("min")) number(action,"min",-1000000,1000000);
                    }
                    case "choose" -> {
                        check(!staged||!action.has("sparseFrom"),"sparseStages 与全局 sparseFrom 互斥");
                        multiple|=++choices>1;
                        if(selection(action,required,arena,cells)){
                            layout=true;
                            patterned=true;
                        }else plain=true;
                        selects.add(on);
                    }
                    case "removeOthers","restore" -> {
                        check(!on.equals("start"),"开局事件尚无场地写权限");
                        if(op.equals("removeOthers") && !selects.contains(on)) filters.add(on);
                        bulk+=cells;
                        keys(action,"op");
                    }
                    case "particle","eliminate" -> keys(action,"op");
                    default -> throw new IllegalArgumentException("未知动作 "+op);
                }
            }
            check(!sound||hasErase,"踩踏音效需要同事件 erase");
            check(!layout||bulk==0,"换图自动恢复，不能在同一事件再执行批量动作");
            bulkWrites=Math.max(bulkWrites,layout?cells:bulk);
        }
        check(!arena.has("materialStages")||patterned,"arena.materialStages 需要图案 choose");
        check(!staged||patterned,"sparseStages 需要图案 choose");
        check(!patterned||(!plain&&!hasErase&&selects.contains("start")),"图案须开局选择，所有 choose 均声明图案，禁止 erase");
        check(!grants||!selects.isEmpty(),"按轮发放需要 choose");
        check(!(patterned||grants||required.contains("rules:exclude_previous")||required.contains("rules:repeat_chance"))||!multiple,"每个事件最多选择一次目标");
        check(bulkWrites+(hasErase?Math.min(1600,cells):0)<=1024 || bulkWrites==0,"批量地板操作超出预算");
        check(refs.stream().allMatch(names::contains),"未定义定时器目标");
        boolean selected=false;
        Set<String> reached=new HashSet<>(Set.of("step","fall"));
        for(String on="start";on!=null && reached.add(on);on=timers.get(on)) {
            check(selected || !filters.contains(on),"removeOthers 缺失前置 choose");
            selected|=selects.contains(on);
        }
        check(reached.containsAll(names),"存在无法触发的事件");
        check(names.containsAll(refs) && Collections.disjoint(refs,Set.of("start","step","fall")), "定时器引用无效");
        check(names.contains("fall") && events.asList().stream().map(JsonElement::getAsJsonObject)
            .anyMatch(e -> str(e,"on").equals("fall") && !e.getAsJsonArray("actions").isEmpty()),"缺少越界淘汰");
        var fields=new HashSet<>(vars.keySet());
        if(r.has("zones")){
            check(required.containsAll(Set.of("rules:zones","effects:zone_projection")),
                "rules.zones 需要 rules:zones 与 effects:zone_projection");
            check(!arena.has("cover")&&!arena.has("underlay")&&arena.get("layers").isJsonPrimitive()
                &&arena.get("layers").getAsJsonPrimitive().isNumber()&&exact(arena,"layers",1,1)==1
                &&events.size()==1&&!grants&&!staged,"rules.zones 仅支持静态单层、fall 淘汰且不发道具");
            Zones.parse(r.get("zones"));
            if(r.getAsJsonObject("zones").has("terrain"))
                check(required.contains("rules:zone_terrain")&&cells<=1024&&r.getAsJsonObject("zones").has("heightTenths"),
                    "动态落区需 rules:zone_terrain、最多1024格并指定 heightTenths");
            check(!r.getAsJsonObject("zones").has("materials")||required.contains("effects:zone_materials"),"缺少 effects:zone_materials");
            check(fields.add("phase"),"rules.zones 占用 phase");
        }
        if(r.has("supply"))for(String name:List.of("stage","center","void_line","preview"))
            check(fields.add(name),"补给占用 "+name);
        if(arena.has("pillars")&&r.has("supply")&&r.getAsJsonObject("supply").has("survival"))fields.add("safe_radius");
        if(r.has("zones")||Zones.goal(r))check(fields.add("reason"),"规则占用 reason");
        return fields;
    }
}
