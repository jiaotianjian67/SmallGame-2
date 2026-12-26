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
        if(r.selectedMode()==null||!r.pack.arenaHas("landing"))return false;
        for(var entry:r.pack.data().getAsJsonObject("rules").getAsJsonArray("modes")){
            var mode=entry.getAsJsonObject();
            if(mode.get("id").getAsString().equals(r.selectedMode().id())){
                var options=mode.getAsJsonObject("landing");
                return options.has("capture")&&options.get("capture").getAsBoolean();
            }
        }
        return false;
    }
    static String goal(Room r){
        if(r.pack.arenaHas("pillars"))return "每 "+r.supplySeconds+" 秒一件 · 底部"+r.floor.label;
        return captureMode(r)?"落点中心抢格，满池可互抢":goal(r.pack);}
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
        if(pack.arenaHas("pillars"))return "单人坚持至绝杀结束，多人活到最后";
        if(pack.scoreWin())return "个人积分最高，并列同胜";
        if(pack.ruleHas("guess"))return "累计得分最高者获胜，同分依次比较首猜、猜中次数与用时";
        if(pack.arenaHas("plots"))return "按作品评审得分排名";
        if(pack.mapped()&&!pack.searchPool())return "杀手消灭守方获胜，守方需存活到时或消灭杀手";
        if(pack.ruleHas("search"))return "全找到则寻找方胜，否则躲藏方胜";
        if(pack.arenaHas("territory"))return "占领最多，并列同胜";
        if(pack.arenaHas("landing"))return "按模式比存活或积分";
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
        if(r.pack.arenaHas("pillars"))fields.add(f("interval","刷新秒",Integer.toString(r.supplySeconds)));
        if(sidebar)return fields;
        fields.add(f("rules","规则",r.events.status(r.pack)+" · "+goal(r)));
        fields.add(f("win","获胜条件",victory(r)));
        return fields;
    }
    static View readySidebar(Room r,long now){
        var fields=new ArrayList<>(hallSidebar(r.pack,now).fields());
        fields.add(new Field("sg:config","房间设置",r.events.status(r.pack)+" · "+r.modeLabel()+" · "+r.minimum()+"–"+r.maximum()+" 人 · PvP "+r.pvpLabel()
            +(r.teamCount>0?" · "+r.teamCount+" 队":"")+(r.practice?" · 练习":"")
            +(r.pack.arenaHas("pillars")?" · "+r.supplySeconds+" 秒 · 底部"+r.floor.label:""),"","left"));
        fields.add(1,f("room_rules","房间规则",fields.getLast().value()
            +" · 准备 "+r.preparation()/20+" 秒 · "+(r.audience&&r.late?"可观战":"禁止中途观战")));
        fields.set(0,f("sg_ready","位置",r.slot+" 号房准备区"));
        if(r.bufferUntil>now)fields.add(f("buffer","续局等候",(r.bufferUntil-now+19)/20+" 秒 · 请重新准备"));
        fields.set(3,f("win","获胜条件",victory(r)));
        if(r.ballot!=null&&r.game==null)fields.add(f("sg:voteclock","地图投票","打开面板可改票"));
        return new View("","hud",r.pack.name(),List.copyOf(fields),List.of(),now,r.waitingDeadline(now),0);
    }
    static View readyCard(Room r,long now){
        return readySidebar(r,now);
    }
    static Button hallButton(Pack pack){
        return b("进入大厅","hall "+pack.id(),"ender_pearl");
    }
    static View hubSidebar(String player,int games,long now){
        return new View("","hud","PWT 小游戏服",List.of(
            f("sg_hub","欢迎回来",player),f("season",HubSeason.current().title,HubSeason.current().greeting),
            f("games","可选游戏",games+" 款"),f("menu","游戏菜单","指南针或 /sg"),
            f("quick","想马上开玩？","点击一键快配")),List.of(),now,0,0);
    }
    static View hallSidebar(Pack pack,long now){
        var rules=wording(pack.description()).replaceAll("\\s+"," ").strip();
        if(rules.codePointCount(0,rules.length())>62){
            int cut=rules.offsetByCodePoints(0,62);
            int sentence=rules.lastIndexOf('。',cut-1);
            rules=sentence>=18?rules.substring(0,sentence+1):rules.substring(0,cut)+"…";
        }
        return new View("","hud",pack.name(),List.of(
            f("sg_hall","位置","游戏大厅"),f("goal","目标",fullGoal(pack)),
            f("win","获胜条件",victory(pack)),f("rules","规则",rules.isBlank()?fullGoal(pack):rules)),List.of(),now,0,0);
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
    static void playtime(Career.PlayerStats stats,int page,List<Field> fields,List<Button> buttons){
        var all=stats.total;
        fields.add(new Field("duration","累计参赛",Career.time(all.ticks),"minecraft:clock"));
        fields.add(f("average","场均时长",all.games==0?"—":Career.time(all.ticks/all.games)));
        fields.add(f("played","计入场次",all.games+" 局"));
        var games=new ArrayList<>(stats.games.values());
        games.sort(Comparator.comparingLong((Career.Totals t)->t.ticks).reversed());
        int start=window(buttons,"playtime",page,games.size());
        for(int i=start;i<Math.min(games.size(),start+10);i++){
            var t=games.get(i);
            String share=all.ticks==0?"—":String.format(Locale.ROOT,"%.1f%%",100.0*t.ticks/all.ticks);
            String avg=t.games==0?"—":Career.time(t.ticks/t.games);
            fields.add(f("spent"+i,t.title,Career.time(t.ticks)+" · "+share+" · "+t.games+" 局 · 场均 "+avg));
        }
        fields.add(f("scope","统计范围","已记录对局中的在线存活时间，不含等待、旁观和练习"));
    }
    private static void profileSection(String part,Platform platform,UUID id,Platform.Session s,List<Field> fields,List<Button> buttons){
        switch(part){
            case "points"->{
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
            case "playtime"->playtime(platform.career.stats(id),s.playtimePage,fields,buttons);
            default->throw new IllegalArgumentException();
        }
    }
    // 只影响入口展示，不改变匹配和玩法规则。
    private static final List<String> FEATURED=List.of("密室杀手","建筑大师","疯狂抓捕","方块躲猫猫");
    static void popular(List<Pack> packs,Map<String,Career.Totals> played){
        packs.removeIf(pack->!played.containsKey(pack.id())&&!FEATURED.contains(pack.name()));
        packs.sort(Comparator.comparingLong((Pack pack)->played.containsKey(pack.id())?played.get(pack.id()).games:0).reversed()
            .thenComparingInt(pack->FEATURED.contains(pack.name())?FEATURED.indexOf(pack.name()):FEATURED.size()));
        if(packs.size()>5)packs.subList(5,packs.size()).clear();
    }
    static View build(Platform platform,ServerPlayer p,Platform.Session s){
        UUID id=p.getUUID();Room r=platform.seats.get(id);
        String title;
        long deadline=0,started=0;
        List<Field> fields=new ArrayList<>();
        List<Button> buttons=new ArrayList<>();

        switch(s.page){
            case "lobby"->{
                for(var tab:Lobby.tabs)if(!tab.action().equals("social")||r==null||r.game==null&&!r.building)buttons.add(tab);
                var packs=new ArrayList<>(platform.catalog.values());
                var recent=platform.career.stats(id).recent.stream().map(Career.History::title).distinct().toList();

                if(s.filter.equals("recent")){
                    packs.removeIf(pack->!recent.contains(pack.name()));
                    packs.sort(Comparator.comparingInt(pack->recent.indexOf(pack.name())));
                }
                if(s.filter.equals("popular")){
                    popular(packs,platform.career.stats(id).games);
                }
                int n=0;
                if(!s.filter.equals("popular"))Lobby.pin(packs,s.stars,Pack::id);
                for(var filter:List.of("all","recent","popular")){
                    String label=List.of("全部","最近","热门").get(n++);
                    buttons.add(b((filter.equals(s.filter)?"◆ ":"")+label,"filter "+filter,"paper"));
                }
                if(r==null)buttons.add(b("一键快配","fast","lime_dye"));
                boolean scroll=Wire.enhanced(p);
                int count=scroll?Math.max(1,packs.size()):Lobby.GAMES_PER_PAGE;
                int pages=scroll?1:Lobby.pages(packs.size());
                s.offset=Math.clamp(s.offset,0,pages-1);
                title="SmallGame · 游戏中心"+(pages>1?" "+(s.offset+1)+"/"+pages:"");
                if(packs.isEmpty()&&!s.filter.equals("all"))fields.add(f("empty","暂无记录","从全部游戏中选择"));
                else if(packs.isEmpty())fields.add(f("empty","暂无可用游戏",p.permissions().hasPermission(Permissions.COMMANDS_ADMIN)?"放入 ZIP 后 /sg reload":"稍后刷新"));
                for(Pack pack:packs.subList(s.offset*count,Math.min(s.offset*count+count,packs.size()))){
                    int available=0,watchable=0,used=0,capacity=0;
                    for(int i=1;i<=4;i++){
                        Room existing=platform.rooms.get(pack.id()+":"+i);
                        capacity+=existing==null?pack.max():existing.maximum();
                        if(existing!=null)used+=existing.members.size();
                        if(platform.reason(pack,i,p.getUUID()).isEmpty()){
                            if(existing!=null&&existing.watchable())watchable++;else available++;
                        }
                    }
                    fields.add(new Field("game_"+pack.id(),(s.stars.contains(pack.id())?"★ ":"")+pack.name(),pack.mode()+" · "+used+"/"+capacity+" · "+available+" 间可加入"+(watchable>0?" · "+watchable+" 间可观战":""),pack.icon().equals("minecraft:bricks")&&pack.ruleHas("guess")?"minecraft:book":pack.icon()));
                    buttons.add(new Button("查看 "+pack.name(),"detail "+pack.id(),pack.icon()));
                }
                if(pages>1)buttons.add(b("下一页","page "+((s.offset+1)%pages),"arrow"));
                if(r!=null)buttons.add(currentRoom(r));

            }
            case "gates"->{
                if(r!=null||!platform.inHub(p)||!Routes.permitted(p.createCommandSourceStack(),"gate"))return null;
                title=platform.gates.panel(platform,s,fields,buttons);
            }
            case "social","people","contact"->{
                if(r!=null&&(r.game!=null||r.building))return null;
                title=SocialPanel.build(platform,id,s,fields,buttons);
            }
            case "profile"->{
                title="个人中心";
                boolean integrated=Wire.integrated(p);
                if(!integrated){
                    buttons.add(b("积分榜","points","gold_ingot"));
                    buttons.add(b("历史战绩","history","written_book"));
                    buttons.add(b("时长统计","playtime","clock"));
                }
                fields.add(new Field("player","玩家",p.getName().getString(),"minecraft:player_head"));
                fields.add(new Field("client","界面",Wire.enhanced(p)?"增强客户端":"原版菜单","minecraft:painting"));
                var hallPack=platform.catalog.get(platform.arenas.hall(id));
                String location=r!=null?r.pack.name()+" · "+r.slot+" 号房":hallPack!=null?hallPack.name()+" · 游戏大厅":
                    platform.arenas.hub.contains(p.level())?"主城":"平台外";
                fields.add(new Field("seat","当前位置",location,"minecraft:compass"));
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
                if(integrated){
                    for(var part:List.of("history","playtime","points")){
                        var group=new ArrayList<Field>();
                        profileSection(part,platform,id,s,group,buttons);
                        fields.add(f("section_"+part,switch(part){case "points"->"积分榜";case "history"->"历史战绩";default->"时长统计";},""));
                        for(var row:group)fields.add(new Field(part+"_"+row.id(),row.label(),row.value(),row.icon()));
                    }
                    buttons.replaceAll(btn->new Button(btn.label(),"inline "+btn.action(),btn.icon()));
                }
            }
            case "playtime"->{
                title="对局时长统计";
                playtime(platform.career.stats(id),s.playtimePage,fields,buttons);
            }
            case "points"->{
                title="大厅积分榜";
                profileSection("points",platform,id,s,fields,buttons);
            }
            case "history"->{
                title="历史战绩";
                profileSection("history",platform,id,s,fields,buttons);
            }
            case "occupied"->{
                var rooms=Lobby.occupied(platform.rooms.values());
                boolean list=Wire.enhanced(p);
                int last=list?Lobby.lastWindow(rooms.size()):Math.max(0,(rooms.size()-1)/4);
                int page=s.occupiedOffset=Math.clamp(s.occupiedOffset,0,last);
                int start=page*(list?Lobby.STEP:4);
                title=list?"房间中心":"房间中心 "+(page+1)+"/"+(last+1);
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
            case "settings"->{
                title="设置中心";
                if(SuperAccess.op(p)||SuperAccess.owner(p)){
                    buttons.add(b("设置","settings","repeater"));
                    if(s.access.active(p))fields.add(f("super_mode","超级管理","已开启 · /sg gm"));
                }
                fields.add(f("audio","个人提示音",s.quiet?"已关闭":"已开启"));
                fields.add(f("help","操作帮助","指南针打开面板 · /hub 回主城 · /sg leave 退出房间"));
                fields.add(f("scope","提示音与收藏","本次连接有效 · 关键预警保留"));
                boolean film=platform.social.allows(id,Social.Option.INTRO);
                fields.add(f("intro","开场镜头",film?"开启":"关闭"));
                buttons.add(b(film?"关闭开场镜头":"开启开场镜头","intro","spyglass"));
                buttons.add(b(s.quiet?"开启提示音":"关闭提示音","sound","note_block"));
                if(Wire.integrated(p)){
                    fields.add(f("online","在线玩家",platform.online()+" / "+platform.capacity()));
                    fields.add(f("games","可用游戏",platform.catalog.size()+" 款"));
                    fields.add(f("occupied","活跃房间",Lobby.occupied(platform.rooms.values()).size()+" 间"));
                    fields.add(f("version","核心版本",version()));
                    if(Wire.audio(p))for(var pack:platform.catalog.values())
                        fields.add(f("audio_"+pack.id(),pack.name(),""));
                }else buttons.add(b("服务器信息","server","nether_star"));
            }
            case "modes"->{
                var pack=platform.catalog.get(s.detail);if(pack==null||r!=null)return null;
                title=pack.name()+" · 选择模式";
                fields.add(f("goal","玩法目标",fullGoal(pack)));
                fields.add(f("win","获胜条件",victory(pack)));
                fields.add(f("how","快速开始","整队匹配，入房自动准备"));
                var modes=Room.modes(pack);
                if(modes.isEmpty())buttons.add(b("快速开始","match default","lime_dye"));
                for(var mode:modes)buttons.add(b(mode.label(),"match "+mode.id(),"lime_dye"));
                buttons.add(b("自定义选房","detail "+pack.id(),"oak_sign"));
            }
            case "queued"->{
                title="等待匹配";
                fields.add(f("wait","正在排队","暂时没有可用房间，每秒自动重试"));
                fields.add(f("choice","选择",s.queueLabel));
                buttons.add(b("取消匹配","dequeue","barrier"));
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
                title=pack.name()+" · 自定义选房";
                boolean vanilla=!Wire.enhanced(p);
                fields.add(vanilla?new Field("rules",goal(pack),victory(pack),pack.icon()):new Field("rules","玩法",wording(pack.description()),pack.icon()));
                if(vanilla){
                    buttons.add(b("刷新房间","refresh","clock"));
                    fields.add(new Field("min","至少",pack.min()+" 人","minecraft:player_head"));
                    fields.add(new Field("max","上限",pack.max()+" 人","minecraft:armor_stand"));
                    fields.add(new Field("ready","开局要求","全员在线并准备","minecraft:emerald"));
                    fields.add(new Field("countdown","开局流程",pack.mapped()?"选图后平台准备 5 秒":"公共房 7 秒 · 满员 3 秒","minecraft:clock"));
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
                if(r==null){
                    buttons.add(b("快速开始","modes "+pack.id(),"lime_dye"));

                }
                buttons.add(hallButton(pack));

            }
            case "vote"->{
                if(r==null||r.game!=null)return null;
                if(r.ballot==null){
                    title="选择地图 · 全员准备后可改票";
                    for(var e:r.selection(platform.arenas.scenes.playable(r.pack.id()))){
                        var card=e.card();boolean ok=e.accepts(Math.max(r.minimum(),r.members.size()));
                        String state=!ok?"人数不符":card.id().equals(r.preferences.get(id))?"已选择":"可预选";
                        fields.add(f("map_"+card.id(),card.title(),state+" · "+e.min()+"–"+e.max()+" 人"));
                        if(ok)buttons.add(b("选择 "+card.title(),"vote "+card.id(),"map"));
                    }
                    if(fields.isEmpty())return null;
                    title=fields.size()==1?"地图预览 · 准备后自动选择":"选择地图 · "+fields.size()+" 张 · 全员准备后可改票";
                    buttons.add(b("返回准备房间","room","compass"));
                    break;
                }
                title=r.rolePlan==null||r.rolePlan.field()!=null?"选择地图 · "+r.ballot.cards().size()+" 张 · 无票随机":"地图投票 · 可改票";
                for(var card:r.ballot.cards()){
                    fields.add(f("map_"+card.id(),card.title(),r.ballot.status(id,card.id())));
                    if(r.ballot.eligible(card.id()))buttons.add(b("选择 "+card.title(),"vote "+card.id(),"map"));
                }
                deadline=r.ballot.deadline;
            }
            case "events"->{
                if(!SpecialEvents.editable(r,id))return null;
                title="随机事件";
                r.events.panel(r.pack,s.eventPage,fields,buttons);
            }
            case "room"->{
                if(r==null)return null;
                title=r.pack.name()+" · "+r.slot+" 号房";
                deadline=r.waitingDeadline(platform.now);
                if(r.building){
                    fields.add(new Field("building","赛前准备","即将传送至出生点","minecraft:clock"));
                    fields.add(f("mode","当前模式",r.modeLabel()));
                    buttons.add(b("离开房间","leave","barrier"));
                    break;
                }
                preparation(r,id,fields,buttons,Wire.enhanced(p));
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
                    if(r.observerBar(id)&&r.liveMatch()&&r.freeCamera()){
                        buttons.add(b("切换玩家","view cycle","repeater"));
                        buttons.add(b("自由视角 / 返回跟拍","view toggle","ender_eye"));
                    }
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
                    if(pack!=null)return hallSidebar(pack,platform.now);
                    return platform.inHub(p)?hubSidebar(p.getScoreboardName(),platform.catalog.size(),platform.now):null;
                }
                if(r.building||r.game==null)return readySidebar(r,platform.now);
                if(r.returnAt!=0&&r.guests.contains(id)){
                    deadline=r.returnAt;
                    title="观战结算";
                    fields.add(f("winner","结果",r.awards.summary));
                    fields.add(f("next","返回大厅",Math.max(0,(r.returnAt-platform.now+19)/20)+" 秒"));
                    break;
                }
                if(r.returnAt!=0&&s.report!=null){
                    deadline=r.returnAt;
                    title="本局结束 · "+s.report.result().label;
                    fields.add(f("rank","排名",s.report.place()));
                    fields.add(f("score","成绩",s.report.personal()));
                    fields.add(f("next",r.series?"派对结算":"回准备区",Math.max(0,(r.returnAt-platform.now+19)/20)+(r.series?" 秒 · 自动结算":" 秒 · 续局需重新准备")));
                    fields.add(f("bar","快捷栏",r.freeCamera()?"1 面板 · 5 换人 · 7 自由 · 9 退出":"1 面板 · 5 视角 · 9 退出"));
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
                if(s.pending.startsWith("fast ")){
                    String key=s.pending.substring(5);
                    var pack=platform.catalog.get(key.split(":")[0]);
                    if(pack==null)return null;
                    var target=platform.rooms.get(key);
                    if(target==null)target=Room.publicRoom(pack,Lobby.targetSlot(key),"",platform.now);
                    title="一键快配 · 确认进入";
                    fields.add(f("target","游戏",pack.name()+" · "+target.slot+" 号房"));
                    fields.add(f("mode","模式",s.previewMode));
                    fields.add(f("size","当前人数",target.members.size()+"/"+target.maximum()+" · 本队 "+s.previewTeam.size()+" 人"));
                    fields.add(f("ready","进入后",(target.autoReady()?"自动准备":"手动准备")+" · "+target.minimum()+" 人起"));
                    buttons.add(b("确认进入","confirm","lime_dye"));
                    buttons.add(b("取消","cancel","red_dye"));deadline=s.expires;
                    break;
                }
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
        if(!platform.career.healthy()&&Set.of("profile","history","points","playtime").contains(s.page))
            fields.add(f("warning","战绩存储异常","记录可能不完整，请联系管理员"));
        if(!s.page.equals("events")&&!s.page.equals("queued")&&!s.page.equals("lobby")&&!s.page.equals("hud")&&!(s.page.equals("result")&&r!=null&&r.returnAt!=0))
            buttons.add(b("返回上一层","back","arrow"));
        if(r!=null&&!r.building&&r.returnAt==0&&r.game!=null&&r.game.releasing()&&s.page.equals("hud")){
            title="猎人放行";
            deadline=r.game.deadline();
        }else if(r!=null&&r.safeUntil>platform.now&&r.returnAt==0&&(s.page.equals("hud")||s.page.equals("controls"))){
            deadline=r.safeUntil;
            started=0;
        }
        if(r!=null&&Wire.enhanced(p)&&!s.page.equals("confirm")&&!r.building&&!r.finished&&deadline==0)
            deadline=r.game==null?r.waitingDeadline(platform.now):r.game.alive(id)?r.game.deadline():0;
        if(!s.page.equals("hud")&&!s.page.equals("events"))buttons.add(b("返回主城","lobby","compass"));
        return new View("",s.page,title,fields,buttons,platform.now,deadline,started);
    }
    static void scoreBoard(Room r,UUID viewer,List<Field> fields){
        long alive=r.members.keySet().stream().filter(id->!r.out(id)).count();
        fields.add(f("alive","存活人数",alive+" / "+r.members.size()));
        if(r.game.search!=null){
            var m=r.game.search;
            var hunters=new StringJoiner("、");
            for(int i=0;i<m.ids.size();i++){
                var seat=m.round.seats[i];
                if(seat.role==SearchRound.Role.SEEK||seat.role==SearchRound.Role.WAIT)
                    hunters.add(r.members.getOrDefault(m.ids.get(i),"离线"));
            }
            fields.add(f("hunters","捕捉者",hunters.toString()));
        }
        if(r.game.roles==null)r.game.standings(r.members).append(fields,viewer);
    }
    static void publicScores(Room r,List<Field> fields){
        long alive=r.members.keySet().stream().filter(r.game::alive).count();
        fields.add(f("alive","存活",alive+" / "+r.members.size()));
        fields.add(f("watch","观战","/sg leave 退出"));
        if(r.game.roles==null)r.game.standings(r.members).append(fields,null);
    }
    static void preparation(Room r,UUID id,List<Field> fields,List<Button> buttons,boolean enhanced){
        boolean host=!r.series&&id.equals(r.leader());
        if(enhanced){
            fields.addAll(parameters(r,false));
            String hint=r.selectedMode()==null?r.pack.description():r.selectedMode().description();
            fields.set(2,f("mode","模式",r.modeLabel()+"\n"+wording(hint)));
            if(host){
                buttons.add(b("当前人数","limits "+r.minimum()+" "+r.maximum(),"paper"));
            }
            if(!r.series)buttons.add(r.ready.contains(id)?b("取消准备","unready","orange_dye"):b("准备","ready","lime_dye"));
        }else{
            // The projected fifth slot owns the toggle. Keep menu actions stable across ready changes.
            fields.add(f("rules",goal(r),r.events.status(r.pack)+" · "+victory(r)));
            buttons.add(b("刷新房间","refresh","clock"));
            if(host&&!r.fixedSeats())
                buttons.add(b("当前人数","limits "+r.minimum()+" "+r.maximum(),"paper"));
        }
        if(SpecialEvents.editable(r,id))buttons.add(b("随机事件","eventmenu page 0","bell"));
        if(r.mapMenu())
            buttons.add(b(r.ballot==null?"预选地图":"切换地图","maps","map"));
        if(host&&r.countdown==0&&!r.building&&r.game==null&&!r.finished){
            if(r.pack.arenaHas("pillars")){
                buttons.add(b("底部 · "+r.floor.label+" → "+r.floor.next().label,"host floor "+r.floor.next().name().toLowerCase(Locale.ROOT),"glass"));
                buttons.add(b("物品 · "+r.supplySeconds+" 秒 −","host interval "+(r.supplySeconds==1?60:r.supplySeconds-1),"red_dye"));
                buttons.add(b("物品 · "+r.supplySeconds+" 秒 +","host interval "+(r.supplySeconds%60+1),"lime_dye"));
            }
            int nextCount=r.nextTeamCount();
            if(nextCount>=0)buttons.add(b("分队 · "+(r.teamCount==0?"关":r.teamCount+" 队")+" → "+(nextCount==0?"关":nextCount+" 队"),
                "host teams "+(nextCount==0?"off":nextCount),"blue_banner"));
            buttons.add(b(r.practice?"关闭练习 · 恢复战绩":"开启练习 · 不计战绩",
                "host practice "+(r.practice?"off":"on"),"target"));
        }
        var profile=r.nextProfile();
        if(profile!=null&&host)
            buttons.add(b("目标 · "+r.profile().label()+" → "+profile.label(),"species "+profile.id(),"name_tag"));
        var next=r.nextMode();
        if(next!=null&&host){
            String label="切换至 "+next.label();
            if(!enhanced)label="模式 · "+r.modeLabel()+" → "+label+"\n"+wording(r.selectedMode().description())
                +"\n下一项 · "+next.label()+"\n"+wording(next.description());
            buttons.add(b(label,"mode "+next.id(),"repeater"));
        }
        if(r.rolePlan==null&&host){
            String target=r.nextCombat();
            String title="PvP · "+r.pvpLabel();
            if(!enhanced)title+="\n点击切换至 "+target;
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
            fields.add(new Field("sg_item",FieldPickups.label(kind),kind.equals("double_jump")?"空中选第 8 格右键":"选第 8 格右键",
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
        boolean watch=other!=null&&other.watchable();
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
