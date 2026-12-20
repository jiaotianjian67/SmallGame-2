package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

public final class CareerCheck {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("career");
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID();
        var first=new Career.Batch(UUID.randomUUID(),100,"one","游戏","经典",3,List.of(
            new Career.Entry(a,"same","胜利",1200,"第 1 名"),new Career.Entry(b,"B","胜利",800,"并列"),
            new Career.Entry(c,"same","失败",600,"第 3 名")));
        try(var db=new Career(root)){
            assert db.rank(a)==0&&db.hallBoard("one").contains("暂无");
            db.record(first);db.record(first);
            assert db.rank(a)==1&&db.rank(b)==1&&db.rank(c)==3;
            for(int i=0;i<110;i++)db.record(new Career.Batch(UUID.randomUUID(),200+i,"two","另一个游戏","派对",2,
                List.of(new Career.Entry(a,"new",i==0?"胜利":i==1?"退出":"无人获胜",20,"历史"))));
        }
        try(var db=new Career(root)){
            assert db.healthy();
            db.record(first);
            var s=db.stats(a);
            assert s.name.equals("new")&&s.total.games==111&&s.total.wins==2&&s.total.exits==1;
            assert s.total.ticks==3400&&s.games.get("one").ticks==1200&&s.games.get("two").ticks==2200;
            assert s.recent.size()==100&&s.recent.getFirst().date()==309&&s.recent.getLast().room()==2;
            assert db.rank(a)==1&&db.rank(b)==2&&db.rank(c)==3;
            assert db.stats(c).total.wins==0;
            assert db.hallBoard("two").lines().count()==1&&!db.hallBoard("two").contains(" · B ");
            assert db.hallBoard("one").lines().count()==3&&db.hallBoard("one").contains("3 · same");
            assert !db.hallBoard("one").contains("2 胜");
            assert Career.time(73220).equals("1小时1分1秒");
        }
        var file=root.resolve("results-v1.jsonl");
        assert Files.readAllLines(file).size()==111;
        Files.writeString(file,"partial",StandardOpenOption.APPEND);
        var original=Files.readAllBytes(file);
        try(var db=new Career(root)){
            assert !db.healthy()&&db.stats(a).total.games==111;
            db.record(first);
        }
        assert Arrays.equals(original,Files.readAllBytes(file));
        Files.delete(file);Files.delete(root);
        System.out.println("CareerCheck PASS");
    }
}
