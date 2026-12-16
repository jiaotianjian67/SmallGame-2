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
                   String place,String survival,String personal,Result result) {
    enum Result {
        WIN("胜利",ChatFormatting.GOLD),LOSS("失败",ChatFormatting.RED),DRAW("无人获胜",ChatFormatting.AQUA);
        final String label;
        final ChatFormatting color;
        Result(String label,ChatFormatting color){this.label=label;this.color=color;}
    }
    static MatchReport create(Room r,UUID id,long now){
        var game=r.game;
        UUID winner=game.winner();
        Result result=winner==null?(game.soloGoal()?Result.LOSS:Result.DRAW):winner.equals(id)?Result.WIN:Result.LOSS;
        long time=game.score(id);
        String place=winner==null?"不排名":"第 "+game.rank(id)+" 名";
        String personal=game.alive(id)?"存活至结束":result==Result.WIN?"胜局已锁定 · 挑战结束":"已淘汰";
        if(!game.reason(id).isEmpty())personal=game.reason(id);
        if(game.soloGoal()&&winner!=null)personal="限时挑战成功";
        if(game.ownership()!=null&&game.ownership().expired(id))personal="持有到期";
        return new MatchReport(UUID.randomUUID().toString(),now+6000,r.key,r.pack.name()+" · "+r.modeLabel(),
            winner==null?"无人获胜":"冠军 · "+r.members.getOrDefault(winner,r.lockedWinnerName),place,time/20.0+" 秒",personal,result);
    }
    boolean valid(long now,String token){return now<expires&&ticket.equals(token);}
    String summary(){return place+" · 生存 "+survival;}
    String command(String action){return "/sg report "+ticket+" "+action;}
    private Component link(String label,String action,ChatFormatting color){
        return Component.literal("["+label+"]").withStyle(style->style.withColor(color).withUnderlined(true)
            .withClickEvent(new ClickEvent.RunCommand(command(action))));
    }
    static void eliminated(ServerPlayer p,Game game,UUID id){
        String summary="第 "+game.rank(id)+" 名 · 生存 "+game.score(id)/20.0+" 秒";
        showScene(p,Result.LOSS,!game.reason(id).isEmpty()?game.reason(id):game.ownership()!=null&&game.ownership().expired(id)?"持有到期":"已淘汰",summary);
        p.sendSystemMessage(Component.literal("个人结算 · "+summary+" · 3 秒后可自由旁观").withStyle(ChatFormatting.YELLOW));
    }
    void scene(ServerPlayer p){
        showScene(p,result,result.label,!personal.equals("存活至结束")&&!personal.equals("已淘汰")?personal+" · "+summary():summary());
    }
    private static void showScene(ServerPlayer p,Result result,String label,String summary){
        var c=p.connection;
        c.send(new ClientboundSetTitlesAnimationPacket(3,39,14));
        c.send(new ClientboundSetSubtitleTextPacket(Component.literal(summary).withStyle(ChatFormatting.WHITE)));
        c.send(new ClientboundSetTitleTextPacket(Component.literal(label).withStyle(result.color,ChatFormatting.BOLD)));
        var tone=switch(result){
            case WIN->SoundEvents.NOTE_BLOCK_PLING;
            case LOSS->SoundEvents.NOTE_BLOCK_BASS;
            case DRAW->SoundEvents.NOTE_BLOCK_CHIME;
        };
        c.send(new ClientboundSoundPacket(tone,SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),
            .85f,result==Result.WIN?1.5f:result==Result.LOSS?.7f:1f,p.getRandom().nextLong()));
        var particles=switch(result){
            case WIN->ParticleTypes.TOTEM_OF_UNDYING;
            case LOSS->ParticleTypes.SMOKE;
            case DRAW->ParticleTypes.END_ROD;
        };
        var center=p.getEyePosition().add(p.getLookAngle().scale(1.7));
        c.send(new ClientboundLevelParticlesPacket(particles,true,true,center.x,center.y,center.z,.68f,.43f,.42f,.045f,32));
    }
    void sendChat(ServerPlayer p){
        p.sendSystemMessage(Component.literal("◆ "+title+"  ·  "+result.label).withStyle(result.color)
            .append(Component.literal(result==Result.DRAW?"":"  "+outcome).withStyle(ChatFormatting.WHITE)));
        p.sendSystemMessage(Component.literal("排名 "+place+"  ·  生存 "+survival+"  ·  个人成绩 "+personal));
        p.sendSystemMessage(Component.empty().append(link("再来一局","again",ChatFormatting.GREEN)).append("  ")
            .append(link("详细战报","detail",ChatFormatting.AQUA)).append("  ")
            .append(link("游戏大厅","lobby",ChatFormatting.YELLOW)));
    }
}
