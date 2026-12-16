package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Preserve the layout's logical safe mask, then decorate distractors with exact block variants. */
final class RoundMaterials {
    private static final Map<String,String> LABELS=Map.of("wool","羊毛","concrete","混凝土","terracotta","陶瓦");
    private final NavigableMap<Integer,List<String>> phases=new TreeMap<>();
    private final Map<String,String> base=new LinkedHashMap<>();
    final Map<String,String> names=new LinkedHashMap<>();
    private final Random random;
    private final int colors;
    RoundMaterials(JsonObject arena,long seed){
        random=new Random(~seed^0x4d4154L);
        var palette=arena.getAsJsonObject("palette");
        colors=palette.size();
        check(palette.size()>=2&&palette.keySet().stream().allMatch(id->id.endsWith("_wool")),
            "arena.materialStages 要求至少两种羊毛基础色");
        check(arena.get("materialStages").isJsonArray(),"arena.materialStages 须为数组");
        var stages=arena.getAsJsonArray("materialStages");
        check(stages.size()>=1&&stages.size()<=16,"arena.materialStages 需要 1–16 项");
        int last=0;
        for(var entry:stages){
            check(entry.isJsonObject(),"arena.materialStages 阶段须为对象");
            var obj=entry.getAsJsonObject();
            keys(obj,"from materials");
            last=exact(obj,"from",last+1,last==0?1:1000000);
            check(obj.has("materials")&&obj.get("materials").isJsonArray(),"materialStages.materials 须为数组");
            var keys=new ArrayList<String>();
            var seen=new HashSet<String>();
            for(var raw:obj.getAsJsonArray("materials")){
                String type=text(raw,16,"materials");
                check(LABELS.containsKey(type)&&seen.add(type),"materials 未知或重复材质");
                for(var color:palette.keySet()){
                    String id="minecraft:"+color.substring(0,color.length()-4)+type;
                    String label=str(palette,color).replaceFirst("羊毛$","")+LABELS.get(type);
                    check(label.length()<=20,"materialStages 材质名称过长");
                    names.put(id,label);
                    base.put(id,"minecraft:"+color);
                    keys.add(id);
                }
            }
            check(!keys.isEmpty(),"materialStages.materials 不可为空");
            phases.put(last,List.copyOf(keys));
        }
    }
    List<String> choices(int round){return phases.floorEntry(round).getValue();}
    String logical(String id){return base.get(id);}
    Map<Pos,String> decorate(int round,String target,Map<Pos,String> cells){
        var allowed=choices(round);
        var pool=new ArrayList<>(allowed);
        pool.remove(target);
        Collections.shuffle(pool,random);
        var out=new LinkedHashMap<Pos,String>();
        int offset=0;
        for(var entry:cells.entrySet()){
            String color=entry.getValue();
            String block;
            if(color.equals(logical(target)))block=target;
            else if(allowed.size()==colors)block=single(color,allowed);
            else block=pool.get(offset++%pool.size());
            out.put(entry.getKey(),block);
        }
        return Collections.unmodifiableMap(out);
    }
    private String single(String color,List<String> allowed){
        for(String id:allowed)if(logical(id).equals(color))return id;
        throw new IllegalStateException("材质缺少基础色");
    }
}
