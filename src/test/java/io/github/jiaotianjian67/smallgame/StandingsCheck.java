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
    private static void layout(){
        assert PanelMetrics.rankWidth(165)==132;
        assert PanelMetrics.rankWidth(135)==108;
        for(int width=135;width<=165;width++){
            int rank=PanelMetrics.rankWidth(width);
            assert Math.abs(rank-width*.8)<=.5;
            for(float base:new float[]{.75f,1f,1.25f}){
                for(int score:new int[]{15,30,45,54}){
                    int available=rank-49-score;
                    for(int name:new int[]{0,4,16,40,96,144,192}){
                        float scale=PanelMetrics.nameScale(base,name,available);
                        assert scale>0&&scale<=base;
                        assert scale*name<=available+.001f;
                        if(base*name<=available)assert scale==base;
                        else assert Math.abs(scale*name-available)<.001f;
                    }
                }
            }
        }
    }
    private static void auditFrame()throws Exception{
        var fields=new ArrayList<Field>();
        fields.add(new Field("sg:audit","公平监测","信号仅供核实","","left"));
        for(int i=0;i<32;i++)fields.add(new Field("sg:audit:"+i,"Player_1234567"+i,
            "模组 · 小地图、世界地图、自由视角、实体描边","","left"));
        var v=new View("match","hud","test",fields,List.of(),1,0,0);
        assert Frames.decode(null,Frames.encode(null,v,true)).view().fields().equals(fields);
    }
    public static void main(String[] args)throws Exception{
        auditFrame();
        layout();
        assert Sidebar.wrap("§7欢迎回来 §fjiao_tianjian").size()==1;
        assert Sidebar.wrap("§7想马上开玩？ §f点击一键快配").size()==1;
        assert Sidebar.wrap("12345678901234567890").size()==1;
        assert Sidebar.wrap("§7规则 §f"+"玩".repeat(9)+"😀").size()==1;
        assert Sidebar.wrap("§a§l开局\n准备§r\n继续").equals(List.of("§a§l开局","§a§l准备§r","继续"));
        var longFields=new ArrayList<Field>();
        longFields.add(new Field("rules","规则","中".repeat(45),""));
        longFields.add(new Field("time","时间","100",""));
        assert Sidebar.lines(longFields,List.of()).size()==4;
        assert Sidebar.wrap("界".repeat(24)).equals(List.of("界".repeat(14),"界".repeat(10)));
        assert Sidebar.wrap("§l"+"界".repeat(13)).getLast().equals("§l界");
        assert Sidebar.wrap("1234567890"+"界".repeat(9)).getLast().equals("界");
        assert Sidebar.lines(longFields,Sidebar.wrap("§b"+"长".repeat(15))).getFirst().equals("§b长");
        for(int i=1;i<12;i++)longFields.add(new Field("p"+i,"参数","值".repeat(40),""));
        longFields.add(new Field("sg:ranks","实时排名","积分",""));
        for(int i=1;i<5;i++)longFields.add(new Field("sg:place:"+i,"#"+i+" Player","50 分",""));
        longFields.add(new Field("sg:self:viewer","#128 ABCDEFGHIJKLMNOP","12345 分",""));
        var sample=new ArrayList<Field>();
        sample.add(Standings.title("积分"));
        for(int i=1;i<=32;i++)sample.add(new Field((i==32?"sg:self:":"sg:place:")+i,"#"+i+" P"+i,"1",""));
        var first=Standings.visible(sample,1+Standings.DEFAULT_ROWS);
        assert first.size()==9&&first.getLast().label().equals("#8 P8");
        assert Standings.visible(sample,33).size()==33;
        assert Sidebar.lines(sample,List.of()).size()==9;
        var limited=Sidebar.lines(longFields,List.of());
        assert limited.size()==15&&limited.getLast().startsWith("§b#128 ")&&limited.getLast().endsWith("12345 分");
        for(String line:limited){
            String visible=line.replaceAll("§.","");
            assert visible.codePointCount(0,visible.length())<=20:line;
        }
        var loader=new Packs(Path.of("build"));
        loader.reload();
        assert !loader.all().isEmpty();
        var full=new ArrayList<UUID>();
        for(int i=0;i<128;i++)full.add(new UUID(1,i));
        var loaded=new Game(loader.all().values().iterator().next(),full,100,14);
        for(int i=0;i<=full.size();i++){
            var ranks=loaded.snapshotRanks();
            for(var id:full)assert ranks.applyAsInt(id)==loaded.rank(id);
            if(i<full.size())loaded.eliminate(full.get(i),100+i/4,"测试");
        }
        var members=new LinkedHashMap<UUID,String>();
        for(int i=0;i<8;i++)members.put(new UUID(0,i),"Player"+i);
        var ids=List.copyOf(members.keySet());
        var me=ids.getLast();
        var game=new Game(loader.all().values().iterator().next(),ids,100,14);
        var room=new Room(loader.all().values().iterator().next(),1);
        var lead=ids.getFirst();
        var training=new Room(room.pack,2);
        for(var id:ids)training.add(id,members.get(id),room.pack);
        training.privacy(lead,true);
        training.audience=false;
        training.ready(lead,true,1);
        training.format(lead,2,true);
        assert training.ready.isEmpty()&&training.practice&&training.minimum()>=2;
        for(var id:ids)training.ready(id,true,2);
        training.begin(training.countdown);
        var teamRows=new ArrayList<Field>();
        training.game.standings(training.members).append(teamRows,lead);
        assert teamRows.size()==3&&teamRows.stream().filter(Standings::self).count()==1;
        var other=new UUID(0,99);
        assert !training.permits(other,5,true);
        var next=training.nextRound(training.pack);
        assert next.restricted()&&!next.audience&&next.practice&&next.teamCount==2;
        assert next.teams==null&&!next.permits(other,8,false);
        room.members.putAll(members);
        var visitor=new UUID(42,10);
        assert !room.liveMatch();
        room.game=game;room.building=true;
        assert !room.liveMatch();
        room.building=false;
        assert room.liveMatch();
        room.admitGuest(visitor);
        assert room.viewers().size()==9&&room.members.size()==8&&!room.members.containsKey(visitor);
        assert !MatchItems.present(room,visitor)&&!game.alive(visitor);
        for(var duplicate:List.of(visitor,me)){
            try{room.admitGuest(duplicate);throw new AssertionError();}catch(IllegalStateException expected){}
        }
        var guestFields=new ArrayList<Field>();
        var guestActions=new ArrayList<Button>();
        Pages.roomTile(guestFields,guestActions,room.pack,1,null,room,"");
        assert guestActions.getFirst().label().equals("观战")&&guestActions.getFirst().action().equals("join "+room.key);
        Lobby.roomRow(guestFields,guestActions,room.pack,1,room,null,"",false);
        assert guestActions.getLast().label().equals("观战");
        Lobby.room(guestFields,guestActions,room,null,"");
        assert guestActions.getLast().label().startsWith("观战 ");
        guestFields.clear();
        Pages.publicScores(room,guestFields);
        assert guestFields.stream().noneMatch(Standings::self);
        assert guestFields.stream().anyMatch(Standings::header);
        assert guestFields.stream().noneMatch(f->visitor.equals(Standings.player(f)));
        var guestView=new View("guest","hud","观战",guestFields,List.of(),101,0,0);
        assert Frames.decode(null,Frames.encode(null,guestView,true)).view().equals(guestView);
        room.returnAt=300;
        assert !room.liveMatch();
        var sink=new PacksCheck.Stub();
        game.tick(139,Map.of(),sink);
        assert game.rankingPoints(me)==0;
        var before=view(game,members,me,139);
        var state=Frames.decode(null,Frames.encode(null,before,true));
        assert state.view().fields().equals(before.fields());
        assert before.fields().size()==9;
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
