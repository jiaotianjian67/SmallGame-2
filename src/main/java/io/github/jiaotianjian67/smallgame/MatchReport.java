package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;

/** A single player's immutable receipt. Never retain a room, world or player here. */
record MatchReport(String ticket,long expires,String room,String title,String outcome,
                   String place,String survival,String personal,Result result,List<String> breakdown) {
    MatchReport {
        breakdown=List.copyOf(breakdown);
    }
    // An immutable, private receipt can survive a disconnect, never a restart or another match.
    static final class Inbox {
        private final LinkedHashMap<UUID,MatchReport> pending=new LinkedHashMap<>();
        void save(UUID id,MatchReport report,long now){
            if(report==null||report.expires<=now)return;
            pending.putLast(id,report);
            if(pending.size()>1024)pending.pollFirstEntry();
        }
        MatchReport take(UUID id,long now){
            var report=pending.remove(id);
            return report!=null&&report.expires>now?report:null;
        }
        void expire(long now){pending.values().removeIf(report->report.expires<=now);}
    }

    enum Result {
        SOLO("个人成绩",ChatFormatting.AQUA),WIN("胜利",ChatFormatting.GOLD),LOSS("失败",ChatFormatting.RED),DRAW("无人获胜",ChatFormatting.AQUA);
        final String label;
        final ChatFormatting color;
        Result(String label,ChatFormatting color){this.label=label;this.color=color;}
    }
    static MatchReport create(Room r,UUID id,long now){
        var base=individual(r,id,now);
        if(r.teams!=null){
            int side=r.teams.index(id);
            var board=r.game.standings(r.members).scores;
            int rank=board.rank(side);
            var detail=new ArrayList<>(base.breakdown);
            detail.add("个人 · "+base.personal);
            base=new MatchReport(base.ticket,base.expires,base.room,base.title,board.summary(),
                r.teams.name(id)+" · 第 "+rank+" 名",base.survival,
                "队伍 "+board.totals()[side]+" 分 · 个人 "+r.game.rankingPoints(id)+" 分",
                rank==1?Result.WIN:Result.LOSS,detail);
        }
        return r.practice?new MatchReport(base.ticket,base.expires,base.room,"练习 · "+base.title,
            "练习不计战绩 · "+base.outcome,base.place,base.survival,base.personal,base.result,base.breakdown):base;
    }
    private static MatchReport individual(Room r,UUID id,long now){
        var game=r.game;
        if(game.roles!=null){
            if(game.roles.outcome==RoleRound.Outcome.OPEN)
                return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                    "提前离场","退出",game.score(id)/20.0+" 秒","本局仍在进行",Result.LOSS,List.of());
            boolean win=game.roles.won(id);
            boolean draw=game.roles.outcome==RoleRound.Outcome.DRAW;
            String outcome=draw?"无人获胜":game.roles.outcome==RoleRound.Outcome.ATTACKERS?"杀手获胜":"守方获胜";
            var labels=Map.of(RoleRound.Role.ATTACKER,"杀手",RoleRound.Role.INVESTIGATOR,"侦探",RoleRound.Role.CIVILIAN,"平民");
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                outcome,draw?"平局":win?"胜利":"失败",game.score(id)/20.0+" 秒",labels.get(game.roles.role(id)),
                draw?Result.DRAW:win?Result.WIN:Result.LOSS,r.members.entrySet().stream()
                    .map(e->e.getValue()+" · "+labels.get(game.roles.role(e.getKey()))).toList());
        }
        if(game.search!=null){
            var s=game.search;
            var stats=s.round.stats(s.index(id));
            boolean win=game.champions.contains(id);
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                s.round.seekersWon?"寻找方胜利":"躲藏方胜利",win?"胜利":"失败",stats.survived()/20.0+" 秒",
                (s.round.scored?"捕捉分 "+game.rankingPoints(id)+" · ":"")+"发现 "+stats.found(),win?Result.WIN:Result.LOSS,List.of("误查 "+stats.misses(),"主动铃 "+stats.bells()));
        }
        if(game.territory!=null){
            var t=game.territory;
            boolean win=game.champions.contains(id);
            String outcome=game.champions.isEmpty()?"无人获胜":
                "冠军 · "+String.join("、",game.champions.stream().map(r.members::get).toList());
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                outcome,"第 "+game.rank(id)+" 名",game.score(id)/20.0+" 秒",
                "占领 "+t.points(id)+" 格",win?Result.WIN:Result.LOSS,
                List.of("贡献 "+t.contributions[t.seats.indexOf(id)]+" 次","占比 "+t.share(id)+" · 净领先 "+t.lead(id)));
        }
        if(game.landing!=null){
            var p=game.landing.player(id);
            var winners=game.champions;
            boolean solo=game.landing.seats.size()==1;
            String outcome=solo?"个人挑战":winners.isEmpty()?"无人获胜":
                (winners.size()==1?"冠军":"并列冠军")+" · "+String.join("、",winners.stream().map(r.members::get).toList());
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                outcome,solo?"个人挑战":"第 "+game.rank(id)+" 名",game.score(id)/20.0+" 秒",
                game.landing.round.capture?"持有 "+p.points+" 格 · 占领 "+p.hits+" 次":
                p.points+" 分 · 成功 "+p.hits+" 次 · 失败 "+p.failures+" 次",
                solo?Result.SOLO:winners.isEmpty()?Result.DRAW:winners.contains(id)?Result.WIN:Result.LOSS,
                List.of("最高连中 "+p.best+" · 免费重跳 "+p.retries));
        }
        if(game.targets!=null){
            var targets=game.targets;
            var winners=game.champions;
            String outcome=targets.seats.size()==1?"个人挑战":winners.isEmpty()?"无人获胜":
                    (winners.size()==1?"冠军":"并列冠军")+" · "+String.join("、",winners.stream().map(r.members::get).toList());
            String place=targets.seats.size()==1?"个人挑战":"第 "+game.rank(id)+" 名";
            int seat=targets.seats.indexOf(id);
            if(targets.teams()&&!winners.isEmpty())outcome=winners.size()==targets.seats.size()?"两队并列":"第 "+(targets.team(targets.seats.indexOf(winners.getFirst()))+1)+" 队获胜";
            String personal=(targets.teams()?"第 "+(targets.team(seat)+1)+" 队 "+targets.points(id)+" 分 · ":"")
                    +targets.personal[seat]+" 分 · 捕捉 "+targets.captures[seat]+" 次 · 贡献 "+targets.contributions[seat]+" 次";
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                    outcome,place,game.score(id)/20.0+" 秒",personal,
                    targets.seats.size()==1?Result.SOLO:winners.isEmpty()?Result.DRAW:winners.contains(id)?Result.WIN:Result.LOSS,targets.breakdown(seat));
        }
        if(game.scoreWin){
            boolean won=game.champions.contains(id);
            return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
                game.champions.isEmpty()?"无人获胜":"积分赛结束","第 "+game.rank(id)+" 名",game.score(id)/20.0+" 秒",
                game.kit.points(id)+" 分",game.champions.isEmpty()?Result.DRAW:won?Result.WIN:Result.LOSS,List.of());
        }
        UUID winner=game.winner();
        Result result=winner==null?(game.soloGoal()?Result.LOSS:Result.DRAW):winner.equals(id)?Result.WIN:Result.LOSS;
        long time=game.score(id);
        String place=winner==null?"不排名":"第 "+game.rank(id)+" 名";
        String personal=game.alive(id)?"存活至结束":result==Result.WIN?"胜局已锁定 · 挑战结束":"已淘汰";
        if(!game.reason(id).isEmpty())personal=game.reason(id);
        if(game.soloGoal()&&winner!=null)personal="限时挑战成功";
        if(game.ownership()!=null&&game.ownership().expired(id))personal="持有到期";
        return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
            winner==null?"无人获胜":"冠军 · "+r.members.getOrDefault(winner,r.lockedWinnerName),place,time/20.0+" 秒",personal,result,
            game.supply==null?List.of():supplies(game.supplyStats.getOrDefault(id,new int[11])));
    }
    static List<String> supplies(int[] n){
        if(n.length!=11||Arrays.stream(n).anyMatch(value->value<0))throw new IllegalArgumentException("物资战报计数无效");
        return List.of("物资·普通 "+n[0]+" 优秀 "+n[1]+" 稀有 "+n[2],
            "物资·史诗 "+n[3]+" 传说 "+n[4],
            "物资·搭建 "+n[5]+" 拆除 "+n[6]+" 使用 "+n[7],
            "物资·中央 "+n[8]+" 遗物 "+n[9]+" 救援 "+n[10]);
    }
    boolean valid(long now,String token){return now<expires&&ticket.equals(token);}
    String summary(){return place+" · 生存 "+survival;}
    String command(String action){return "/sg report "+ticket+" "+action;}
    private Component link(String label,String action,ChatFormatting color){
        return Component.literal("["+label+"]").withStyle(style->style.withColor(color).withUnderlined(true)
            .withClickEvent(new ClickEvent.RunCommand(command(action))));
    }
    static void eliminated(ServerPlayer p,Game game,UUID id){
        if(game.roles!=null){
            p.sendSystemMessage(Component.literal("你已倒下 · 阵营胜负将在本局结束后公布"));
            return;
        }
        if(game.teams!=null){
            p.sendSystemMessage(Component.literal(game.teams.name(id)+" · 个人已淘汰，队伍名次将在结束后结算"));
            return;
        }
        String summary="第 "+game.rank(id)+" 名 · 生存 "+game.score(id)/20.0+" 秒";
        showScene(p,Result.LOSS,!game.reason(id).isEmpty()?game.reason(id):game.ownership()!=null&&game.ownership().expired(id)?"持有到期":"已淘汰",summary,true);
        p.sendSystemMessage(Component.literal("个人结算 · "+summary+" · 第 5 格中继器切换视角").withStyle(ChatFormatting.YELLOW));
    }
    void scene(ServerPlayer p){
        showScene(p,result,result.label,!personal.equals("存活至结束")&&!personal.equals("已淘汰")?personal+" · "+summary():summary(),false);
    }
    private static void showScene(ServerPlayer p,Result result,String label,String summary,boolean out){
        var c=p.connection;
        c.send(new ClientboundSetTitlesAnimationPacket(3,out?20:39,out?7:14));
        c.send(new ClientboundSetSubtitleTextPacket(Component.literal(summary).withStyle(ChatFormatting.WHITE)));
        c.send(new ClientboundSetTitleTextPacket(Component.literal(label).withStyle(result.color,ChatFormatting.BOLD)));
        var tone=switch(result){
            case WIN->SoundEvents.NOTE_BLOCK_PLING;
            case LOSS->SoundEvents.NOTE_BLOCK_BASS;
            case DRAW,SOLO->SoundEvents.NOTE_BLOCK_CHIME;
        };
        c.send(new ClientboundSoundPacket(tone,SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),
            .85f,result==Result.WIN?1.5f:result==Result.LOSS?.7f:1f,p.getRandom().nextLong()));
        var particles=switch(result){
            case WIN->ParticleTypes.TOTEM_OF_UNDYING;
            case LOSS->ParticleTypes.SMOKE;
            case DRAW,SOLO->ParticleTypes.END_ROD;
        };
        var center=p.getEyePosition().add(p.getLookAngle().scale(1.7));
        c.send(new ClientboundLevelParticlesPacket(particles,true,true,center.x,center.y,center.z,.68f,.43f,.42f,.045f,out?8:32));
    }
    void sendChat(ServerPlayer p){
        p.sendSystemMessage(Component.literal("◆ "+title+"  ·  "+result.label).withStyle(result.color)
            .append(Component.literal(result==Result.DRAW?"":"  "+outcome).withStyle(ChatFormatting.WHITE)));
        p.sendSystemMessage(Component.literal("排名 "+place+"  ·  生存 "+survival+"  ·  个人成绩 "+personal));
        for(String line:breakdown)p.sendSystemMessage(Component.literal(line));
        p.sendSystemMessage(Component.empty().append(link("详细战报","detail",ChatFormatting.AQUA)).append("  ")
            .append(link("游戏大厅","lobby",ChatFormatting.YELLOW)));
    }
}
