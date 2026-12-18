package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class ViewProbe {
    static Map<String,String> read(Game game,UUID player){
        var values=new LinkedHashMap<String,String>();
        for(var field:game.fields(player))assert values.put(field.id(),field.value())==null;
        return values;
    }
    static void check(Pack pack,Room.Mode mode,Effects fx){
        var room=new Room(pack,1);
        UUID a=new UUID(3,1),b=new UUID(3,2);
        room.add(a,"A",pack);
        room.add(b,"B",pack);
        int start=40;
        var game=new Game(pack,List.of(a,b),start,99,mode);
        room.game=game;
        int scale=mode.id().equals("speed")?2:1;
        game.nextCenter=600/scale;
        game.previewTier.put(a,"稀有");
        game.tick(start+20,Map.of(),fx);
        var first=read(game,a);
        assert first.size()==7 && !first.containsKey("reason"):first;
        assert first.get("target").equals("搭桥抢礼物，躲开上涨的虚空");
        assert first.get("time").equals("00:01") && first.get("alive").equals("2 / 2"):first;
        assert first.get("center").equals((30/scale-1)+" 秒") && first.get("void_line").equals("-24.0");
        assert first.get("preview").equals("稀有") && read(game,b).get("preview").equals("待定");
        game.nextCenter=-1;
        game.previewTier.clear();
        for(int i=0;i<4;i++){
            game.tick(start+new int[]{40,600,2400,3600}[i]/scale,Map.of(),fx);
            assert read(game,a).get("stage").equals("阶段 "+(i+1));
        }
        game.tick(start+4800/scale,Map.of(),fx);
        var extra=read(game,b);
        assert extra.get("stage").equals("加时") && extra.get("center").equals("已结束");
        assert extra.get("void_line").equals("10.0");
        int end=start+5400/scale;
        game.tick(end,Map.of(a,new Foot(.5,16,.5,false),b,new Foot(.5,15,.5,false)),fx);
        assert read(game,b).size()==8 && read(game,b).get("reason").equals("虚空");
        assert !read(game,a).containsKey("reason");
        int[] stats={1,2,3,4,5,6,7,8,9,10,11};
        game.supplyStats.put(a,stats);
        var win=MatchReport.create(room,a,end);
        var loss=MatchReport.create(room,b,end);
        assert win.result()==MatchReport.Result.WIN && loss.result()==MatchReport.Result.LOSS;
        assert loss.personal().equals("虚空") && loss.breakdown().equals(MatchReport.supplies(new int[11]));
        Arrays.fill(stats,0);
        assert win.breakdown().equals(List.of("物资·普通 1 优秀 2 稀有 3","物资·史诗 4 传说 5",
            "物资·搭建 6 拆除 7 使用 8","物资·中央 9 遗物 10 救援 11"));
    }
}
