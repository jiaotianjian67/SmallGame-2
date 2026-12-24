package io.github.jiaotianjian67.smallgame;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;

/** A room stay spans the preparation, match and spectator phases. No position sampling. */
final class RoomActivity {
    private String key;
    private long last;
    private long warningUntil;
    boolean warning(long tick){return tick<warningUntil;}
    private int warned;
    private Input previous;
    void input(){last=System.nanoTime();warned=0;}
    void clear(){key=null;previous=null;warningUntil=0;}
    int update(String room,long now,boolean active){
        if(!room.equals(key)||active){key=room;last=now;warned=0;return 0;}
        long seconds=(now-last)/1_000_000_000L;
        int step=seconds>=300?5:seconds>=180?3:seconds>=60?1:0;
        if(step<=warned)return 0;
        warned=step;return step;
    }
    boolean tick(ServerPlayer p,Room room,long tick){
        if(room==null){clear();return false;}
        var input=p.getLastClientInput();
        boolean change=!input.equals(previous)||!input.equals(Input.EMPTY);
        previous=input;
        int step=update(room.key,System.nanoTime(),change);
        if(step==1||step==3)warningUntil=tick+70;
        if(step==1)RoleRuntime.title(p,"§e请不要挂机","§f已 1 分钟没有操作 · 移动或转动视角继续");
        if(step==3)RoleRuntime.title(p,"§c§l挂机警告","§c再无操作 2 分钟后将退房回主城");
        return step==5;
    }
}
