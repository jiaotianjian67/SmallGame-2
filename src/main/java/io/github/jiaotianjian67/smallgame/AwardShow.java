package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;

/** One immutable award decision and one shared packet scene per completed round. */
final class AwardShow {
    final StageDisplay stage=new StageDisplay();
    private final long start;
    final boolean hasWinners;
    private final String honor;
    private final Vec3 center;
    final AwardLayout layout;
    AwardShow(Platform host,Room room,Map<UUID,MatchReport> reports,Vec3 eye,long now){
        this(host,room,Honors.match(room,reports),eye,now);
    }
    AwardShow(Platform host,Room room,Honors honors,Vec3 eye,long now){
        start=now;layout=host.arenas.scenes.awards;
        center=eye.add(0,-2,6);
        var winners=honors.winners;
        hasWinners=!winners.isEmpty();
        honor=honors.lines.isEmpty()?"精彩对局":String.join("   ",honors.lines);
        if(!hasWinners)return;
        var viewer=room.members.keySet().stream().map(host::player).filter(Objects::nonNull).findFirst().orElse(null);
        if(viewer==null)return;
        // A shared, collisionless 51 x 51 stage. One scaled display per plane.
        if(layout.boxes().isEmpty()){
        stage.block(viewer,Blocks.BLUE_CONCRETE,center.add(0,-1.1,0),51,.45f,51);
        stage.block(viewer,Blocks.BLACK_CONCRETE,center.add(0,-.6,4),17,6,.35f);
        stage.block(viewer,Blocks.SEA_LANTERN,center.add(0,5.4,4),17,.18f,.5f);

        for(int side:new int[]{-1,1}){
            stage.block(viewer,Blocks.GOLD_BLOCK,center.add(side*4,-.5,1),.45f,4.8f,.45f);
            stage.block(viewer,Blocks.SEA_LANTERN,center.add(side*4,4.3,1),.8f,.5f,.8f);
        }
        }else for(var box:layout.boxes())stage.block(viewer,box.state(),center.add(box.center()),box.width(),box.height(),box.depth());
        stage.sign(viewer,room.pack.name()+"  ·  荣誉时刻",center.add(layout.screen()));
        var platform=center.add(layout.podium());
        for(int i=0;i<honors.lines.size();i++)
            stage.sign(viewer,honors.lines.get(i),center.add(i%2==0?-5.9:5.9,2.6-i/2*.85,2.5));
        stage.block(viewer,Blocks.SEA_LANTERN,platform.add(0,-.28,0),(float)(3+2*layout.spacing()),.25f,2);
        int count=Math.min(3,winners.size());
        for(int i=0;i<count;i++){
            var at=platform.add((i-(count-1)*.5)*layout.spacing(),0,0);
            stage.block(viewer,Blocks.GOLD_BLOCK,at,1.8f,.35f,1.8f);
            var winner=host.player(winners.get(i));
            if(winner==null||winner.hasDisconnected())continue;
            var model=EntityType.MANNEQUIN.create(viewer.level(),EntitySpawnReason.COMMAND);
            if(model==null)continue;
            var head=new ItemStack(Items.PLAYER_HEAD);
            head.set(net.minecraft.core.component.DataComponents.PROFILE,ResolvableProfile.createResolved(winner.getGameProfile()));
            model.applyComponentsFromItemStack(head);
            model.setYRot(180);
            stage.add(model,at.add(0,.35,0));
        }
        stage.sign(viewer,count==0?"本局结束":winners.size()>3?"获胜团队 · "+winners.size()+" 人":
            String.join(" · ",winners.stream().map(room.members::get).toList()),platform.add(0,2.6,0));
    }
    void tick(Platform host,Room room,long now){
        long age=now-start;
        if(age!=100&&age!=180)return;
        for(UUID id:room.members.keySet()){
            var p=host.player(id);
            if(p==null||p.hasDisconnected())continue;
            if(age==100){
                if(!hasWinners)continue;
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal("§6"+honor));
                var fire=center.add(layout.sparks());
                p.level().sendParticles(p,ParticleTypes.FIREWORK,false,false,fire.x,fire.y,fire.z,22,1,.45,.25,.1);
            }else Platform.tell(p,"即将返回准备厅 · 续局请重新准备 · 预留 15 秒调整 · 第 9 格退出");
        }
    }
}
