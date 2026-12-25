package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;

/** Present the same result to competitors and guests without moving either. */
final class AwardShow {
    private final long start;
    final boolean hasWinners;
    final String summary;
    private final String honor;
    AwardShow(Room room,Honors honors,long now){
        start=now;
        hasWinners=!honors.winners.isEmpty();
        summary=hasWinners?"冠军 · "+String.join("、",honors.winners.stream()
            .map(id->room.members.getOrDefault(id,"已离线")).toList()):"本局无获奖者";
        honor=String.join("   ",honors.lines);
    }
    void tick(Platform host,Room room,long now){
        long age=now-start;
        if(age!=100&&age!=180)return;
        for(UUID id:room.viewers()){
            var p=host.player(id);
            if(p==null||p.hasDisconnected())continue;
            if(age==100){
                if(!hasWinners)continue;
                RoleRuntime.title(p,"§6荣誉时刻",summary);
                if(!honor.isEmpty())Platform.tell(p,"§6"+honor);
                var fire=p.getEyePosition().add(p.getLookAngle().scale(4));
                p.level().sendParticles(p,ParticleTypes.FIREWORK,false,false,fire.x,fire.y,fire.z,22,1,.45,.25,.1);
            }else Platform.tell(p,room.guests.contains(id)?"观战即将结束 · 返回大厅":"即将返回准备厅 · 续局请重新准备 · 预留 15 秒调整 · 第 9 格退出");
        }
    }
}
