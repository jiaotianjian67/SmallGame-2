package io.github.jiaotianjian67.smallgame;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.*;
import java.util.concurrent.CompletableFuture;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import java.nio.file.*;
import java.util.*;
import static net.minecraft.commands.Commands.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Routes {
    record Route(String path,String help,boolean admin) {
        String usage(){return "/sg"+(path.isEmpty()?"":" "+path);}
    }
    static final List<Route> BASE=List.of(
        new Route("","增强端打开控制面板首页，原版打开当前场景面板",false),
        new Route("help","查看全部可用指令",false),
        new Route("host","房主查看设置及本房临时口令",false),
        new Route("host <operation...>","private、public、invite 玩家、transfer 玩家、kick 玩家、watch 或 late 加 on/off、countdown 秒、teams 2–4/off、practice on/off、start",false),
        new Route("unlock <access...>","房间ID:房号 临时口令，仅使用房主生成的数字",false),
        new Route("social","打开好友、邀请与组队面板",false),
        new Route("view","打开观战控制面板",false),
        new Route("view <camera>","next 下一位、prev 上一位、free 自由飞行",false),
        new Route("friend","查看好友与在线状态",false),
        new Route("friend <action...>","add、accept、reject、remove、invite 或 watch 后接玩家名",false),
        new Route("party","查看队伍成员与队长",false),
        new Route("party <action...>","create、leave、disband，invite、accept、reject、kick、transfer 后接玩家名，chat 后接消息",false),
        new Route("quick","优先加入有人的准备房，组队时由队长操作",false),
        new Route("quick <game>","按游戏 ID 快速匹配",false),
        new Route("random","按人数随机选游戏并整队匹配",false),
        new Route("help <topic>","按分类或数字页码查看",false),
        new Route("help <topic> <page>","分类内翻页，从 1 开始",false),
        new Route("profile","个人信息与分游戏统计",false),
        new Route("history","最近 100 局历史战绩",false),
        new Route("points","大厅总积分排名",false),
        new Route("lobby","返回主城（也可用 /hub），准备中直接退房，比赛中需确认",false),
        new Route("game <alias>","未入房时进入该游戏大厅并选房，已入房时查看详情",false),
        new Route("join <room>","加入房间，已开赛则观战，格式为 游戏ID:房号（1–4）",false),
        new Route("room","打开房间面板，准备区第 5 格切换准备、第 9 格离开",false),
        new Route("pvp <toggle>","首位在线成员在建场前设置同房原版对战，on 允许，off 禁止（默认）",false),
        new Route("species <profile>","房主切换目标外观，保留玩法与准备状态",false),
        new Route("mode <preset>","首位在线成员在建场前选择模式，保留准备状态和倒计时",false),
        new Route("limits <min> <max>","首位在线成员设置最低开局人数和上限，范围 1–128，不能挤出已占席位",false),
        new Route("ready","准备",false),
        new Route("unready","取消准备",false),
        new Route("leave","离房回该游戏大厅，参赛中需确认弃权",false),
        new Route("confirm","确认刚刚请求的退出",false),
        new Route("cancel","取消退出，返回房间",false),
        new Route("report","主动查看本次连接最近一局详细战报，5 分钟内有效",false),
        new Route("report <ticket> <choice>","使用聊天战报的专属链接，again 重玩、detail 详情、lobby 大厅",false),
        new Route("again","结算后申请再玩原房间",false),
        new Route("exit","离开平台并返回，局内需确认",false),
        new Route("gate","查看雪城入口",true),
        new Route("gate <entry...>","游戏ID npc|villager|snow|item|block|remove，积分榜用 top rank；distance 8–128，游戏ID skin 名称或UUID或- / pose stand|crouch|swim|glide|wave / hand auto|off",true),
        new Route("setspawn","将当前雪城位置和朝向设为全服主城出生点",true),
        new Route("spawninfo","查看全服主城出生点及生效状态",true),
        new Route("resetspawn","恢复全服默认冰面出生点",true),
        new Route("init","仅隔离服，检查并初始化预设场地",true),
        new Route("reload","重新读取游戏包并更新目录、帮助和补全",true),
        new Route("scene <args...>","投影 list / scan / info / preview / move / rotate / clip / align / map / border / apply / cancel / set / spawn / area / reset / remove",true),
        new Route("status","查看房间、玩家、耗时及网络统计",true),
        new Route("edit <id> set <path> <json...>","修改草稿，如 arena.layers 8，字符串须带双引号",true),
        new Route("edit <id> shape square <size>","草稿转方形，奇数边长 9–25，按各人数检查层数",true),
        new Route("edit <id> shape circle <radius>","草稿转圆形，半径 4–16，默认外扩 3、上限 20 层",true),
        new Route("edit <id> shape circle <radius> <margin>","转圆形并指定外扩 0–6",true),
        new Route("edit <id> shape circle <radius> <margin> <cap>","转圆形并指定外扩和上限 1–20 层，validate 后 save 生效",true),
        new Route("edit <id> validate","校验草稿",true),
        new Route("edit <id> save","保存草稿并重载",true),
        new Route("edit <id> reload","从磁盘重读",true),
        new Route("edit <id> discard","丢弃未保存的草稿",true)
    );
    static boolean admin(CommandSourceStack src){return src.permissions().hasPermission(Permissions.COMMANDS_ADMIN);}
    static void register(CommandDispatcher<CommandSourceStack> d){
        var vanilla=d.getRoot().getChild("help");
        var help=literal("help");
        var index=BASE.stream().filter(r->r.path.equals("help")).findFirst().orElseThrow();
        if(vanilla!=null&&vanilla.getCommand()!=null&&vanilla.getChild("vanilla")==null){
            var original=vanilla.getCommand();
            help.then(literal("vanilla").executes(original));
            help.executes(ctx->ctx.getSource().getPlayer()!=null&&SmallGame.live!=null&&SmallGame.live.lobbyHelp()
                ?run(ctx.getSource(),index,"help"):original.run(ctx));
        }
        help.then(literal("sg").executes(ctx->run(ctx.getSource(),index,"help"))
            .then(argument("topic",StringArgumentType.greedyString()).suggests((ctx,b)->SharedSuggestionProvider.suggest(CommandGuide.keys(admin(ctx.getSource())),b))
            .executes(ctx->run(ctx.getSource(),index,"help "+StringArgumentType.getString(ctx,"topic")))));
        d.register(help);
        for(Route r:BASE){
            if(r.path().equals("lobby"))d.register(literal("hub").executes(ctx->run(ctx.getSource(),r,r.path())));
            var root=literal("sg");
            ArgumentBuilder<CommandSourceStack,?> node=null;
            String[] words=r.path().isEmpty()?new String[0]:r.path().split(" ");
            for(int i=words.length-1;i>=0;i--){
                String w=words[i];
                ArgumentBuilder<CommandSourceStack,?> next;
                if(w.startsWith("<")){
                    String key=w.substring(1,w.length()-1);
                    var arg=argument(key,key.endsWith("...")?StringArgumentType.greedyString():StringArgumentType.word());
                    if(key.equals("room")) arg=argument(key,StringArgumentType.greedyString());
                    next=arg.suggests((ctx,b)->complete(ctx.getSource(),r,key,b));
                }else next=literal(w);
                if(i==0 && r.admin())next.requires(Routes::admin);
                if(node==null)next.executes(ctx->run(ctx.getSource(),r,ctx.getInput().substring(ctx.getNodes().getFirst().getRange().getEnd()).trim()));
                else next.then(node);
                node=next;
            }
            if(node==null)root.executes(ctx->run(ctx.getSource(),r,""));
            else root.then(node);
            d.register(root);
        }
    }
    private static CompletableFuture<Suggestions> complete(CommandSourceStack src,Route route,String key,SuggestionsBuilder b){
        if(route.admin&&!admin(src))return b.buildFuture();
        if(key.equals("topic"))return SharedSuggestionProvider.suggest(CommandGuide.keys(admin(src)),b);
        if(!key.endsWith("..."))return SharedSuggestionProvider.suggest(
            key.equals("preset")||key.equals("profile")?presets(src,key):SmallGame.suggestions(key),b);
        String[] words=b.getRemaining().split(" +",-1);
        var options=new LinkedHashSet<String>();
        if(words.length==1){
            if(key.equals("entry...")){options.addAll(SmallGame.suggestions("id"));options.add("top");options.add("distance");}
            else if(key.equals("access..."))options.addAll(SmallGame.suggestions("room"));
            else if(!key.equals("json...")){
                String root=route.path.split(" ")[0];
                for(var row:list(List.of(),admin(src)))if(row.path.startsWith(root+" "))options.add(row.path.split(" ")[1]);
            }
        }else if(key.equals("entry...")){
            if(words.length==2)options.addAll(switch(words[0]){
                case "top"->List.of("rank","remove");
                case "distance"->List.of("32","64","96","128");
                default->List.of("npc","villager","snow","item","block","remove","skin","pose","hand");
            });
            if(words.length==3)options.addAll(switch(words[1]){
                case "hand"->List.of("auto","off");
                case "skin"->List.of("-");
                case "pose"->List.of("stand","wave","crouch","swim","glide");
                default->List.of();
            });
        }else if(words.length==2&&!route.admin){
            switch(words[0]){
                case "teams"->options.addAll(List.of("off","2","3","4"));
                case "watch","practice","late"->{if(key.equals("operation..."))options.addAll(List.of("on","off"));else options.addAll(src.getOnlinePlayerNames());}
                case "add","accept","reject","remove","invite","transfer","kick"->options.addAll(src.getOnlinePlayerNames());
            }
        }
        return SharedSuggestionProvider.suggest(options,b.createOffset(b.getInput().length()-words[words.length-1].length()));
    }
    private static List<String> presets(CommandSourceStack src,String key){
        var player=src.getPlayer();
        var platform=SmallGame.live;
        if(player==null||platform==null)return List.of();
        var room=platform.seats.get(player.getUUID());
        if(room==null||room.building||room.game!=null||room.finished||!player.getUUID().equals(room.leader()))return List.of();
        if(key.equals("profile"))return room.profiles==null?List.of():List.copyOf(room.profiles.choices().keySet());
        return room.modes.stream().map(Room.Mode::id).toList();
    }
    private static int run(CommandSourceStack src,Route r,String input){
        if(r.admin()&&!admin(src))return 0;
        try{
            SmallGame.command(src,input);
            return 1;
        }catch(Exception ex){
            src.sendFailure(Component.literal("SmallGame · "+ex.getMessage()));
            return 0;
        }
    }
    static List<Route> list(Collection<Pack> packs,boolean admin){
        return CommandGuide.sections(packs,admin).values().stream().flatMap(List::stream).toList();
    }
    static String markdown(Collection<Pack> packs){
        var b=new StringBuilder("# SmallGame 指令树\n\n玩家用 `/help` 或 `/sg help` 查看分类。点击分类翻页，点击具体指令只填入聊天框。原版帮助用 `/help vanilla`。\n\n");
        b.append("快速开始：`/sg` 打开面板，`/sg quick` 匹配，`/sg ready` 准备，`/hub` 回主城。房号 1 至 4，例如 `/sg join tntrun:1`。\n");
        var groups=CommandGuide.sections(packs,true);
        for(boolean manager:new boolean[]{false,true}){
            b.append(manager?"\n## 管理员\n\n":"\n## 玩家\n\n");
            for(var g:groups.keySet())if(g.admin()==manager)b.append("[").append(g.title()).append("](#").append(g.key()).append(")  ");
            b.setLength(b.length()-2);
            b.append("\n");
            for(var g:groups.keySet())if(g.admin()==manager){
                b.append("\n<a id=\"").append(g.key()).append("\"></a>\n\n### ").append(g.title()).append(" · `/sg help ").append(g.key()).append("`\n\n");
                if(g.key().equals("scene"))b.append("导入流程：扫描 → 预览 → 调整 → 应用 → 绑定区域和出生点。大厅房号为 0，主城用 hub - 0。\n\n");
                if(g.key().equals("edit"))b.append("编辑流程：修改草稿 → validate → save。未保存时可用 discard 放弃本次修改。\n\n");
                b.append("| 指令 | 用途 |\n|---|---|\n");
                for(var row:groups.get(g))b.append("| `").append(row.usage()).append("` | ").append(row.help().replace("|","\\|").replace("\n"," ")).append(" |\n");
            }
        }
        return b.toString();
    }
    static void write(Path root,Collection<Pack> packs) throws java.io.IOException{
        Path tmp=Files.createTempFile(root,"help",".tmp");
        try{
            Files.writeString(tmp,markdown(packs));
            Files.move(tmp,root.resolve("指令树.md"),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
    }
}
