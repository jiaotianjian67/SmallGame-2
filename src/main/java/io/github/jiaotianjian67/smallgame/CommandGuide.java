package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Routes.Route;

/** One catalogue for chat, permission-aware browsing and the generated manual. */
final class CommandGuide {
    record Group(String key,String title,boolean admin,String roots){}
    static final List<Group> GROUPS=List.of(
        new Group("play","大厅与匹配",false,"help lobby game quick random exit"),
        new Group("games","游戏目录",false,""),
        new Group("room","入房与准备",false,"join unlock room ready unready leave confirm cancel"),
        new Group("host","房主设置",false,"host mode species limits pvp events"),
        new Group("social","好友与组队",false,"social friend party series"),
        new Group("watch","观战与战绩",false,"view report profile ranks arrows skill points history"),
        new Group("gate","NPC 与出生点",true,"gate setspawn spawninfo resetspawn"),
        new Group("scene","投影与地图",true,"scene map"),
        new Group("edit","游戏包编辑",true,"edit"),
        new Group("admin","服务器管理",true,"init status reload maintenance fairreload audit assets gm"));
    static List<String> keys(boolean admin){
        return GROUPS.stream().filter(g->admin||!g.admin).map(Group::key).toList();
    }
    static Map<Group,List<Route>> sections(Collection<Pack> packs,boolean admin){
        var result=new LinkedHashMap<Group,List<Route>>();
        for(var g:GROUPS)if(admin||!g.admin)result.put(g,new ArrayList<>());
        for(var route:Routes.BASE){
            if(route.admin()&&!admin)continue;
            String root=route.path().split(" ",2)[0];
            var group=root.isEmpty()?GROUPS.getFirst():GROUPS.stream()
                .filter(g->Arrays.asList(g.roots.split(" ")).contains(root)).findFirst().orElseThrow();
            var rows=result.get(group);
            if(!route.path().contains("...")||root.equals("edit")){rows.add(route);continue;}
            switch(root){
                case "map"->add(rows,true,"map list|投影与启用状态","map new <游戏ID> <地图ID> <投影>|新建独立编辑区",
                    "map go|传送至编辑区","map set <字段> <值>|名称、作者、说明和人数","map device <类型>|passage / lift / drink",
                    "map undo|撤销","map check|校验当前草稿","map enable|保存并启用","map drafts|我的草稿","map resume <地图ID>|继续编辑","map exit|自动保存并返回");
                case "unlock"->add(rows,false,"unlock <游戏ID:房号> <数字口令>|进入私房");
                case "events"->add(rows,false,"events <选项>|房主设置 off/normal/fun/chaos 或 all/none/reset，单项可在聊天中点击");
                case "host"->add(rows,false,
                    "host private|设为私房，生成新口令","host public|恢复公开",
                    "host invite <玩家>|邀请入房，60 秒有效","host transfer <玩家>|转交房主","host kick <玩家>|移出准备房",
                    "host watch <on/off>|允许观战","host late <on/off>|允许中途加入","host countdown <秒>|准备倒计时 5–60 秒",
                    "host floor <类型>|柱体底部 none/glass/bedrock/stone/trapdoor/vines","host teams <2/3/4/off>|自动分队或关闭","host practice <on/off>|练习局不计战绩","host start|满足人数时启动倒计时");
                case "friend"->add(rows,false,"friend add <玩家>|添加好友","friend accept <玩家>|同意申请","friend reject <玩家>|拒绝申请",
                    "friend remove <玩家>|解除好友","friend invite <玩家>|邀请好友入房","friend watch <玩家>|观战好友，遵循房间权限");
                case "series"->add(rows,false,
                    "series list|列出连续派对房",
                    "series create <局数> <vote/random> [游戏池]|创建 3、5 或 10 局派对，游戏 ID 用英文逗号分隔，默认全选",
                    "series join <房号>|个人或队长带队加入，局间补位从零分开始",
                    "series start|房主开始派对",
                    "series vote <游戏ID>|投票选择下一局，平票随机",
                    "series results|查看上次派对总榜和本人各局得分",
                    "series leave|退出本场派对，不可重入");
                case "party"->add(rows,false,"party create|创建队伍","party invite <玩家>|邀请队员","party accept <队长>|加入队伍",
                    "party reject <队长>|拒绝邀请","party transfer <队员>|转让队长","party kick <队员>|移除队员",
                    "party chat <消息>|队内聊天","party leave|离队","party disband|解散队伍");
                case "gate"->add(rows,true,"gate panel|主城现场管理、设置主题与本人预演","gate undo|撤销上次入口编辑",
                    "gate festival <参数> <值>|theme auto/off/christmas/newyear，time real/cycle/0–23999，zone 时区，event HH:mm，effects 0–2，preview christmas/newyear，reload 重载",
                    "gate <游戏ID> <name/slot/yaw> <值>|名称或 -、房号 0–4、朝向；0 打开详情","gate distance [8–128]|查看或修改显示距离，默认 64 格",
                    "gate <游戏ID> npc|站在雪城目标位置放置，右键查看详情","gate <游戏ID> skin <用户名/UUID/->|正版皮肤，- 恢复默认",
                    "gate <游戏ID> pose <动作>|stand 站立、wave 挥手、crouch 蹲下、swim 游泳、glide 滑翔",
                    "gate <游戏ID> hand <auto/off>|手持游戏图标或空手","gate <游戏ID>|查看外观",
                    "gate <游戏ID> <villager/snow/cat/fox/rabbit/chicken/board>|村民或雪人，右键查看详情","gate <游戏ID> <item/block>|物品或准星所指方块，右键查看详情",
                    "gate top rank|放置积分榜","gate <游戏ID/top> remove|移除入口或榜单");
                case "scene"->add(rows,true,"scene list|查看场景、进度和冲突","scene scan|扫描 templates 目录","scene info <名称>|查看投影或场景",
                    "scene preview <名称> <模板> here|在脚边预览","scene preview <名称> <模板> <锚点> <游戏ID> <房号> <dx> <dy> <dz>|锚点 arena、wait、hall、hub 或 world",
                    "scene move <名称> <dx> <dy> <dz>|平移预览","scene rotate <名称> <角度>|按 90 度旋转","scene show <名称>|显示预览",
                    "scene clip <名称> <x1> <y1> <z1> <x2> <y2> <z2>|裁剪预览","scene align <名称> <游戏ID> <房号> <x> <y> <z>|以局部坐标对齐赛场",
                    "scene apply <名称>|应用预览","scene cancel <名称>|取消预览",
                    "scene area <名称> <游戏ID> <房号> <x1> <y1> <z1> <x2> <y2> <z2>|绑定比赛区域",
                    "scene spawn <名称> <游戏ID> <房号> <序号> <x> <y> <z>|绑定出生地板，0 为等待区",
                    "scene map list|地图预检","scene map <地图ID> spawns|列出出生点","scene map <地图ID> spawn.001 here|在同图比赛副本脚下取点，下局生效","scene map <地图ID> <字段> <值>|配置局部点区，- 删除字段",
                    "scene border <名称> <游戏ID> <房号> <边长> <半径或形状> <层数> <层距> <外沿> [here]|预览自动包边",
                    "scene set <名称> <模板> <锚点> <游戏ID> <房号> <dx> <dy> <dz>|直接放置，建议先预览",
                    "scene reset <名称>|清除绑定，保留建筑","scene remove <名称>|移除场景，等待存盘");
                default->rows.add(route);
            }
        }
        var games=result.get(GROUPS.get(1));
        packs.stream().sorted(Comparator.comparing(Pack::id)).forEach(p->games.add(
            new Route("game "+p.alias(),p.name()+" · /sg join "+p.id()+":1（房号 1–4）",false)));
        return result;
    }
    private static void add(List<Route> rows,boolean admin,String... lines){
        for(var line:lines){
            int split=line.indexOf('|');
            rows.add(new Route(line.substring(0,split),line.substring(split+1),admin));
        }
    }
    private static Component link(String title,String command){
        return Component.literal(title).withStyle(s->s.withClickEvent(new ClickEvent.RunCommand(command)));
    }
    static void show(CommandSourceStack src,Collection<Pack> packs,String query){
        boolean admin=Routes.admin(src);
        var groups=sections(packs,admin);
        if(query.isBlank()){
            send(src,Component.literal("§bSmallGame  §f点击分类查看用法  §7/sg help <分类>"));
            for(boolean management:new boolean[]{false,true}){
                if(management&&!admin)continue;
                var row=Component.literal(management?"§6管理  ":"§a玩家  ");
                int n=0;
                for(var g:groups.keySet())if(g.admin==management){
                    row.append(link("§f["+g.title+"] ","/sg help "+g.key));
                    if(++n%3==0){send(src,row);row=Component.literal("      ");}
                }
                if(n%3!=0)send(src,row);
            }
            send(src,Component.literal("§7/sg 打开面板   /hub 回主城   /help vanilla 原版帮助"));
            return;
        }
        String[] args=query.split(" +",2);
        boolean numeric=args[0].matches("[0-9]+");
        var group=numeric?null:groups.keySet().stream().filter(g->g.key.equals(args[0])||g.title.equals(args[0])).findFirst()
            .orElseThrow(()->new IllegalArgumentException("分类不存在，请用 /sg help"));
        var rows=numeric?groups.values().stream().flatMap(List::stream).toList():groups.get(group);
        String text=numeric?query:args.length==1?"1":args[1];
        int last=Math.max(1,(rows.size()+6)/7);
        int page=text.matches("[0-9]{1,6}")?Integer.parseInt(text):0;
        if(page<1||page>last)throw new IllegalArgumentException("页码范围 1–"+last);
        String prefix="/sg help "+(numeric?"":group.key+" ");
        var header=Component.literal("§b"+(numeric?"全部指令":group.title)+"  §f"+page+"/"+last+"  ").append(link("§a[目录] ","/sg help"));
        if(page>1)header.append(link("§e[上一页] ",prefix+(page-1)));
        if(page<last)header.append(link("§e[下一页]",prefix+(page+1)));
        send(src,header);
        if(rows.isEmpty())send(src,Component.literal("§7暂无可用游戏"));
        rows.stream().skip((page-1)*7L).limit(7).forEach(r->{
            String fill=r.usage().split("[<\\[]",2)[0];
            send(src,Component.literal((r.admin()?"§6":"§a")+r.usage()+" §7"+r.help())
                .withStyle(s->s.withClickEvent(new ClickEvent.SuggestCommand(fill))));
        });
    }
    static void send(CommandSourceStack src,Component text){src.sendSuccess(()->text,false);}
}
