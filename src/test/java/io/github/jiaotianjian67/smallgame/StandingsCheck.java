package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class StandingsCheck {
    static View view(Game game,Map<UUID,String> members,UUID viewer,long tick){
        var fields=new ArrayList<Field>();
        game.standings(members).append(fields,viewer);
        return new View("match","hud","test",fields,List.of(),tick,0,0);
    }
    public static void main(String[] args)throws Exception{
        var loader=new Packs(Path.of("build"));
        loader.reload();
        assert !loader.all().isEmpty();
        var members=new LinkedHashMap<UUID,String>();
        for(int i=0;i<8;i++)members.put(new UUID(0,i),"Player"+i);
        var ids=List.copyOf(members.keySet());
        var me=ids.getLast();
        var game=new Game(loader.all().values().iterator().next(),ids,100,14);
        var sink=new PacksCheck.Stub();
        game.tick(139,Map.of(),sink);
        assert game.rankingPoints(me)==0;
        var before=view(game,members,me,139);
        var state=Frames.decode(null,Frames.encode(null,before,true));
        assert state.view().fields().equals(before.fields());
        assert before.fields().size()==6;
        assert before.fields().getLast().label().equals("#1 Player7");
        assert Standings.self(before.fields().getLast());
        assert Standings.player(before.fields().getLast()).equals(me);
        assert !Standings.self(view(game,members,ids.getFirst(),139).fields().getLast());
        game.tick(140,Map.of(),sink);
        assert game.rankingPoints(me)==1;
        game.eliminate(me,140,"测试");
        game.tick(180,Map.of(),sink);
        assert game.rankingPoints(me)==1&&game.rankingPoints(ids.get(0))==2;
        var after=view(game,members,me,180);
        assert after.fields().getLast().label().equals("#8 Player7");
        assert Standings.visible(after.fields(),2).getLast().equals(after.fields().getLast());
        assert Standings.visible(after.fields(),3).size()==3;
        assert Frames.decode(state,Frames.encode(state,after,false)).view().fields().equals(after.fields());
        game.eliminate(ids.get(0),180,"测试");
        assert view(game,members,me,180).fields().get(1).label().equals("#1 Player1");
        game.quit(me,180);
        members.remove(me);
        assert view(game,members,me,180).fields().stream().noneMatch(Standings::self);
    }
}
