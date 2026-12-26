package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.GuessPlan.Verdict.*;

public final class GuessCycleCheck {
    static GuessRound room(GuessPlan plan,GuessCycle cycle,List<UUID> seats){
        return new GuessRound(plan,0,seats,Map.of(),null,13,0,cycle);
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("sg-guess");
        var packs=Files.createDirectory(root.resolve("packs"));
        for(String id:List.of("buildguess","buildmaster","luckypillars")){
            var data=new com.google.gson.JsonObject();
            for(String part:List.of("manifest","arena","rules","views"))
                data.add(part,Schema.parse(Files.readString(Path.of("gamepacks",id,"src",part+".json"))));
            GuessCheck.write(packs.resolve(id+".zip"),data);
        }
        var catalog=new Packs(root,true,true);
        var result=catalog.reload();
        assert catalog.all().size()==3:result;
        var plan=GuessPlan.read(catalog.all().get("buildguess"),catalog.all().values());
        var all=plan.pool(plan.modes.getFirst());
        assert all.size()==1057&&all.stream().noneMatch(x->Set.of("方块","农场","红石","工程").contains(x.category()));
        var pop=plan.pool(plan.modes.getLast());
        assert pop.size()==245;
        for(var card:pop.subList(35,pop.size())){
            assert card.answers().size()>=2&&!card.near().isEmpty();
            for(var word:card.answers())assert plan.classify(card.key(),"我猜是"+word+"吧")==HIT:word;
        }
        var unique=new HashSet<String>();
        for(var c:all){
            assert !c.answers().contains("ai")&&!c.answers().contains("改"):c.title();
            assert unique.add(c.clue()):c.title();
            assert plan.classify(c.key(),"我猜是"+c.title()+"！")==HIT:c.title();
            for(String a:c.answers())assert plan.classify(c.key(),a)==HIT:a;
            for(String a:c.near())assert plan.classify(c.key(),a)==NEAR:a;
            for(String a:c.deny())assert plan.classify(c.key(),a)!=HIT:a;
        }
        for(String pair:List.of("汉堡 汉堡包","西红柿 蕃茄","海狮 海狗","手风琴 口风琴")){
            var s=pair.split(" ");
            var card=all.stream().filter(c->c.title().equals(s[0])).findFirst().orElseThrow();
            assert plan.classify(card.key(),s[1])==(s[0].equals("汉堡")||s[0].equals("西红柿")?HIT:NEAR):pair;
        }
        var largeFile=root.resolve("large.txt");
        Files.write(largeFile,all.stream().limit(1024).map(GuessPlan.Card::key).toList());
        var large=new GuessCycle(largeFile);
        assert large.mark(all,all.get(1024))&&new GuessCycle(largeFile).remaining(all).size()==all.size()-1025;
        var ids=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        var file=root.resolve("seen.txt");
        var history=new GuessCycle(file);
        var first=room(plan,history,ids);var other=room(plan,history,ids);
        var builder=first.board().builder();
        var q=first.prompt(builder);
        assert first.pick(builder,q.token(),0,1)&&history.count()==1;
        assert other.pick(builder,q.token(),0,1)&&other.board().phase()==GuessRound.Phase.PICK;
        assert !other.prompt(builder).titles().contains(q.titles().getFirst());
        var fresh=new GuessCycle(file);
        assert fresh.count()==1&&fresh.remaining(all).size()==all.size()-1;
        var reroll=room(plan,fresh,ids);
        var before=reroll.prompt(builder).titles();
        assert reroll.pick(builder,reroll.prompt(builder).token(),-1,1)&&fresh.count()==1;
        assert Collections.disjoint(before,reroll.prompt(builder).titles());
        assert !reroll.prompt(builder).reroll();
        assert plan.classify("cat","一只猫")==HIT;
        assert plan.classify("pop_001","这个应该是一键三连对吗")==HIT;
        for(var mode:plan.modes){
            var pool=plan.pool(mode);
            var cycle=new GuessCycle(null);
            for(int i=0;i<pool.size();i++){
                if(mode==plan.modes.getFirst()&&pool.size()-i<=5){
                    var round=room(plan,cycle,ids);
                    var menu=round.prompt(builder);
                    assert menu.titles().size()==pool.size()-i&&!menu.reroll();
                    assert !round.pick(builder,menu.token(),menu.titles().size(),1);
                    round.advance(300);
                    assert round.canBuild(builder)&&cycle.count()==i+1;
                }else assert cycle.mark(pool,pool.get(i));
            }
            assert cycle.count()==pool.size()&&cycle.remaining(pool).size()==pool.size();
            assert cycle.mark(pool,pool.getFirst())&&cycle.count()==1;
            System.out.println(mode.name()+" cycle verified "+pool.size());
        }
    }
}
