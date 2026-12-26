package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.core.particles.ParticleTypes;

/** Present the same result to competitors and guests without moving either. */
final class AwardShow {
    private final long start;
    final boolean hasWinners;
    final String summary;
    private final String honor;
    private final List<Map.Entry<UUID,Integer>> podium;
    private final String heading;
    private final List<String> highlights;
    AwardShow(Room room,Honors honors,long now){
        start=now;
        hasWinners=!honors.winners.isEmpty();
        summary=hasWinners?"冠军 · "+String.join("、",honors.winners.stream()
            .map(id->room.members.getOrDefault(id,"已离线")).toList()):"本局无获奖者";
        honor=String.join("   ",honors.lines);
        highlights=List.copyOf(honors.lines);
        if(honors.places.isEmpty())for(var id:honors.winners)honors.place(id,1);
        podium=honors.places.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(3).toList();
        heading=room.pack.name()+" · "+(hasWinners?honors.winners.size()>3?"获胜队伍 · "+honors.winners.size()+" 人":"荣誉时刻":
            room.members.size()==1?"个人挑战":"本局结束");
    }
    static void sparks(ServerPlayer p,Vec3 fire){
        if(fire==null)fire=p.getEyePosition().add(p.getLookAngle().scale(4));
        p.level().sendParticles(p,ParticleTypes.FIREWORK,false,false,fire.x,fire.y,fire.z,22,1,.45,.25,.1);
    }
    boolean showing(long now){return hasWinners&&now-start>=65&&now-start<205;}
    // The packet camera stays in the local chunk column. Real spectators never move.
    Vec3 show(ServerPlayer viewer,Room room,StageDisplay stage){
        var layout=SmallGame.live.arenas.scenes.awards;
        var eye=new Vec3(viewer.getX(),viewer.level().getMaxY()-10,viewer.getZ());
        var center=eye.add(0,-2.2,8);
        var camera=EntityType.BLOCK_DISPLAY.create(viewer.level(),EntitySpawnReason.COMMAND);
        if(camera==null)return null;
        stage.add(camera,eye);
        if(layout.boxes().isEmpty()){
            stage.block(viewer,Blocks.BLUE_CONCRETE,center.add(0,-.5,0),16,.5f,7);
            stage.block(viewer,Blocks.BLACK_CONCRETE,center.add(0,-.5,3.5),16,6,.3f);
            stage.block(viewer,Blocks.SEA_LANTERN,center.add(0,5.5,3.5),16,.2f,.5f);
        }else for(var b:layout.boxes())stage.block(viewer,b.state(),center.add(b.center()),b.width(),b.height(),b.depth());
        stage.sign(viewer,"§6"+heading,center.add(layout.screen()));
        var base=center.add(layout.podium());
        if(podium.isEmpty())stage.sign(viewer,room.members.size()==1?room.members.values().iterator().next():summary,base.add(0,1.8,0));
        for(int i=0;i<podium.size();i++){
            var entry=podium.get(i);int rank=entry.getValue();
            float height=rank==1?1.15f:rank==2?.75f:.4f;
            var at=base.add((i==0?0:i==1?1:-1)*layout.spacing(),0,0);
            stage.block(viewer,rank==1?Blocks.GOLD_BLOCK:rank==2?Blocks.IRON_BLOCK:Blocks.COPPER_BLOCK,at,1.8f,height,1.8f);
            stage.sign(viewer,"§e#"+rank+" §f"+room.members.getOrDefault(entry.getKey(),"已离场"),at.add(0,height+2.12,0));
            var player=SmallGame.live.player(entry.getKey());
            if(player==null)continue;
            var model=EntityType.MANNEQUIN.create(viewer.level(),EntitySpawnReason.COMMAND);
            if(model==null)continue;
            var head=new ItemStack(Items.PLAYER_HEAD);
            head.set(net.minecraft.core.component.DataComponents.PROFILE,ResolvableProfile.createResolved(player.getGameProfile()));
            model.applyComponentsFromItemStack(head);model.setYRot(180);
            stage.add(model,at.add(0,height,0));
        }
        for(int i=0;i<highlights.size();i++)
            stage.sign(viewer,highlights.get(i),center.add(i%2==0?-5.5:5.5,2.8-i/2*.75,2.5));
        stage.show(viewer);
        viewer.connection.send(new ClientboundSetCameraPacket(camera));
        return center.add(layout.sparks());
    }
    void tick(Platform host,Room room,long now){
        long age=now-start;
        if(age!=100&&age!=180)return;
        for(UUID id:room.viewers()){
            var p=host.player(id);
            if(p==null||p.hasDisconnected())continue;
            if(age==100){
                if(!hasWinners)continue;
                var fire=host.session(p).intro.awardSparks;
                if(fire==null)RoleRuntime.title(p,"§6荣誉时刻",summary);
                if(!honor.isEmpty())Platform.tell(p,"§6"+honor);
                sparks(p,fire);
            }else Platform.tell(p,room.guests.contains(id)?"观战即将结束 · 返回大厅":room.series?"即将返回大厅 · 派对自动结算 · /sg series 查看总榜":"即将返回准备厅 · 续局请重新准备 · 预留 15 秒调整 · 第 9 格退出");
        }
    }
}
