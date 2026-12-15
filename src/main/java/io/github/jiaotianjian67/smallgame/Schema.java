package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import com.google.gson.stream.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Structural checks are shared by imports and command drafts. */
final class Schema {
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
                r.beginArray();
                while (r.hasNext()) {
                    check(out.size() < 64, "数组超过 64");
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

    private static String text(JsonElement v, int len, String key) {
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

    private static void keys(JsonObject o,String allowed) {
        var names = List.of(allowed.split(" "));
        for (String key : o.keySet()) check(names.contains(key), "未定义字段 "+key);
    }

    private static final Pattern FORMULA = Pattern.compile("(players|[0-9]{1,4})(?:\\s*([+*\\-])\\s*([0-9]{1,4}))?");
    static int layers(JsonElement value, int players) {
        Matcher m = FORMULA.matcher(value.getAsString());
        check(m.matches(), "arena.layers 表达式无效");
        int a = m.group(1).equals("players") ? players : Integer.parseInt(m.group(1));
        if (m.group(2) != null) {
            int b = Integer.parseInt(m.group(3));
            a = switch (m.group(2)) { case "+" -> a+b; case "-" -> a-b; default -> a*b; };
        }
        check(a >= 1 && a <= 16, "arena.layers 超出 1..16，人次 " + players);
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
            check(Set.of("core:1","arena:underlay","views:hotbar").contains(capability), "缺少必需能力 "+v);
            required.add(capability);
        }
        for (var v:m.getAsJsonArray("optional")) text(v,48,"optional");
        for (var v:m.getAsJsonArray("depends")) check(!id(text(v,24,"depends")).equals(str(m,"id")), "自依赖");
        check(str(m,"version").matches("\\d+\\.\\d+\\.\\d+"),"version 需要 x.y.z");
        int min = number(m,"min",2,8), max = number(m,"max",min,8);
        var pack = new Pack(id(str(m,"id")),str(m,"version"),hash,str(m,"name"),str(m,"mode"),
            text(m.get("description"),160,"description"),icon(m),id(str(m,"alias")),min,max,
            number(m,"countdown",1,60),number(m,"grace",0,60),data);
        JsonObject a = data.getAsJsonObject("arena");
        keys(a,"size layers spacing palette underlay");
        boolean backed=a.has("underlay");
        if(backed) {
            check(required.contains("arena:underlay"),"底层需声明 arena:underlay");
            check(str(a,"underlay").equals("tnt"),"底层仅支持 tnt");
        }
        check(number(a,"size",9,25)%2==1,"arena.size 需要奇数");
        number(a,"spacing",4,6);
        int cells=0;
        for(int n=min;n<=max;n++) cells=Math.max(cells,layers(a.get("layers"),n)*a.get("size").getAsInt()*a.get("size").getAsInt());
        JsonObject palette = a.getAsJsonObject("palette");
        check(!palette.isEmpty(),"arena.palette 为空");
        for(String key:palette.keySet()) {
            check(BLOCKS.contains(key) || backed && Set.of("sand","gravel").contains(key), "不支持的地板 "+key);
            text(palette.get(key),20,key);
        }
        var variables = rules(data.getAsJsonObject("rules"),backed ? cells*2 : cells);
        JsonObject views = data.getAsJsonObject("views");
        keys(views,"goal title fields buttons hotbar");
        if(views.has("hotbar")){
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
            check(fields.add(key) && (Set.of("alive","time","target").contains(key)||variables.contains(key)), "非法或重复字段 "+key);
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

    private static Set<String> rules(JsonObject r,int cells) {
        keys(r,"variables events end tie");
        check(str(r,"tie").equals("none"),"平局策略不受支持");
        if(r.has("end") && r.get("end").isJsonObject()) {
            JsonObject end=r.getAsJsonObject("end");
            keys(end,"type timeout");
            check(str(end,"type").equals("survival"),"终局策略不受支持");
            number(end,"timeout",1,72000);
        } else check(str(r,"end").equals("lastAlive"),"终局策略不受支持");
        JsonObject vars = r.getAsJsonObject("variables");
        for (String k:vars.keySet()) {
            check(!Set.of("alive","time","target","players").contains(id(k)), "变量占用内建字段");
            number(vars,k,-1000000,1000000);
        }
        JsonArray events = r.getAsJsonArray("events");
        Set<String> names = new HashSet<>(), refs = new HashSet<>();
        int cost=0, bulkWrites=0;
        boolean hasErase=false;
        Map<String,String> timers=new HashMap<>();
        Set<String> selects=new HashSet<>(),filters=new HashSet<>();
        for(var entry:events) {
            JsonObject event=entry.getAsJsonObject();
            keys(event,"on when actions");
            String on = id(str(event,"on"));
            check(names.add(on),"重复事件 "+on);
            if(event.has("when")) check(on.equals("step")&&str(event,"when").equals("unscheduled"), "仅 step 支持 unscheduled");
            boolean timer=false;
            int bulk=0;
            for(var item:event.getAsJsonArray("actions")) {
                check(++cost<=64, "动作超过 64");
                JsonObject action=item.getAsJsonObject();
                String op=str(action,"op");
                if(Set.of("step","fall").contains(on)) {
                    check((on.equals("step") && Set.of("erase","particle").contains(op))
                        || (on.equals("fall") && op.equals("eliminate")), "玩家事件不可执行 "+op);
                } else check(!Set.of("erase","particle","eliminate").contains(op),"缺少玩家上下文");
                switch (op) {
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
                        selects.add(on);
                        keys(action,"op");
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
            bulkWrites=Math.max(bulkWrites,bulk);
        }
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
        return vars.keySet();
    }
}
