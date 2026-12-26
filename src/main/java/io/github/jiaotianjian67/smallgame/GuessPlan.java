package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Immutable private answer index. Never serialize this plan to a player. */
public final class GuessPlan {
    static final Set<String> SPECIAL=Set.of("rules:rotation","rules:answers","chat:room_guess");
    public static final Set<String> REQUIRED=Set.of("core:1","room:large","arena:plots","items:creative",
        "actors:floor","rules:topics","views:plot_screen","rules:rotation","rules:answers","chat:room_guess");
    public enum Verdict { HIT, NEAR, PRIVATE, WRONG }
    public record Mode(String name,int seconds,int level,Set<String> categories,List<Integer> remaining){}
    record Card(String key,String title,String category,int level,String direction,String clue,
                Set<String> answers,Set<String> near,Set<String> deny,String group){}
    public final String revision,sha256,packHash,template;
    public final int stride;
    public final List<Mode> modes;
    private final Map<String,Card> cards=new LinkedHashMap<>();
    private final Map<String,String> answers=new HashMap<>();
    private static final Pattern CLEAN=Pattern.compile("(?U)[\\s\\p{P}\\p{Cf}\\p{S}]+");
    private static final Pattern PHRASE=Pattern.compile("^(?:我觉得这是|这个应该是|这应该是|我猜这个是|我觉得是|这是不是|这就是|这个是|那是|难道是|我猜它是|我猜是|我猜|我认为是|应该是|是不是|看起来像|好像是|这是|答案是|是)");
    private static final Pattern UNIT=Pattern.compile("^(?:一个|一只|一辆|一把|一座|一张|一台|一条|一棵|一杯|一间|一架|一艘|一块|一根|一朵|一瓶|一套|一颗|一双|一部|一匹|一头|一串)");
    private static final Pattern END=Pattern.compile("(?:对不对|对吗|没错吧|[吧吗呢呀啊啦哦嘛哇]{1,3})$");
    static String norm(String s){
        return CLEAN.matcher(Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)).replaceAll("");
    }
    private static Set<String> words(JsonArray a,int limit){
        check(a.size()<=limit,"词表超限");
        var set=new LinkedHashSet<String>();
        for(var e:a){
            var word=norm(text(e,64,"词"));
            check(!word.isEmpty()&&set.add(word),"词为空或重复");
        }
        return Set.copyOf(set);
    }
    static void validate(Api.Pack p){
        var data=p.data();var m=data.getAsJsonObject("manifest");
        var req=new HashSet<String>();
        for(var v:m.getAsJsonArray("requires"))check(req.add(v.getAsString()),"能力重复");
        check(req.equals(REQUIRED)&&p.min()==3&&p.max()==32&&p.grace()==15,"轮换依赖、人数或重连窗口错误");
        check(m.getAsJsonArray("depends").size()==1,"需唯一题库来源");
        var a=data.getAsJsonObject("arena");keys(a,"plots");
        var plot=a.getAsJsonObject("plots");keys(plot,"stride template");
        exact(plot,"stride",48,128);
        check(str(plot,"template").matches("[a-z][a-z0-9_]{0,31}"),"非法模板标识");
        var rules=data.getAsJsonObject("rules");keys(rules,"guess");
        keys(rules.getAsJsonObject("guess"),"revision sha256 rows modes");
    }
    public static GuessPlan read(Api.Pack p,Collection<Api.Pack> catalog){
        validate(p);
        var id=p.data().getAsJsonObject("manifest").getAsJsonArray("depends").get(0).getAsString();
        var provider=catalog.stream().filter(x->x.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("缺少题库"));
        check(provider.arenaHas("plots"),"题库来源无效");
        return new GuessPlan(p,provider.data().getAsJsonObject("rules").getAsJsonObject("topics"));
    }
    private GuessPlan(Api.Pack p,JsonObject topics){
        var data=p.data();var o=data.getAsJsonObject("rules").getAsJsonObject("guess");
        var plot=data.getAsJsonObject("arena").getAsJsonObject("plots");
        template=str(plot,"template");stride=exact(plot,"stride",48,128);
        packHash=p.hash();revision=str(o,"revision");sha256=text(o.get("sha256"),64,"sha256");
        check(topics!=null&&revision.equals(str(topics,"revision")),"共享题库修订不匹配");
        try{
            var hash=MessageDigest.getInstance("SHA-256").digest(topics.toString().getBytes(StandardCharsets.UTF_8));
            check(sha256.equals(HexFormat.of().formatHex(hash)),"共享题库摘要不匹配");
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        var index=new HashMap<String,ThemeBank.Topic>();
        for(var t:new ThemeBank(topics).rows)if(t.enabled())index.put(norm(t.title()),t);
        for(var e:o.getAsJsonArray("rows")){
            var r=e.getAsJsonObject();keys(r,"key ref title category level direction clue aliases near deny");
            String k=str(r,"key"),title=text(r.get("title"),32,"题名"),category=str(r,"category");
            check(k.matches("[a-z][a-z0-9_]{0,47}")&&!cards.containsKey(k),"题键无效或重复");
            var all=new HashSet<>(words(r.getAsJsonArray("aliases"),32));
            check(!norm(title).isEmpty()&&all.add(norm(title)),"题名为空或重复");
            var near=words(r.getAsJsonArray("near"),16);var deny=words(r.getAsJsonArray("deny"),16);
            check(Collections.disjoint(near,deny)&&Collections.disjoint(deny,all),"保护词冲突");
            String direction=str(r,"direction"),clue=text(r.get("clue"),96,"提示");
            String hints=norm(category+direction+clue);
            String ref=str(r,"ref");ThemeBank.Topic shared=null;
            for(String a:all){
                check(answers.putIfAbsent(a,k)==null&&!hints.contains(a),"答案冲突或提示泄题 "+k);
                var hit=index.get(a);
                if(hit!=null){check(hit.id().equals(ref),"共享题目引用错误 "+k);shared=hit;}
            }
            check(shared!=null||ref.equals("local"),"题目不存在或未启用 "+k);
            cards.put(k,new Card(k,title,category,exact(r,"level",1,3),direction,clue,Set.copyOf(all),near,deny,
                shared==null?"local:"+k:shared.group()));
        }
        for(var c:cards.values())check(Collections.disjoint(c.near,answers.keySet()),"接近词覆盖标准答案");
        var list=new ArrayList<Mode>();var names=new HashSet<String>();
        for(var e:o.getAsJsonArray("modes")){
            var m=e.getAsJsonObject();keys(m,"name seconds level categories remaining");
            String name=str(m,"name");check(names.add(name),"重复模式");
            int seconds=exact(m,"seconds",30,300),prev=seconds;
            var ticks=new ArrayList<Integer>();
            for(var v:m.getAsJsonArray("remaining")){
                var tmp=new JsonObject();tmp.add("n",v);
                prev=exact(tmp,"n",1,prev-1);ticks.add(prev);
            }
            var cats=new HashSet<String>();
            for(var v:m.getAsJsonArray("categories")){
                String cat=text(v,48,"类别");
                check(cats.add(cat)&&cards.values().stream().anyMatch(c->c.category.equals(cat)),"类别无效");
            }
            var mode=new Mode(name,seconds,exact(m,"level",1,3),Set.copyOf(cats),List.copyOf(ticks));
            check(ticks.size()==5&&pool(mode).stream().map(Card::group).distinct().count()>=17,"五段提示或候选余量不足");
            list.add(mode);
        }
        check(list.size()==3,"需三模式");modes=List.copyOf(list);
    }
    List<Card> pool(Mode m){
        return cards.values().stream().filter(c->c.level<=m.level&&(m.categories.isEmpty()||m.categories.contains(c.category))).toList();
    }
    public int size(){return cards.size();}
    public Verdict classify(String key,String raw){
        if(raw==null||raw.indexOf('§')>=0||raw.length()>192||raw.codePointCount(0,raw.length())>96||raw.chars().anyMatch(Character::isISOControl))return Verdict.PRIVATE;
        var c=cards.get(key);if(c==null)return Verdict.PRIVATE;
        String s=norm(raw);
        if(s.isEmpty())return Verdict.PRIVATE;
        if(c.answers.contains(s))return Verdict.HIT;
        String phrase=PHRASE.matcher(s).replaceFirst("");
        String clean=UNIT.matcher(phrase).replaceFirst("");
        for(String candidate:List.of(phrase,clean)){
            if(c.answers.contains(candidate))return Verdict.HIT;
            var end=END.matcher(candidate);
            if(end.find())for(int i=end.start();i<candidate.length();i++)
                if(c.answers.contains(candidate.substring(0,i)))return Verdict.HIT;
        }
        clean=END.matcher(clean).replaceFirst("");
        if(c.near.contains(clean))return Verdict.NEAR;
        for(var a:c.answers)if(s.contains(a))return Verdict.PRIVATE;
        if(c.deny.contains(clean)||answers.containsKey(clean))return Verdict.WRONG;
        for(var a:c.answers)if(a.length()>=3&&Math.abs(a.length()-clean.length())==1){
            String longer=a.length()>clean.length()?a:clean,shorter=longer==a?clean:a;
            int at=0;
            while(at<shorter.length()&&shorter.charAt(at)==longer.charAt(at))at++;
            if(longer.regionMatches(at+1,shorter,at,shorter.length()-at))return Verdict.NEAR;
        }
        for(var a:c.answers)if(a.length()>=3&&a.length()==clean.length()){
            int diff=0;
            for(int i=0;i<a.length()&&diff<2;i++)if(a.charAt(i)!=clean.charAt(i))diff++;
            if(diff==1)return Verdict.NEAR;
        }
        return Verdict.WRONG;
    }
}
