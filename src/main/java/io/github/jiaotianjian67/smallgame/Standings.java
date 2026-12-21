package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Field;

/** One snapshot per game tick. Only the visible rows travel with each player's HUD. */
final class Standings {
    private static final String TITLE="sg:ranks", ROW="sg:place:", SELF="sg:self:";
    private record Entry(UUID id,int rank,Field field){}
    private static final int LIMIT=5;
    private final List<Entry> entries;
    private final Map<UUID,Entry> byPlayer=new HashMap<>();
    private final Field title;
    final TeamRound.Score scores;
    private final TeamRound teams;
    private final boolean anonymous;

    Standings(Game game,Map<UUID,String> members){
        teams=game.teams;
        anonymous=game.roles!=null;
        scores=teams==null?null:teams.score(members.keySet(),game::rankingPoints);
        title=new Field(TITLE,teams==null?"实时排名":"队伍排名",game.metric(),"");
        entries=new ArrayList<>();
        if(teams!=null){
            var bySide=new Entry[teams.count];
            for(int i=0;i<teams.count;i++)if(scores.present()[i]){
                int rank=scores.rank(i);
                entries.add(bySide[i]=new Entry(null,rank,new Field(ROW+"team"+i,"#"+rank+" 第 "+(i+1)+" 队",scores.totals()[i]+" 分","")));
            }
            entries.sort(Comparator.comparingInt(Entry::rank));
            for(var id:members.keySet())byPlayer.put(id,bySide[teams.index(id)]);
            return;
        }
        var ranks=game.snapshotRanks();
        members.forEach((id,name)->{
            int rank=ranks.applyAsInt(id);
            String label="#"+rank+" "+name;
            entries.add(new Entry(id,rank,new Field(ROW+id,label,game.rankingPoints(id)+" 分","")));
        });
        entries.sort(Comparator.comparingInt(Entry::rank));
        for(var entry:entries)byPlayer.put(entry.id(),entry);
    }

    void append(List<Field> fields,UUID viewer){
        fields.add(title);
        var me=byPlayer.get(viewer);
        boolean shown=false;
        for(int i=0;i<Math.min(LIMIT,entries.size());i++){
            var entry=entries.get(i);
            if(i==LIMIT-1&&!shown&&me!=null)entry=me;
            var f=entry.field();
            if(anonymous){
                if(entry==me)shown=true;
                fields.add(new Field((entry==me?SELF:ROW)+"anon"+i,"#"+entry.rank()+" "+(entry==me?"自己":"玩家"),f.value(),""));
            }else if(entry==me){
                shown=true;
                fields.add(new Field(SELF+viewer,f.label(),f.value(),""));
            }else fields.add(f);
        }
    }

    static UUID player(Field f){
        if(f.id().startsWith(ROW+"team"))return null;
        try{return UUID.fromString(f.id().substring(f.id().lastIndexOf(':')+1));}
        catch(IllegalArgumentException invalid){return null;}
    }
    static boolean self(Field f){return f.id().startsWith(SELF);}
    static boolean header(Field f){return TITLE.equals(f.id());}
    static boolean contains(Field f){return header(f)||self(f)||f.id().startsWith(ROW);}
    static List<Field> visible(List<Field> fields,int slots){
        if(slots<2)return List.of();
        var rows=new ArrayList<Field>();
        for(var f:fields)if(contains(f)){
            if(rows.size()<slots)rows.add(f);
            else if(self(f))rows.set(slots-1,f);
        }
        return rows;
    }
}
