package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.GuessRound.*;
import static io.github.jiaotianjian67.smallgame.GuessPlan.Verdict.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Development fixture only. Arguments: temporary test root containing control packs, TSV directory. */
public final class GuessCheck {
    static List<String[]> rows(Path dir,String name)throws Exception{
        return Files.readAllLines(dir.resolve(name+".tsv")).stream().skip(1).map(s->s.split("\t",-1)).toList();
    }
    static JsonArray array(String value){
        var a=new JsonArray();if(!value.isEmpty())for(String s:value.split("\\|"))a.add(s);return a;
    }
    static JsonObject fixture(Path dir)throws Exception{
        var data=new JsonObject();
        var m=JsonParser.parseString("""
            {"format":1,"level":"L1","id":"guessprobe","version":"0.0.0","alias":"guessprobe","name":"测试","mode":"经典",
             "description":"测试","icon":"minecraft:bricks","min":3,"max":32,"countdown":5,"grace":15,"optional":[],"depends":["buildmaster"]}
            """).getAsJsonObject();
        m.add("requires",array(String.join("|",new TreeSet<>(GuessPlan.REQUIRED))));data.add("manifest",m);
        data.add("arena",JsonParser.parseString("{\"plots\":{\"stride\":64,\"template\":\"generated\"}}"));
        data.add("views",JsonParser.parseString("{\"title\":\"猜题\",\"goal\":\"猜中主题\",\"fields\":[{\"id\":\"target\",\"label\":\"目标\",\"visible\":\"always\"},{\"id\":\"alive\",\"label\":\"人数\",\"visible\":\"always\"},{\"id\":\"time\",\"label\":\"时间\",\"visible\":\"always\"}],\"buttons\":[{\"label\":\"离开\",\"action\":\"leave\",\"icon\":\"minecraft:barrier\"}]}"));
        var rules=new JsonObject();var guess=new JsonObject();data.add("rules",rules);rules.add("guess",guess);
        var meta=Files.readAllLines(dir.resolve("shared.tsv")).getFirst().split("\t");
        guess.addProperty("revision",meta[0]);guess.addProperty("sha256",meta[1]);
        var refs=new HashMap<String,String>();for(var a:rows(dir,"shared"))refs.put(a[0],a[1]);
        var guards=new HashMap<String,String[]>();for(var a:rows(dir,"guards"))guards.put(a[0],a);
        var cards=new JsonArray();guess.add("rows",cards);
        for(String file:"mob item structure redstone farm engineering daily life art holiday".split(" "))for(var a:rows(dir,file)){
            var c=new JsonObject();cards.add(c);c.addProperty("key",a[0]);c.addProperty("ref",refs.getOrDefault(a[0],"local"));
            c.addProperty("title",a[1]);c.addProperty("category",a[4]);c.addProperty("level",Integer.parseInt(a[5]));
            c.addProperty("direction",a[6]);c.addProperty("clue",a[7]);
            var aliases=array(a[3]);aliases.add(a[2]);c.add("aliases",aliases);
            var g=guards.getOrDefault(a[0],new String[]{"","",""});c.add("near",array(g[1]));c.add("deny",array(g[2]));
        }
        var modes=new JsonArray();guess.add("modes",modes);
        for(var a:rows(dir,"modes")){
            var o=new JsonObject();modes.add(o);o.addProperty("name",a[0]);o.addProperty("seconds",Integer.parseInt(a[2]));
            o.addProperty("level",a[1].equals("难度1")?1:3);o.add("categories",array(a[1].contains("|")?a[1]:""));
            var times=new JsonArray();for(int i=3;i<8;i++)times.add(Integer.parseInt(a[i]));o.add("remaining",times);
        }
        return data;
    }
    static void write(Path file,JsonObject data)throws Exception{
        try(var out=new ZipOutputStream(Files.newOutputStream(file))){
            for(var key:data.keySet()){
                out.putNextEntry(new ZipEntry(key+".json"));out.write(data.get(key).toString().getBytes(UTF_8));out.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(!GuessCheck.class.desiredAssertionStatus())throw new IllegalStateException("use -ea");
        Path root=Path.of(args[0]),file=root.resolve("packs/guessprobe.zip");
        if(!Files.exists(root.resolve("probe-only")))throw new IllegalArgumentException("需要隔离测试目录");
        var data=fixture(Path.of(args[1]));write(file,data);
        var closed=new Packs(root,true);closed.reload();assert !closed.all().containsKey("guessprobe");
        var loader=new Packs(root,true,true);System.out.println(loader.reload());
        var pack=loader.all().get("guessprobe");assert pack!=null;
        var plan=GuessPlan.read(pack,loader.all().values());assert plan.size()==300;
        var guess=data.getAsJsonObject("rules").getAsJsonObject("guess");
        int count=0;
        for(var item:guess.getAsJsonArray("rows")){
            var c=item.getAsJsonObject();var key=c.get("key").getAsString();var name=c.get("title").getAsString();
            assert plan.classify(key,"我猜是"+name+"！")==HIT:key;count++;
            assert plan.classify(key,"不是"+name)==PRIVATE:key;
            for(var a:c.getAsJsonArray("aliases")){assert plan.classify(key,a.getAsString())==HIT;count++;}
        }
        assert count==751;
        for(var a:rows(Path.of(args[1]),"guards")){
            for(var word:array(a[1]))assert plan.classify(a[0],word.getAsString())==NEAR:word;
            for(var word:array(a[2]))assert plan.classify(a[0],word.getAsString())!=HIT:word;
        }
        assert plan.classify("iron_farm","ＩＲＯＮ　ＦＡＲＭ")==HIT;
        assert plan.classify("iron_farm","刷铁几")==NEAR;
        assert plan.classify("iron_farm","刷金机")==WRONG;
        assert plan.classify("iron_farm","刷铁机还是刷金机")==PRIVATE;
        for(var k:List.of("sha256","revision","rows","modes")){
            var old=guess.remove(k);write(file,data);var summary=loader.reload();
            assert summary.contains("回退")&&loader.all().get("guessprobe").hash().equals(pack.hash()):summary;
            var cold=new Packs(root,true,true);cold.reload();
            assert cold.all().containsKey("buildmaster")&&!cold.all().containsKey("guessprobe"):k;
            guess.add(k,old);
        }
        write(file,data);
        for(int mode=0;mode<3;mode++)for(int n=3;n<=32;n++)for(int seed=0;seed<4;seed++)play(plan,n,mode,seed);
        edges(plan);reconnect(plan);
        System.out.println("PASS 300 cards / 751 answers / 360 matches / 4 rollbacks + edge cases + 90 reconnect scenarios");
    }
    static void play(GuessPlan p,int n,int m,int seed){
        var seats=new ArrayList<UUID>();for(int i=0;i<n;i++)seats.add(new UUID(0,i));
        var g=new GuessRound(p,m,seats,Map.of(),seats.getFirst(),seed,0);
        var seen=new HashSet<UUID>();var topics=new HashSet<String>();long t=0;
        assert !g.board().builder().equals(seats.getFirst());
        while(g.board().phase()==Phase.PICK){
            var b=g.board().builder();assert seen.add(b);
            var options=g.prompt(b);assert g.pick(b,options.token(),-1,t+299);
            var fresh=g.prompt(b);assert Collections.disjoint(options.titles(),fresh.titles());
            assert !g.pick(b,options.token(),0,t+299)&&!g.pick(b,fresh.token(),-1,t+299);
            t+=300;g.advance(t);String answer=g.prompt(b).answer();assert topics.add(answer);
            assert g.board().hints().isEmpty()&&g.board().revealed().isEmpty()&&g.canBuild(b);
            int i=0;
            for(var id:seats)if(!id.equals(b)){
                assert g.prompt(id)==null;
                var mail=g.chat(id,g.board().round(),answer,t+i/2);
                assert g.results().stream().filter(row->row.id().equals(b)).findFirst().orElseThrow().buildPoints()==i+1;
                assert mail.size()==2&&!mail.getLast().message().contains(answer);
                assert mail.getLast().message().startsWith("第 "+(i/2*2+1)+" 名");i++;
            }
            t+=(i-1)/2;assert g.board().phase()==Phase.LOCK&&!g.canBuild(b);
            g.advance(t+=60);assert g.board().revealed().equals(answer);
            g.advance(t+=120);assert g.board().phase()==Phase.CLEAN;
            assert !g.cleaned(0,t)&&g.cleaned(g.board().round(),t);
            g.advance(t+=100);
        }
        assert g.board().phase()==Phase.DONE&&seen.size()==n;
        assert g.results().stream().mapToInt(Result::buildPoints).sum()==(n-1)*seen.size();
    }
    // 选题及建造分别掉线。重连不刷新换题次数、已猜中名单、分数或阶段倒计时。
    static void reconnect(GuessPlan plan){
        for(int mode=0;mode<3;mode++)for(int n=3;n<=32;n++){
            var seats=new ArrayList<UUID>();
            for(int i=0;i<n;i++)seats.add(new UUID(mode+1,i+1));
            var g=new GuessRound(plan,mode,seats,Map.of(),null,n,0);
            var b=g.board().builder();
            var peers=new ArrayList<>(seats);peers.remove(b);
            var first=peers.getFirst();
            var before=g.prompt(b);
            assert g.pick(b,before.token(),-1,1);
            var fresh=g.prompt(b);
            g.disconnect(b,false,2);
            assert g.prompt(b)==null&&!g.pick(b,fresh.token(),0,3);
            assert g.resume(b,301)&&g.board().remaining()==298;
            assert fresh.equals(g.prompt(b))&&!fresh.reroll();
            assert !g.pick(b,before.token(),0,302)&&!g.pick(b,fresh.token(),-1,302);
            assert g.pick(b,fresh.token(),0,303);
            var answer=g.prompt(b).answer();
            assert g.chat(first,1,answer,304).size()==2;
            g.disconnect(first,false,305);
            g.disconnect(b,false,306);
            assert !g.canBuild(b)&&g.chat(peers.getLast(),1,answer,307).isEmpty();
            assert g.resume(first,604)&&g.resume(b,605)&&g.canBuild(b);
            assert g.board().remaining()==20L*plan.modes.get(mode).seconds()-3;
            assert g.prompt(b).answer().equals(answer);
            g.chat(first,1,answer,606);
            assert g.board().hits()==1&&g.results().stream().mapToInt(Result::guessPoints).sum()==10;
            for(int i=1;i<peers.size();i++)assert g.chat(peers.get(i),1,answer,607).size()==2;
            assert g.board().phase()==Phase.LOCK&&!g.canBuild(b);
            g.disconnect(b,false,608);
            assert g.resume(b,609)&&!g.canBuild(b);
            g.advance(667);
            assert g.board().revealed().equals(answer);
            assert g.results().stream().mapToInt(Result::buildPoints).sum()==n-1;
            g.advance(787);
            assert g.cleaned(1,787)&&!g.cleaned(1,787);
            g.advance(887);
            assert g.board().round()==2&&!g.board().builder().equals(b);
            assert g.prompt(b)==null&&!g.pick(b,fresh.token(),0,888);
            var next=g.board().builder();
            g.disconnect(next,false,889);
            g.disconnect(next,false,899);
            assert !g.resume(next,1189)&&g.board().phase()==Phase.REVEAL;
            assert g.board().revealed().isEmpty()&&g.results().stream().mapToInt(Result::buildPoints).sum()==n-1;
        }
    }

    static void edges(GuessPlan p){
        var ids=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        var g=new GuessRound(p,0,ids,Map.of(),null,5,0);var b=g.board().builder();
        var rest=new ArrayList<>(ids);rest.remove(b);var a=rest.getFirst();
        assert g.pick(b,g.prompt(b).token(),0,0);String answer=g.prompt(b).answer();
        assert g.chat(UUID.randomUUID(),1,answer,0).isEmpty()&&g.chat(a,2,answer,0).isEmpty();
        assert g.chat(a,1,"不是"+answer,0).getFirst().recipients().equals(Set.of(a));
        assert g.chat(a,1,answer,14).isEmpty()&&g.chat(a,1,answer,15).size()==2;
        assert g.chat(a,1,"测试聊天内容",30).getFirst().recipients().equals(Set.of(a,b));
        g.disconnect(a,false,31);assert g.resume(a,33);g.chat(a,1,answer,49);assert g.board().hits()==1;
        g.disconnect(b,false,50);assert !g.canBuild(b)&&g.resume(b,349)&&g.board().remaining()==2350;
        g.disconnect(rest.getLast(),true,350);assert g.board().eligible()==3;
        g.advance(2698);assert g.board().hints().size()>=4;
        assert g.chat(rest.get(1),1,answer,2699).isEmpty()&&g.board().phase()==Phase.REVEAL;
        assert g.results().stream().mapToInt(Result::buildPoints).sum()==1;
        var h=new GuessRound(p,0,ids,Map.of(),null,1,0);b=h.board().builder();h.disconnect(b,false,1);
        assert !h.resume(b,301)&&h.board().phase()==Phase.REVEAL&&h.board().revealed().isEmpty();
        h.cancel();assert h.board().phase()==Phase.CANCELLED;
        var q=new GuessRound(p,1,ids,Map.of(),null,2,0);b=q.board().builder();
        assert q.pick(b,q.prompt(b).token(),0,0);answer=q.prompt(b).answer();
        var peers=new ArrayList<>(ids);peers.remove(b);
        var wrong=q.chat(peers.get(0),1,"这绝对是一道测试消息",1);
        assert wrong.size()==1&&wrong.getFirst().recipients().equals(Set.copyOf(ids));
        q.disconnect(peers.get(1),false,2);q.disconnect(peers.get(1),false,10);
        assert !q.resume(peers.get(1),302);
        assert q.chat(peers.get(2),1,answer,1199).size()==2;
        assert q.chat(peers.get(0),1,answer,1200).isEmpty();
        assert q.results().stream().mapToInt(Result::guessPoints).sum()==10;
        assert q.results().stream().mapToInt(Result::buildPoints).sum()==1;
        var r=new GuessRound(p,2,ids,Map.of(),null,3,0);b=r.board().builder();
        var old=r.prompt(b);assert !r.pick(b,old.token(),0,300);
        r.disconnect(b,false,301);assert !r.canBuild(b)&&!r.resume(b,601);
        assert r.board().phase()==Phase.REVEAL&&!r.board().revealed().isEmpty();
    }
}
