package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Pages {
    private static String version(){return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("smallgame")
        .map(m->m.getMetadata().getVersion().getFriendlyString()).orElse("开发环境");}
    private static Button b(String name,String action,String icon){return new Button(name,action,"minecraft:"+icon);}
    private static Field f(String id,String label,String value){return new Field(id,label,value,"minecraft:paper");}
    static final String WIN="活到最后";
    static String wording(String text){return text.replace("最后存活者获胜",WIN);}
    private static boolean captureMode(Room r){
        if(r.game!=null)return r.game.landing!=null&&r.game.landing.round.capture;
        if(r.selectedMode()==null||!r.pack.data().getAsJsonObject("arena").has("landing"))return false;
        for(var entry:r.pack.data().getAsJsonObject("rules").getAsJsonArray("modes")){
            var mode=entry.getAsJsonObject();
            if(mode.get("id").getAsString().equals(r.selectedMode().id())){
                var options=mode.getAsJsonObject("landing");
                return options.has("capture")&&options.get("capture").getAsBoolean();
            }
        }
        return false;
    }
    static String goal(Room r){return captureMode(r)?"落点中心抢格，满池可互抢":goal(r.pack);}
    static String objective(Room r){
        if(captureMode(r))return goal(r);
        var mode=r.selectedMode();
        String goal=fullGoal(r.pack);
        if(mode==null||mode.description().isBlank())return goal;
        String detail=wording(mode.description());
        return detail.contains(goal)?detail:goal+" · "+detail;
    }
    static String headline(Room r){
        if(r.game!=null&&r.game.search!=null)return "躲藏或搜寻";
        if(r.teamCount>0)return "争夺团队积分";
        if(captureMode(r))return "落点抢格";
        if(r.pack.capture())return "捕捉得分";
        if(r.game!=null&&r.game.territory!=null)return "争夺领地";
        if(r.game!=null&&r.game.landing!=null)return "落点挑战";
        String action=fullGoal(r.pack).split("[，。；]",2)[0];
        return !action.isBlank()&&action.codePointCount(0,action.length())<=9?action:"生存挑战";
    }
    static String victory(Room r){
        if(r.teamCount>0)return "队伍总分最高，并列同胜";
        if(captureMode(r))return "到时持格最多，并列同胜";
        if(r.game!=null&&r.game.landing!=null)return "存活者中积分最高者获胜";
        if(r.game!=null&&r.game.targets!=null&&r.game.targets.teams())return "队伍捕捉积分最高者获胜";
        return victory(r.pack);
    }
    static String victory(Pack pack){
        if(pack.mapped())return "杀手消灭守方获胜，守方需存活到时或消灭杀手";
        if(pack.data().getAsJsonObject("rules").has("search"))return "全找到则寻找方胜，否则躲藏方胜";
        var arena=pack.data().getAsJsonObject("arena");
        if(arena.has("territory"))return "占领最多，并列同胜";
        if(arena.has("landing"))return "按模式比存活或积分";
        if(pack.capture())return "积分最高，同分先达者胜";
        int ticks=pack.soloTicks();
        if(ticks==0)return WIN;
        return "单人坚持"+(ticks%20==0?Integer.toString(ticks/20):Double.toString(ticks/20.0))+"秒，多人活到最后";
    }
    private static String fullGoal(Pack pack){return wording(pack.goal()).replaceAll("\\s+"," ").strip();}
    static String goal(Pack pack){
        String text=fullGoal(pack);
        return text.codePointCount(0,text.length())<=16?text:text.substring(0,text.offsetByCodePoints(0,15))+"…";
    }
    static List<Field> parameters(Room r,boolean sidebar){
        List<Field> fields=new ArrayList<>();
        fields.add(f("sg_ready","开局条件","全员准备 "+r.ready.size()+"/"+r.members.size()));
        if(sidebar)fields.add(f("online","实时人数",(r.members.size()-r.offline.size())+" 人"));
        fields.add(f("capacity","人数",r.minimum()+"–"+r.maximum()+" 人"));
        fields.add(f("mode","模式",r.modeLabel()));
        fields.add(f("pvp","PvP",r.pvpLabel()));
        if(r.profile()!=null)fields.add(f("species","目标",r.profile().label()));
        if(sidebar)return fields;
        fields.add(f("rules","规则",goal(r)));
        fields.add(f("win","获胜条件",victory(r)));
        return fields;
    }
    static View readySidebar(Room r,long now){
        var fields=parameters(r,true);
        fields.add(f("area","位置",r.slot+" 号房准备区"));
        fields.add(f("hint","说明","准备后等待开局"));
        return new View("","hud",r.pack.name(),fields,List.of(),now,r.countdown,0);
    }
    static View readyCard(Room r,long now){
        return new View("","hud",r.pack.name()+" · "+r.slot+"号房",parameters(r,true),List.of(),now,r.countdown,0);
    }
    static Button hallButton(Pack pack){
        return b("进入大厅","hall "+pack.id(),"ender_pearl");
    }
    static View hallSidebar(Pack pack,long now){
        return new View("","hud",pack.name(),List.of(
            f("sg_hall","位置","游戏大厅"),f("hint","选房","用指南针选房间"),
            f("hub","返回主城","/hub")),List.of(),now,0,0);
    }
    static Button currentRoom(Room room){
        return b("当前房间",room.game!=null&&!room.building?"controls":"room","ender_pearl");
    }
    static String panel(boolean enhanced,boolean playing,boolean seated,boolean inHall){
        if(enhanced)return "lobby";
        if(playing)return "controls";
        return seated?"room":inHall?"detail":"lobby";
    }
    static String settlementShortcut(int slot){
        return switch(slot){case 0->"controls";case 4->"view cycle";case 8->"leave";default->"";};
    }
    static String shortcut(int slot,boolean ready,boolean building){
        return switch(slot){
            case 0 -> "open";
            case 4 -> building?"":ready?"unready":"ready";
            case 8 -> building?"":"leave";
            default -> "";
        };
    }
    private static final java.time.format.DateTimeFormatter DATE=java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static String summary(Career.Totals t){return t.games+" 局 · "+t.wins+" 胜 · "+Career.time(t.ticks);}
    private static String standing(Career c,UUID id){
        int rank=c.rank(id);
        return c.stats(id).total.wins+" 分 · "+(rank==0?"暂无排名":"第 "+rank+" 名");
    }
    private static int window(List<Button> buttons,String page,int index,int count){
        int last=Math.max(0,(count-1)/10);
        index=Math.clamp(index,0,last);
        if(index>0)buttons.add(b("上一组",page+" "+(index-1),"arrow"));
        if(index<last)buttons.add(b("下一组",page+" "+(index+1),"arrow"));
        return index*10;
    }
    static View build(Platform platform,ServerPlayer p,Platform.Session s){
        UUID id=p.getUUID();Room r=platform.seats.get(id);
        String title;
        long deadline=0,started=0;
        List<Field> fields=new ArrayList<>();
        List<Button> buttons=new ArrayList<>();
        var exit=b("离开平台","exit","oak_door");
        switch(s.page){
            case "lobby"->{
                for(var tab:Lobby.tabs)if(!tab.action().equals("social")||r==null||r.game==null&&!r.building)buttons.add(tab);
                var packs=List.copyOf(platform.catalog.values());
                boolean scroll=Wire.enhanced(p);
                int count=scroll?Math.max(1,packs.size()):Lobby.GAMES_PER_PAGE;
                int pages=scroll?1:Lobby.pages(packs.size());
                s.offset=Math.clamp(s.offset,0,pages-1);
                title="SmallGame · 游戏大厅"+(pages>1?" "+(s.offset+1)+"/"+pages:"");
                if(packs.isEmpty())fields.add(f("empty","暂无可用游戏",p.permissions().hasPermission(Permissions.COMMANDS_ADMIN)?"放入 ZIP 后 /sg reload":"稍后刷新"));
                for(Pack pack:packs.subList(s.offset*count,Math.min(s.offset*count+count,packs.size()))){
                    int available=0,watchable=0,used=0,capacity=0;
                    for(int i=1;i<=4;i++){
                        Room existing=platform.rooms.get(pack.id()+":"+i);
                        capacity+=existing==null?pack.max():existing.maximum();
                        if(existing!=null)used+=existing.members.size();
                        if(platform.reason(pack,i,p.getUUID()).isEmpty()){
                            if(existing!=null&&existing.liveMatch())watchable++;else available++;
                        }
                    }
                    fields.add(new Field("game_"+pack.id(),pack.name(),pack.mode()+" · "+used+"/"+capacity+" · "+available+" 间可加入"+(watchable>0?" · "+watchable+" 间可观战":""),pack.icon()));
                    buttons.add(new Button("查看 "+pack.name(),"detail "+pack.id(),pack.icon()));
                }
                if(pages>1)buttons.add(b("下一页","page "+((s.offset+1)%pages),"arrow"));
                if(r!=null)buttons.add(currentRoom(r));
                if(scroll)buttons.add(b("返回主城","lobby","compass"));
                if(r==null)buttons.add(exit);
            }
            case "social","people","contact"->{
                if(r!=null&&(r.game!=null||r.building))return null;
                title=SocialPanel.build(platform,id,s,fields,buttons);
            }
            case "profile"->{
                title="个人信息";
                fields.add(new Field("player","玩家",p.getName().getString(),"minecraft:player_head"));
                fields.add(new Field("client","界面",Wire.enhanced(p)?"增强客户端":"原版菜单","minecraft:painting"));
                fields.add(new Field("seat","当前位置",r==null?"游戏大厅":r.pack.name()+" · "+r.slot+" 号房","minecraft:compass"));
                if(r!=null)fields.add(new Field("mode","当前模式",r.modeLabel(),"minecraft:repeater"));
                var stats=platform.career.stats(id);
                fields.add(f("total","累计参赛",summary(stats.total)+" · 提前退出 "+stats.total.exits+" 次"));
                fields.add(f("rank","大厅积分",standing(platform.career,id)));
                var games=new ArrayList<>(stats.games.values());
                int start=window(buttons,"profile",s.profilePage,games.size());
                for(int n=start;n<Math.min(start+10,games.size());n++){
                    var t=games.get(n);
                    fields.add(f("game"+n,t.title,summary(t)));
                }
            }
            case "points"->{
                title="大厅积分榜";
                var career=platform.career;
                fields.add(new Field("total","我的积分",standing(career,id),"minecraft:gold_ingot"));
                fields.add(f("scope","积分规则","每次胜利 +1，积分相同并列"));
                var board=career.ranking();
                int start=window(buttons,"points",s.pointsPage,board.size());
                for(int n=start;n<Math.min(start+10,board.size());n++){
                    var who=board.get(n);
                    var stats=career.stats(who);
                    fields.add(new Field("rank"+n,"第 "+career.rank(who)+" 名 · "+stats.name,stats.total.wins+" 分","minecraft:player_head"));
                }
            }
            case "history"->{
                title="历史战绩";
                var recent=platform.career.stats(id).recent;
                int start=window(buttons,"history",s.historyPage,recent.size());
                if(recent.isEmpty())fields.add(f("empty","暂无战绩","参加比赛后可在此查看"));
                for(int n=start;n<Math.min(start+10,recent.size());n++){
                    var h=recent.get(n);
                    String date=java.time.Instant.ofEpochMilli(h.date()).atZone(java.time.ZoneId.systemDefault()).format(DATE);
                    fields.add(new Field("match"+n,h.title()+" · "+h.result(),
                        h.room()+" 号房 · "+h.mode()+" · "+Career.time(h.ticks())+" · "+date+" · "+h.detail(),"minecraft:written_book"));
                }
            }
            case "occupied"->{
                var rooms=Lobby.occupied(platform.rooms.values());
                boolean list=Wire.enhanced(p);
                int last=list?Lobby.lastWindow(rooms.size()):Math.max(0,(rooms.size()-1)/4);
                int page=s.occupiedOffset=Math.clamp(s.occupiedOffset,0,last);
                int start=page*(list?Lobby.STEP:4);
                title=list?"有人的房间":"有人的房间 "+(page+1)+"/"+(last+1);
                if(list&&last>0){
                    fields.add(f("window",Integer.toString(start),Integer.toString(rooms.size())));
                    for(int n=0;n<=last;n++)buttons.add(b("加载房间","occupied "+n,"clock"));
                }
                if(rooms.isEmpty())fields.add(f("empty","暂无在线房间","有人进入后自动更新"));
                for(Room other:rooms.subList(start,Math.min(start+(list?Lobby.WINDOW:4),rooms.size()))){
                    Pack current=platform.catalog.get(other.pack.id());
                    String reason=current==null?"已停用":platform.reason(current,other.slot,p.getUUID());
                    if(list)Lobby.roomRow(fields,buttons,other.pack,other.slot,other,r,reason,true);
                    else Lobby.room(fields,buttons,other,r,reason);
                }
                if(!list&&page>0)buttons.add(b("上一组","occupied "+(page-1),"arrow"));
                if(!list&&page<last)buttons.add(b("下一组","occupied "+(page+1),"arrow"));
            }
            case "server"->{
                title="服务器信息";
                fields.add(new Field("online","在线玩家",platform.online()+" / "+platform.capacity(),"minecraft:player_head"));
                fields.add(new Field("games","可用游戏",platform.catalog.size()+" 款","minecraft:chest"));
                fields.add(new Field("occupied","有人的房间",Lobby.occupied(platform.rooms.values()).size()+" 间","minecraft:ender_eye"));
                fields.add(new Field("version","SmallGame",version(),"minecraft:nether_star"));
            }
            case "detail"->{
                Pack pack=platform.catalog.get(s.detail);if(pack==null)return null;
                title=pack.name()+" · 游戏大厅";
                boolean vanilla=!Wire.enhanced(p);
                fields.add(vanilla?new Field("rules",goal(pack),victory(pack),pack.icon()):new Field("rules","玩法",wording(pack.description()),pack.icon()));
                if(vanilla){
                    buttons.add(b("刷新房间","refresh","clock"));
                    fields.add(new Field("min","至少",pack.min()+" 人","minecraft:player_head"));
                    fields.add(new Field("max","上限",pack.max()+" 人","minecraft:armor_stand"));
                    fields.add(new Field("ready","开局要求","全员在线并准备","minecraft:emerald"));
                    fields.add(new Field("countdown","开局倒计时",Arenas.PREPARE/20+" 秒","minecraft:clock"));
                }else fields.add(f("players","开局条件",pack.min()+"–"+pack.max()+" 人，全员准备"));
                for(int i=1;i<=4;i++){
                    String key=pack.id()+":"+i;
                    Room other=platform.rooms.get(key);
                    String reason=platform.reason(pack,i,p.getUUID());
                    if(vanilla){
                        roomTile(fields,buttons,pack,i,r,other,reason);
                        continue;
                    }
                    Lobby.roomRow(fields,buttons,pack,i,other,r,reason,false);
                }
                buttons.add(hallButton(pack));
                if(r==null)buttons.add(b("返回主城","lobby","compass"));
            }
            case "vote"->{
                if(r==null||r.ballot==null||r.game!=null)return null;
                title=r.rolePlan.field()!=null?"请选择地图 · 无人投票则随机":"地图投票 · 可改票";
                for(var card:r.ballot.cards()){
                    fields.add(f("map_"+card.id(),card.title(),card.author()+" · "+card.description()));
                    buttons.add(b("选择 "+card.title(),"vote "+card.id(),"map"));
                }
                deadline=r.ballot.deadline;
            }
            case "room"->{
                if(r==null)return null;
                title=r.pack.name()+" · "+r.slot+" 号房";
                if(r.building){
                    fields.add(new Field("building","赛前准备","即将传送至出生点","minecraft:clock"));
                    fields.add(f("mode","当前模式",r.modeLabel()));
                    buttons.add(b("离开房间","leave","barrier"));
                    break;
                }
                preparation(r,id,fields,buttons,Wire.enhanced(p));deadline=r.countdown;
                if(r.rolePlan!=null){
                    var rules=fields.getFirst();
                    String probability=platform.roleHistory.estimate(r,id);
                    fields.set(0,new Field(rules.id(),rules.label(),rules.value()+"\n"+probability,rules.icon()));
                }
            }
            case "controls"->{
                if(r==null||r.game==null)return null;
                title="控制中心 · "+r.pack.name()+" "+r.slot+" 号房";
                fields.add(f("mode","模式",r.modeLabel()));
                if(r.spectators.containsKey(id)){
                    if(SpectatorView.switchable(r)){
                        buttons.add(b("上一位","view prev","arrow"));
                        buttons.add(b("下一位","view next","spectral_arrow"));
                        buttons.add(b("自由飞行","view free","feather"));
                    }
                    publicScores(r,fields);
                    buttons.add(b("继续观战","room","ender_pearl"));
                    buttons.add(b("结束观战","leave","barrier"));
                    deadline=r.game.deadline();
                    break;
                }
                itemHint(r,id,fields,platform.now,true);
                fields.addAll(r.game.fields(id));
                buttons.add(b("继续","room","ender_pearl"));
                buttons.add(b("离开房间","leave","barrier"));
                HolderDisplay.fields(r,id,platform.now,fields);
                deadline=r.game.deadline();if(r.game.alive(id))started=r.start;
            }
            case "hud"->{
                if(r==null){
                    Pack pack=platform.catalog.get(platform.arenas.hall(id));
                    return pack==null?null:hallSidebar(pack,platform.now);
                }
                if(r.building)return null;
                if(r.game==null)return Wire.enhanced(p)?readyCard(r,platform.now):readySidebar(r,platform.now);
                if(r.returnAt!=0&&s.report!=null){
                    title="本局结束 · "+s.report.result().label;
                    fields.add(f("rank","排名",s.report.place()));
                    fields.add(f("score","成绩",s.report.personal()));
                    fields.add(f("next","回准备区",Math.max(0,(r.returnAt-platform.now+19)/20)+" 秒 · 人数足够自动开局"));
                    fields.add(f("bar","快捷栏","1 面板 · 5 视角 · 9 退出"));
                    break;
                }
                if(r.spectators.containsKey(id)){
                    title=r.pack.name()+" · 观战";
                    scoreBoard(r,null,fields);
                    if(r.observerBar(id))fields.add(new Field("bar","快捷栏","1 面板 · 5 视角 · 9 退出","","left"));
                    deadline=r.game.deadline();
                    break;
                }
                title=r.game.title();
                scoreBoard(r,id,fields);
                int details=fields.size();
                for(var field:r.game.fields(id)){
                    if(field.id().equals("alive")||field.id().equals("time")||field.id().equals("rank"))continue;
                    if(field.id().equals("target")&&r.game.roles==null&&field.value().equals(r.pack.goal()))continue;
                    fields.add(field);
                }
                buttons.addAll(r.game.buttons());
                if(!r.modes.isEmpty()||r.practice||r.teams!=null)fields.add(f("sg_mode","模式",r.modeLabel()));
                if(r.teams!=null)fields.add(f("myteam","本队",r.teams.name(id)+" · 个人 "+r.game.rankingPoints(id)+" 分"));
                itemHint(r,id,fields,platform.now,Wire.enhanced(p));
                HolderDisplay.fields(r,id,platform.now,fields);
                deadline=r.game.deadline();if(r.game.alive(id))started=r.start;
                else fields.add(f("out","已淘汰",r.game.ownership()!=null&&r.game.ownership().expired(id)?"持有到期 · /sg leave 退出":"自由旁观 · /sg leave 退出"));
                for(int i=details;i<fields.size();i++){
                    var field=fields.get(i);
                    fields.set(i,new Field(field.id(),field.label(),field.value(),field.icon(),"left"));
                }
            }
            case "result"->{
                var report=s.report;
                if(report==null||platform.now>=report.expires())return null;
                title="详细战报 · "+report.result().label;
                fields.add(new Field("game","比赛",report.title(),"minecraft:written_book"));
                fields.add(new Field("result","本局结果",report.outcome(),"minecraft:gold_ingot"));
                fields.add(f("rank","排名",report.place()));
                fields.add(new Field("time","生存时间",report.survival(),"minecraft:clock"));
                fields.add(f("score","个人成绩",report.personal()));
                int index=0;
                for(String line:report.breakdown()){
                    fields.add(line.startsWith("物资·")?f("supply"+index,"物资",line.substring(3)):
                        f("stat"+index,"本局明细",line));
                    index++;
                }
                if(r!=null&&r.returnAt>platform.now){
                    buttons.add(b("返回游戏面板","directory","arrow"));
                    buttons.add(b("离开房间","leave","barrier"));
                    deadline=r.returnAt;
                }else{
                    buttons.add(b("游戏大厅","detail "+report.room().split(":")[0],"compass"));
                }
            }
            case "confirm"->{
                boolean switching=s.pending.startsWith("join ");
                title="确认切换房间";
                if(switching){
                    String[] target=s.pending.substring(5).split(":");
                    Pack pack=platform.catalog.get(target[0]);
                    fields.add(f("target","前往",pack==null?"玩法已停用":pack.name()+" · "+target[1]+" 号房"));
                }
                fields.add(f("warning","离开影响",r!=null&&r.guests.contains(id)?"将结束观战":r!=null&&r.building?"将中止全房准备":r!=null&&r.game!=null?"本局将按弃权处理":"将释放当前席位"));
                fields.add(f("cancelHint","关闭面板","取消并留在当前房间"));
                buttons.add(b("确认切换","confirm","lime_dye"));
                buttons.add(b("取消","cancel","red_dye"));deadline=s.expires;
            }
            default->{return null;}
        }
        if(!platform.career.healthy()&&Set.of("profile","history","points").contains(s.page))
            fields.add(f("warning","战绩存储异常","记录可能不完整，请联系管理员"));
        if(!s.page.equals("lobby")&&!s.page.equals("hud")&&!(s.page.equals("result")&&r!=null&&r.returnAt!=0))
            buttons.add(b("返回上一层","back","arrow"));
        if(r!=null&&Wire.enhanced(p)&&!s.page.equals("confirm")&&!r.building&&!r.finished&&deadline==0)
            deadline=r.game==null?r.countdown:r.game.alive(id)?r.game.deadline():0;
        return new View("",s.page,title,fields,buttons,platform.now,deadline,started);
    }
    static void scoreBoard(Room r,UUID viewer,List<Field> fields){
        long alive=r.members.keySet().stream().filter(id->!r.out(id)).count();
        fields.add(f("alive","存活人数",alive+" / "+r.members.size()));
        r.game.standings(r.members).append(fields,viewer);
    }
    static void publicScores(Room r,List<Field> fields){
        long alive=r.members.keySet().stream().filter(r.game::alive).count();
        fields.add(f("alive","存活",alive+" / "+r.members.size()));
        fields.add(f("watch","观战","/sg leave 退出"));
        if(r.game.roles==null)r.game.standings(r.members).append(fields,null);
    }
    static void preparation(Room r,UUID id,List<Field> fields,List<Button> buttons,boolean enhanced){
        if(enhanced){
            fields.addAll(parameters(r,false));
            String hint=r.selectedMode()==null?r.pack.description():r.selectedMode().description();
            fields.set(2,f("mode","模式",r.modeLabel()+"\n"+wording(hint)));
            if(id.equals(r.leader())){
                buttons.add(b("当前人数","limits "+r.minimum()+" "+r.maximum(),"paper"));
            }
            buttons.add(r.ready.contains(id)?b("取消准备","unready","orange_dye"):b("准备","ready","lime_dye"));
        }else{
            // The projected fifth slot owns the toggle. Keep menu actions stable across ready changes.
            fields.add(f("rules",goal(r),victory(r)));
            buttons.add(b("刷新房间","refresh","clock"));
            if(id.equals(r.leader())&&!r.fixedSeats())
                buttons.add(b("当前人数","limits "+r.minimum()+" "+r.maximum(),"paper"));
        }
        if(id.equals(r.leader())&&r.countdown==0&&!r.building&&r.game==null&&!r.finished){
            int nextCount=r.nextTeamCount();
            if(nextCount>=0)buttons.add(b("分队 · "+(r.teamCount==0?"关":r.teamCount+" 队")+" → "+(nextCount==0?"关":nextCount+" 队"),
                "host teams "+(nextCount==0?"off":nextCount),"blue_banner"));
            buttons.add(b(r.practice?"关闭练习 · 恢复战绩":"开启练习 · 不计战绩",
                "host practice "+(r.practice?"off":"on"),"target"));
        }
        var profile=r.nextProfile();
        if(profile!=null&&id.equals(r.leader()))
            buttons.add(b("目标 · "+r.profile().label()+" → "+profile.label(),"species "+profile.id(),"name_tag"));
        var next=r.nextMode();
        if(next!=null&&id.equals(r.leader())){
            String label="切换至 "+next.label();
            if(!enhanced)label="模式 · "+r.modeLabel()+" → "+label+"\n"+wording(r.selectedMode().description())
                +"\n下一项 · "+next.label()+"\n"+wording(next.description());
            buttons.add(b(label,"mode "+next.id(),"repeater"));
        }
        if(r.rolePlan==null&&id.equals(r.leader())){
            String target=r.pvp()?"off":"on";
            String title="PvP · "+r.pvpLabel();
            if(!enhanced)title+="\n点击"+(r.pvp()?"禁止":"允许")+"同房原版对战（致死淘汰）";
            buttons.add(b(title,"pvp "+target,r.pvp()?"diamond_sword":"iron_sword"));
        }
        r.members.forEach((u,n)->fields.add(new Field("p"+fields.size(),n,r.offline.containsKey(u)?"掉线":r.ready.contains(u)?"已准备":"等待中",r.ready.contains(u)?"minecraft:lime_dye":"minecraft:gray_dye")));
        buttons.add(b("离开房间","leave","barrier"));
    }
    private static void itemHint(Room r,UUID id,List<Field> fields,long now,boolean showClock){
        if(r.building||r.finished||r.offline.containsKey(id)||r.game.done()||!r.game.alive(id))return;
        long end=r.nextGrant(id);
        if(showClock&&end>0){
            fields.add(GrantClock.field(end,r.grantInterval(id)));
            String notice=r.grantNotice(id,now);
            if(!notice.isEmpty())fields.add(new Field("sg:notice","道具",notice,"","left"));
        }
        if(r.game.pickups!=null&&!r.item(id).isEmpty()){
            String kind=r.item(id);
            fields.add(new Field("sg_item",FieldPickups.label(kind),kind.equals("double_jump")?"空中按交换副手键":"按交换副手键",
                kind.equals("guard")?"minecraft:shield":kind.equals("impact")?"minecraft:snowball":"minecraft:feather","left"));
            return;
        }
        switch(r.item(id)){
            case "knockback_snowball"->fields.add(new Field("sg_item","雪球 ×1","1–8 格右键投掷","minecraft:snowball","left"));
            case "double_jump_feather"->fields.add(new Field("sg_item","羽毛 ×1","1–8 格空中右键二段跳","minecraft:feather","left"));
        }
    }
    static void roomTile(List<Field> fields,List<Button> buttons,Pack pack,int slot,Room current,Room other,String reason){
        Pack pinned=other==null?pack:other.pack;
        int count=other==null?0:other.members.size();
        boolean mine=current!=null&&current==other;
        String icon=mine?"minecraft:cyan_dye":reason.isEmpty()?"minecraft:lime_dye":"minecraft:gray_dye";
        boolean watch=other!=null&&other.liveMatch();
        String status=reason.isEmpty()?watch?"比赛中 · 可观战":other!=null&&other.countdown>0?"开局倒计时中":"可加入":reason;
        String label=slot+" 号房  "+count+"/"+(other==null?pinned.max():other.maximum())+" 人 · "+status;
        String lore="模式  "+(other==null?pinned.mode():other.modeLabel())+"\n版本  "+pinned.version()+"\n开局  "+(other==null?pinned.min():other.minimum())+"–"+(other==null?pinned.max():other.maximum())+" 人";
        if(other==null||other.game==null)lore+="\n准备  "+(other==null?0:other.ready.size())+"/"+count;
        if(mine||reason.isEmpty()){
            String prompt=mine?"返回房间":watch?"观战":current==null?"加入房间":"切换房间";
            lore+="\n§a点击"+prompt;
            // join on the current key returns to the seat without rejoining.
            buttons.add(new Button(prompt,"join "+pack.id()+":"+slot,icon));
        }
        fields.add(new Field("slot"+slot,label,lore,icon));
    }
}
