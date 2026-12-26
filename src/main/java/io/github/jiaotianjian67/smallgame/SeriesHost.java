package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.level.ServerPlayer;
import static io.github.jiaotianjian67.smallgame.Social.require;
import static io.github.jiaotianjian67.smallgame.Platform.tell;

/** Server-thread orchestration. The ordinary room owns inventory, reconnection and career records. */
final class SeriesHost {
    private final Platform platform;
    private final Random random=new Random();
    private final Map<Integer,Party> rooms=new LinkedHashMap<>();
    private final Map<UUID,Party> joined=new HashMap<>();
    private final LinkedHashMap<UUID,String> lastResults=new LinkedHashMap<>();
    private int next;
    private static final class Party {
        final int number;
        final Series game;
        final SpecialEvents.Settings events=new SpecialEvents.Settings();
        final Map<UUID,String> names=new HashMap<>();
        final Map<UUID,Long> disconnected=new HashMap<>();
        final Map<String,Long> retry=new HashMap<>();
        boolean running;
        Room room;
        final Map<UUID,Integer> scores=new LinkedHashMap<>();
        long deadline,nextOffer,started;
        Party(int number,Series game){this.number=number;this.game=game;}
    }
    SeriesHost(Platform platform){this.platform=platform;}
    boolean eventMenu(ServerPlayer p,String[] args){
        var party=joined.get(p.getUUID());
        if(party==null)return false;
        var allowed=EnumSet.noneOf(SpecialEvents.Kind.class);
        for(String id:party.game.pool){
            var pack=platform.catalog.get(id);
            if(pack!=null)allowed.addAll(SpecialEvents.applicable(pack));
        }
        party.events.menu(p,args,allowed,p.getUUID().equals(party.game.host())&&party.room==null);
        return true;
    }
    boolean contains(UUID id){return joined.containsKey(id);}
    private void say(Party party,String message){
        for(var id:party.game.members()){
            var p=platform.player(id);
            if(p!=null)tell(p,"派对 #"+party.number+" · "+message);
        }
    }
    private static String total(Party party,int limit){
        var list=new StringJoiner("  ");
        var g=party.game;
        for(UUID id:g.standings().stream().limit(limit).toList())
            list.add("第"+g.rank(id)+"名 "+party.names.get(id)+" "+g.points(id)+"分");
        return list.toString();
    }
    private void finish(Party party){
        if(!rooms.remove(party.number,party))return;
        var g=party.game;
        String standings=total(party,32);
        say(party,"结算 "+g.completed()+"/"+g.rounds+" 局 · "+total(party,3));
        for(var id:g.members()){
            joined.remove(id,party);
            String detail="各局得分 "+g.history().stream().map(r->r.game()+" +"+r.points().getOrDefault(id,0)).toList();
            if(g.completed()>0){
                lastResults.putLast(id,standings+" · "+detail);
                if(lastResults.size()>128)lastResults.pollFirstEntry();
            }
            var p=platform.player(id);
            if(p==null)continue;
            String title=g.completed()==0?"本次未完成对局":g.rank(id)==1?"§6派对冠军":"§b派对第 "+g.rank(id)+" 名";
            RoleRuntime.title(p,title,"总积分 "+g.points(id)+" · 完成 "+g.completed()+" 局");
            if(g.completed()>0){
                AwardShow.sparks(p,null);
                tell(p,detail+" · /sg series results 查看总榜");
            }
        }
    }
    private void add(Party party,UUID captain,List<UUID> group){
        var g=party.game;
        int seats=g.members().size()+group.size()-(captain.equals(g.host())?1:0);
        require(seats<=32,"派对席位不足");
        for(var id:group){
            var p=platform.player(id);
            require(p!=null&&!p.hasDisconnected()&&!platform.seats.containsKey(id)&&!platform.arenas.hub.editing(p)
                &&!contains(id)&&(id.equals(g.host())||g.canJoin(id)),"请全队在线并退出其他房间。开局后请等局间补位，已退赛者不能重入");
        }
        for(var id:group){
            if(!id.equals(g.host()))g.join(id);
            joined.put(id,party);
            platform.cancelQueue(id);
            party.names.put(id,platform.player(id).getScoreboardName());
        }
        say(party,"当前 "+g.members().size()+"/32 人 · 房主 "+party.names.get(g.host())+" · /sg series 查看");
        if(party.running){
            party.nextOffer=platform.now;
            if(party.deadline>0)for(var id:group)choices(platform.player(id),party);
        }
    }
    void command(ServerPlayer p,String input){
        UUID id=p.getUUID();
        String[] args=input.trim().split("\\s+");
        String op=args.length<2?"status":args[1];
        Party party=joined.get(id);
        if(op.equals("results")){tell(p,lastResults.getOrDefault(id,"暂无派对记录"));return;}
        if(op.equals("list")||op.equals("status")&&party==null){
            tell(p,"/sg series create 3 vote [游戏ID,游戏ID] · 可选 3/5/10 局，vote 投票或 random 随机。不填游戏池则全部参加");
            tell(p,"/sg series join 房号 · /sg series start · /sg series vote 游戏ID · /sg series leave");
            for(var entry:rooms.values())tell(p,"#"+entry.number+" "+entry.names.get(entry.game.host())+" · "+entry.game.members().size()+"/32 · "+(entry.room==null?"可加入":"比赛中"));
            return;
        }
        if(op.equals("create")||op.equals("join")){
            require(party==null,"已在派对中");
            var team=platform.social;
            require(!team.grouped(id)||team.leader(id),"请由队长带队报名");
            boolean create=op.equals("create");
            if(create){
                require(rooms.size()<32&&args.length<=5,"最多 32 个派对房，游戏池用英文逗号分隔");
                String policy=args.length>=4?args[3]:"vote";
                require(policy.equals("vote")||policy.equals("random"),"请选择 vote 或 random");
                var pool=args.length==5?List.of(args[4].split(",",-1)):List.copyOf(platform.catalog.keySet());
                require(platform.catalog.keySet().containsAll(pool),"游戏池中有未知游戏，请输入游戏 ID");
                party=new Party(++next,new Series(id,args.length>=3?Integer.parseInt(args[2]):3,policy.equals("vote"),pool));
            }else{
                require(args.length==3,"/sg series join 房号");
                party=rooms.get(Integer.parseInt(args[2]));
                require(party!=null,"派对不存在");
            }
            add(party,id,team.roster(id));
            if(create){rooms.put(party.number,party);SpecialEvents.link(p);tell(p,"准备好后 /sg series start · 其他人用 /sg series join "+party.number);}
            return;
        }
        require(party!=null,"请先 /sg series 查看可加入的派对");
        var g=party.game;
        switch(op){
            case "start" -> {
                require(id.equals(g.host())&&!party.running,"仅房主可启动未开始的派对");
                require(g.members().size()>=2,"至少两人才能开始派对");
                party.running=true;
                say(party,"已开始 · "+g.rounds+" 局 · "+(g.vote?"投票":"随机"));
            }
            case "vote" -> {
                require(args.length==3&&platform.catalog.containsKey(args[2])&&party.deadline>platform.now&&g.vote(id,args[2]),"不在投票期或候选已失效");
                tell(p,"已投 "+platform.catalog.get(args[2]).name()+" · "+g.votes(args[2])+" 票");
            }
            case "leave" -> {
                if(party.room!=null&&platform.seats.get(id)==party.room)platform.leaveSeriesRoom(p,party.room);
                if(contains(id))depart(id);
                tell(p,"已退出派对");
            }
            case "status" -> {
                tell(p,"派对 #"+party.number+" · 房主 "+party.names.get(g.host())+" · "+g.completed()+"/"+g.rounds+" 局 · "+g.pool);
                tell(p,total(party,32));
                if(id.equals(g.host()))SpecialEvents.link(p);
                if(!g.choices().isEmpty())choices(p,party);
            }
            default -> tell(p,"使用 /sg series list 查看帮助");
        }
    }
    void depart(UUID id){
        var party=joined.remove(id);
        if(party==null)return;
        party.game.leave(id);
        party.disconnected.remove(id);
        if(party.game.done()){finish(party);return;}
        say(party,party.names.remove(id)+" 已退赛 · 房主 "+party.names.get(party.game.host()));
    }
    private void choices(ServerPlayer p,Party party){
        var menu=Component.literal(party.game.vote?"§e点击投票 ":"§e随机下一局 ");
        for(String id:party.game.choices()){
            var pack=platform.catalog.get(id);
            if(pack==null)continue;
            var button=Component.literal(" ["+pack.name()+(party.game.vote?" "+party.game.votes(id)+"票":"")+"] ").withColor(0x77eac6);
            if(party.game.vote)button.withStyle(style->style.withClickEvent(new ClickEvent.RunCommand("/sg series vote "+id)));
            menu.append(button);
        }
        p.sendSystemMessage(menu.append(Component.literal(" · "+Math.max(0,Math.ceilDiv(party.deadline-platform.now,20))+"秒")));
    }
    void tick(){
        if(rooms.isEmpty()||platform.now%10!=0)return;
        for(var party:List.copyOf(rooms.values())){
            try{advance(party);}
            catch(RuntimeException ex){
                SmallGame.LOG.error("派对调度失败 #"+party.number,ex);
                finish(party);
            }
        }
    }
    private Map<String,Integer> candidates(Party party){
        var result=new TreeMap<String,Integer>();
        int count=party.game.members().size();
        if(count<2||!party.disconnected.isEmpty())return result;
        for(var game:party.game.pool){
            var pack=platform.catalog.get(game);
            if(pack==null||pack.min()>count||pack.max()<count||party.retry.getOrDefault(game,0L)>platform.now)continue;
            for(int slot=1;slot<=4;slot++){
                if(platform.rooms.containsKey(game+":"+slot)||!platform.reason(pack,slot).isEmpty())continue;
                if(pack.mapped()){
                    var maps=platform.arenas.scenes.playable(game).copies().values();
                    boolean locked=maps.stream().anyMatch(MapLibrary.Copy::locked);
                    if(maps.stream().noneMatch(m->(!locked||m.locked())&&m.entry().accepts(count)))break;
                }
                if(party.game.members().stream().allMatch(id->platform.admitted(id,game)))result.put(game,slot);
                break;
            }
        }
        return result;
    }
    private void advance(Party party){
        var g=party.game;
        long now=platform.now;
        if(g.done()){finish(party);return;}
        if(party.room!=null){
            var r=party.room;
            if(platform.rooms.get(r.key)!=r){roundEnd(r,false);return;}
            if(r.game==null&&r.contest==null&&!r.building&&r.offline.isEmpty()){
                if(r.members.size()<r.minimum()||now-party.started>1800){
                    platform.finish(r,false);return;
                }
                if(r.countdown==0){r.ready.addAll(r.members.keySet());r.evaluate(now);}
            }
            return;
        }
        for(var id:List.copyOf(g.members())){
            if(platform.player(id)!=null){party.disconnected.remove(id);continue;}
            if(now>=party.disconnected.computeIfAbsent(id,k->now+300))depart(id);
        }
        if(!party.running||g.done()||now<party.nextOffer||now<party.deadline)return;
        var free=candidates(party);
        var old=g.choices();
        var list=g.offer(free.keySet(),now,random);
        if(list.isEmpty()){
            if(g.done()){finish(party);return;}
            if(party.deadline!=-1)say(party,"等待可用游戏、队员或空房，60 秒后按已完成局结算");
            party.deadline=-1;
            party.nextOffer=now+20;
            return;
        }
        if(party.deadline<=0||!old.equals(list)){
            party.deadline=now+(g.vote?300:160);
            for(var id:g.members()){
                var p=platform.player(id);
                if(p!=null)choices(p,party);
            }
            return;
        }
        var game=g.pick(random);
        var key=game+":"+free.get(game);
        try{
            party.room=platform.enterSeries(List.copyOf(g.members()),key);
            party.room.events.settings.copy(party.events);
            party.scores.clear();
            party.started=now;
            say(party,"第 "+(g.completed()+1)+"/"+g.rounds+" 局 · "+party.room.pack.name());
        }catch(IllegalStateException|IllegalArgumentException ex){
            g.abort();party.retry.put(game,now+1300);
            say(party,"开局条件变化，重新选择游戏");
        }
        party.deadline=0;
    }
    void capture(Room r,Map<UUID,MatchReport> receipts){
        for(var party:rooms.values())if(party.room==r){
            receipts.forEach((id,report)->party.scores.put(id,points(r,id,report.result())));
            return;
        }
    }
    static int points(Room r,UUID id,MatchReport.Result result){
        var g=r.game;
        if(g.roles!=null||g.search!=null||r.teams!=null||g.targets!=null&&g.targets.teams()||g.territory!=null&&g.territory.teams>0){
            return Series.outcome(result==MatchReport.Result.WIN,result==MatchReport.Result.DRAW);
        }
        return result==MatchReport.Result.DRAW?Series.outcome(false,true):Series.rankPoints(g.rank(id),g.participants());
    }
    void roundEnd(Room r,boolean success){
        if(!r.series)return;
        for(var party:List.copyOf(rooms.values()))if(party.room==r){
            var g=party.game;
            var scores=party.scores;
            if(success&&r.contest!=null)r.contest.seriesScores(scores);
            party.room=null;
            if(success&&g.settle(r.match,scores)){
                say(party,"第 "+g.completed()+" 局结算 · "+total(party,3));
                for(var id:g.members()){
                    var p=platform.player(id);
                    if(p!=null)tell(p,"本轮 +"+scores.getOrDefault(id,0)+" · 总分 "+g.points(id)+" · 第 "+g.rank(id)+" 名");
                }
            }else{
                g.abort();
                party.retry.put(r.pack.id(),platform.now+1300);
                say(party,"该局未完成，不计分，重新选择游戏");
            }
            party.nextOffer=platform.now+100;
            party.deadline=0;
            return;
        }
    }
}
