package io.github.jiaotianjian67.smallgame;

import java.util.UUID;
import java.nio.file.Files;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.GameType;
import net.minecraft.network.chat.Component;

/** Per connection, self-only mode override. No writes to ops.json or command permissions. */
final class SuperAccess {
    static final UUID OWNER=UUID.fromString("12df9149-d929-4231-a7f6-920f75e90ab1");
    static final UUID LOCAL=UUID.fromString("55797064-d505-389e-ad3f-92b1427247bf");
    private int clicks;
    private long last;
    private boolean enabled;
    private GameType selected,previous;

    static boolean owner(ServerPlayer p){
        if(p==null)return false;
        if(OWNER.equals(p.getUUID()))return true;
        if(!LOCAL.equals(p.getUUID())||!"jiao_tianjian".equals(p.getGameProfile().name()))return false;
        var server=p.level().getServer();
        return !server.usesAuthentication()&&server.getPort()==25585&&"127.0.0.1".equals(server.getLocalIp())
            &&"127.0.0.1".equals(p.getIpAddress())
            &&Files.isRegularFile(server.getServerDirectory().resolve("config/smallgame/local-owner.enabled"));
    }
    static boolean op(ServerPlayer p){
        return p.level().getServer().getPlayerList().getOps().get(new NameAndId(p.getGameProfile()))!=null;
    }
    boolean active(ServerPlayer p){return owner(p)||enabled&&op(p);}
    void resetClicks(){clicks=0;}
    boolean tap(boolean authorized,long millis){
        if(!authorized){clicks=0;return false;}
        if(millis-last>1500||millis<last)clicks=0;
        last=millis;
        if(++clicks<10)return false;
        clicks=0;return true;
    }
    void settings(ServerPlayer p){
        if(owner(p)||!tap(op(p),System.nanoTime()/1_000_000L))return;
        enabled=!enabled;
        if(!enabled)release(p);
        notice(p,enabled?"超级管理已开启 · /sg gm creative · /sg gm auto":"超级管理已关闭");
        SmallGame.LOG.info("Session super mode {}",enabled?"on":"off");
    }
    private static void notice(ServerPlayer p,String text){
        p.sendOverlayMessage(Component.literal("§6"+text));
        Platform.tell(p,text);
    }
    void remember(ServerPlayer p,GameType mode){
        if(!active(p))return;
        if(selected==null)previous=p.gameMode();
        selected=mode;
    }
    boolean pinned(ServerPlayer p){return selected!=null&&active(p);}
    void release(ServerPlayer p){
        var restore=previous;
        previous=selected=null;
        if(restore!=null&&p.gameMode()!=restore)p.setGameMode(restore);
    }
    void tick(ServerPlayer p){
        if(!enabled&&selected==null)return;
        if(!active(p)){enabled=false;release(p);return;}
        if(selected!=null&&p.gameMode()!=selected)p.setGameMode(selected);
    }
    void command(ServerPlayer p,String name){
        if(!active(p)){Platform.tell(p,"需要超级管理权限");return;}
        if(name.equals("auto")){release(p);notice(p,"已恢复自动游戏模式");return;}
        var mode=GameType.byName(name,null);
        if(mode==null){Platform.tell(p,"/sg gm survival | creative | adventure | spectator | auto");return;}
        remember(p,mode);
        p.setGameMode(mode);
        notice(p,"游戏模式 · "+mode.getName()+" · /sg gm auto 恢复自动");
    }
}
