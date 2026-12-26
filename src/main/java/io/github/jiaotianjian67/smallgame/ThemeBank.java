package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

import java.text.Normalizer;

public final class ThemeBank {
    public record Topic(String id,String category,String title,int level,int weight,boolean enabled,String group,String hint){}
    private static final List<String> CATEGORIES=List.of("生物 物品 结构 生存 红石 农场 工程 生电日常 联机 趣味 建筑 节日 动漫文化 弹幕文化".split(" "));
    private static final List<Set<String>> SLOTS=List.of(Set.of("生物","物品"),Set.of("结构","生存"),
        Set.of("红石","农场","工程","生电日常"),Set.of("联机","趣味"));
    public final List<Topic> rows;
    public final String revision,mode;
    private final Set<String> categories;
    private final int level;

    private static String key(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("(?U)[\\s\\p{P}]","");
    }
    private static int integer(JsonArray a,int i,int min,int max){
        var o=new JsonObject();o.add("value",a.get(i));
        return exact(o,"value",min,max);
    }
    public ThemeBank(JsonObject o){
        keys(o,"revision mode categories level rows");
        revision=str(o,"revision");
        mode=str(o,"mode");
        check(Set.of("普通","生电","节日").contains(mode),"题库模式无效");
        level=exact(o,"level",1,3);
        var cats=new HashSet<String>();
        if(o.has("categories"))for(var c:o.getAsJsonArray("categories")){
            String v=text(c,16,"分类");
            check(CATEGORIES.contains(v)&&cats.add(v),"无效或重复分类");
        }else cats.addAll(CATEGORIES);
        categories=Set.copyOf(cats);
        var ids=new HashSet<String>();var titles=new HashSet<String>();
        var bank=new ArrayList<Topic>();
        for(var element:o.getAsJsonArray("rows")){
            var a=element.getAsJsonArray();
            check(a.size()==8&&bank.size()<1024,"题目格式或数量越界");
            String id=text(a.get(0),32,"id"),cat=text(a.get(1),16,"分类"),title=text(a.get(2),32,"题目");
            String group=key(text(a.get(6),48,"近义组"));
            check(id.matches("[a-z]+_[0-9]{3}")&&ids.add(id)&&CATEGORIES.contains(cat)
                &&!key(title).isEmpty()&&titles.add(key(title))&&!group.isEmpty(),"重复或非法题目 "+id);
            bank.add(new Topic(id,cat,title,integer(a,3,1,3),integer(a,4,1,100),integer(a,5,0,1)==1,group,text(a.get(7),96,"提示")));
        }
        rows=List.copyOf(bank);
        draw(new Random(0),Set.of(),List.of());
    }
    public List<Topic> draw(Random rng,Set<String> recent,List<String> winners){
        var excluded=new HashSet<>(winners.subList(Math.max(0,winners.size()-3),winners.size()));
        var pool=rows.stream().filter(t->t.enabled&&categories.contains(t.category)&&t.level<=level&&!excluded.contains(t.id)
            &&switch(mode){
                case "普通"->!t.category.equals("节日");
                case "生电"->SLOTS.get(2).contains(t.category);
                default->t.category.equals("节日");
            }).toList();
        var chosen=new ArrayList<Topic>();
        check(select(pool,chosen,rng,recent,new int[]{4096}),"题库候选不足或组合过多");
        return List.copyOf(chosen);
    }
    private boolean select(List<Topic> pool,List<Topic> out,Random rng,Set<String> recent,int[] budget){
        if(out.size()==5)return true;
        var slot=mode.equals("普通")&&out.size()<4?SLOTS.get(out.size()):categories;
        if(mode.equals("普通")&&out.size()==2&&rows.stream().anyMatch(x->x.category.equals("动漫文化")))slot=Set.of("动漫文化","弹幕文化");
        var valid=new ArrayList<Topic>();
        int total=0;
        for(var t:pool)if(slot.contains(t.category)&&out.stream().noneMatch(x->x.group.equals(t.group))){
            valid.add(t);total+=t.weight*(recent.contains(t.id)?1:4);
        }
        while(total>0&&--budget[0]>=0){
            int n=rng.nextInt(total);
            for(int i=0;i<valid.size();i++){
                var t=valid.get(i);int w=t.weight*(recent.contains(t.id)?1:4);
                if((n-=w)>=0)continue;
                total-=w;valid.remove(i);out.add(t);
                if(select(pool,out,rng,recent,budget))return true;
                out.removeLast();break;
            }
        }
        return false;
    }
}
