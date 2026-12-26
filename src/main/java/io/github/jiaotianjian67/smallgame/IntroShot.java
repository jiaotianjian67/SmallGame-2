package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;

/** Personal, client-only display, below the already loaded preparation platform. */
final class IntroShot {
    enum Cut {
        APPROACH(120,"街区巡览"),HIDE(100,"寻找藏身之处"),BUILD(100,"创作准备"),GUESS(80,"轮流建造"),
        RISE(100,"云端对决"),CHASE(100,"锁定目标"),SNOW(100,"雪原俯冲"),PAINT(80,"占领色块"),
        COLOR(60,"辨认颜色"),DIVE(100,"瞄准落点"),PASS(80,"准备传递"),RAIN(80,"留意头顶"),RUN(80,"寻找路线");
        final int ticks;
        final String label;
        Cut(int ticks,String label){this.ticks=ticks;this.label=label;}
        static Cut of(Api.Pack pack){
            if(pack.ruleHas("pursuit"))return APPROACH;
            if(pack.ruleHas("search"))return HIDE;
            if(pack.ruleHas("guess"))return GUESS;
            if(pack.arenaHas("plots"))return BUILD;
            if(pack.arenaHas("pillars"))return RISE;
            if(pack.ruleHas("targets"))return CHASE;
            if(pack.arenaHas("cover"))return SNOW;
            if(pack.arenaHas("territory"))return PAINT;
            if(pack.arenaHas("materialStages"))return COLOR;
            if(pack.arenaHas("landing"))return DIVE;
            if(pack.arenaHas("innerMargin"))return PASS;
            if(pack.ruleHas("zones"))return RAIN;
            return RUN;
        }
        Vec3 offset(double t){
            double u=t*t*(3-2*t),s=Math.sin(Math.PI*u);
            double angle=switch(this){
                case HIDE->3.7*u;case RUN->4.8*u;case BUILD->2.3*u;case GUESS->1.6*u;
                case PASS->Math.sin(6.28*u);case CHASE->1.4*u;case PAINT->-2.8*u;default->0;
            };
            double radius=switch(this){
                case APPROACH->5*(1-u);case RAIN,RISE->1.5;case COLOR->2.5;case SNOW,DIVE->4*(1-u);default->4;
            };
            double y=switch(this){
                case DIVE->7-5*s;case SNOW->7-4*u;case RISE->2+5*u;
                case COLOR->5+s;case RAIN->3+2*s;case APPROACH->5-2*u;default->3+2*s;
            };
            return new Vec3(radius*Math.sin(angle),y,radius*Math.cos(angle));
        }
    }
    private final Set<String> seen=new HashSet<>();
    private Display.BlockDisplay anchor;
    private Vec3 origin,deck;
    private float lastYaw;
    // The camera stays below the underside. The server and skipped viewers keep the real floor.
    static Vec3 stage(Cut cut,double t){
        var d=cut.offset(t);
        double height=switch(cut){
            case DIVE->-4-36*Math.sin(Math.PI*t);
            case RISE->-15+11*t;
            case APPROACH->-4-7*t;
            case SNOW->-4-10*t;
            default->-11+d.y;
        };
        double scale=switch(cut){
            case RUN,SNOW,PAINT,RISE->4;case HIDE,APPROACH,GUESS,BUILD->1.35;
            case DIVE->2.5;default->2.4;
        };
        return new Vec3(d.x*scale,height,d.z*scale);
    }
    private UUID staged;
    private long readyAt;
    private Cut style;
    private StageDisplay accent;
    private int beat;
    private long start,end;
    private UUID match,warningMatch;
    private int warning;
    private boolean enabled=true;
    void enabled(ServerPlayer p,boolean on){enabled=on;if(!on)stop(p);}
    private final Set<Integer> hidden=new HashSet<>();
    private StageDisplay podium;
    private AwardShow lastShow;
    Vec3 awardSparks;
    boolean active(){return anchor!=null||podium!=null;}
    void unmask(ServerPlayer p){
        if(podium==null)return;
        if(p!=null&&!p.hasDisconnected())p.connection.send(new ClientboundSetCameraPacket(p));
        podium.clear(p);podium=null;awardSparks=null;
        if(p!=null&&!p.hasDisconnected()){
            p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE,p.gameMode().getId()));
            p.onUpdateAbilities();
            for(int id:hidden)if(p.level().getEntity(id) instanceof ServerPlayer target)appearance(p,target,false);
            p.inventoryMenu.sendAllDataToRemote();
        }
        hidden.clear();
    }
    boolean hidden(int entity){return active()&&hidden.contains(entity);}
    private static final List<net.minecraft.world.entity.EquipmentSlot> SLOTS=List.of(
        EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);
    private void appearance(ServerPlayer viewer,ServerPlayer target,boolean hide){
        var key=io.github.jiaotianjian67.smallgame.mixin.EntityFlags.smallgameFlags();
        viewer.connection.send(new ClientboundSetEntityDataPacket(target.getId(),List.of(
            net.minecraft.network.syncher.SynchedEntityData.DataValue.create(key,target.getEntityData().get(key)))));
        if(viewer==target)return;
        var gear=new ArrayList<com.mojang.datafixers.util.Pair<EquipmentSlot,net.minecraft.world.item.ItemStack>>(6);
        for(var slot:SLOTS)gear.add(com.mojang.datafixers.util.Pair.of(slot,hide?net.minecraft.world.item.ItemStack.EMPTY:target.getItemBySlot(slot).copy()));
        viewer.connection.send(new ClientboundSetEquipmentPacket(target.getId(),gear));
    }
    void mask(ServerPlayer viewer,ServerPlayer target){
        if(active()&&hidden.add(target.getId()))appearance(viewer,target,true);
    }
    private void hide(ServerPlayer p,Room room){
        // Only the HUD uses this hint. Keep PlayerInfo and the server game mode unchanged.
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE,
            net.minecraft.world.level.GameType.SPECTATOR.getId()));
        p.onUpdateAbilities();
        for(int i=0;i<9;i++)p.connection.send(new ClientboundSetPlayerInventoryPacket(i,net.minecraft.world.item.ItemStack.EMPTY));
        p.connection.send(new ClientboundSetPlayerInventoryPacket(40,net.minecraft.world.item.ItemStack.EMPTY));
        for(var id:room.members.keySet()){
            var target=SmallGame.live.player(id);
            if(target!=null&&target.level()==p.level())mask(p,target);
        }
    }
    private static boolean clear(ServerPlayer p,BlockPos pos){
        if(!p.level().hasChunkAt(pos))return false;
        var state=p.level().getBlockState(pos);
        return state.isAir()||state.is(net.minecraft.world.level.block.Blocks.BARRIER);
    }
    void stop(ServerPlayer p){
        unmask(p);
        if(anchor==null)return;
        var old=anchor;anchor=null;
        if(accent!=null){accent.clear(p);accent=null;}
        if(p.hasDisconnected()){hidden.clear();return;}
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
        if(p.level()==old.level()&&!p.isChangingDimension())
            p.connection.teleport(p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot());
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE,p.gameMode().getId()));
        p.onUpdateAbilities();
        for(int id:hidden)if(p.level().getEntity(id) instanceof ServerPlayer target)appearance(p,target,false);
        hidden.clear();
        p.inventoryMenu.sendAllDataToRemote();
        p.connection.send(new ClientboundRemoveEntitiesPacket(old.getId()));
    }
    void tick(ServerPlayer p,Room room,long now){
        var show=room==null||room.finished?null:room.awards;
        if(podium!=null&&(show==null||show!=lastShow||!show.showing(now)||p.getLastClientInput().shift()))unmask(p);
        if(show==null)lastShow=null;
        if(show!=null&&show.showing(now)&&!p.isChangingDimension()&&p.connection.hasClientLoaded()){
            if(lastShow!=show){
                stop(p);lastShow=show;
                podium=new StageDisplay();
                awardSparks=show.show(p,room,podium);
                if(awardSparks==null)unmask(p);
                else Platform.tell(p,"颁奖台 · Shift 返回原地旁观");
            }
            return;
        }
        if(room!=null&&!room.building&&room.returnAt==0&&room.game!=null&&!room.game.done()
                &&room.members.containsKey(p.getUUID())&&room.game.alive(p.getUUID())){
            long left=room.game.roundEnd()-now;
            if(!room.match.equals(warningMatch)){warningMatch=room.match;warning=0;}
            int step=left==600?1:left==200?2:0;
            if(step>warning&&now-room.start>100){
                warning=step;
                Platform.tell(p,step==1?"§e最后 30 秒 · "+Pages.headline(room):"§6最后 10 秒");
            }
        }
        if(!enabled||room==null||room.finished||room.countdown<=now||!room.members.containsKey(p.getUUID())
                ||!(room.skyWait&&room.copy!=null||room.building&&room.sceneReady&&room.copy==null
                ||room.game==null&&room.contest==null&&room.pack.arenaHas("plots"))){
            stop(p);return;
        }
        boolean skip=p.getLastClientInput().shift();
        if(anchor!=null&&(skip||!room.match.equals(match)||p.level()!=anchor.level()||end!=room.countdown
                ||origin.distanceToSqr(p.position())>64)){stop(p);return;}
        boolean begin=anchor==null;
        if(begin){
            if(room.countdown-now>120||seen.contains(room.pack.id()))return;
            if(room.copy!=null){
                if(!room.match.equals(staged)){staged=room.match;readyAt=now+5;}
                if(now<readyAt||p.isChangingDimension()||!p.connection.hasClientLoaded())return;
            }
            style=Cut.of(room.pack);beat=-1;
            if(room.countdown-now>style.ticks||room.countdown-now<30)return;
            seen.add(room.pack.id());
            if(skip)return;
            match=room.match;start=now;end=room.countdown;origin=p.position();
            var floor=SmallGame.live.arenas.introFloor(room.pack.id(),room.slot);
            deck=Vec3.atBottomCenterOf(floor);
            if(origin.distanceToSqr(deck)>196)return;
            anchor=EntityType.BLOCK_DISPLAY.create(p.level(),EntitySpawnReason.COMMAND);
            if(anchor==null)return;
            anchor.setPosRotInterpolationDuration(4);
        }
        if((now-start)%4!=0)return;
        double t=Math.min(1,(now-start+3.0)/(end-start));
        var delta=stage(style,t);
        var eye=deck.add(delta);
        var pos=BlockPos.containing(eye);
        if(room.copy!=null&&!clear(p,pos)){
            for(int i=1;i<=3;i++){
                var next=deck.add(delta.x*(1-i*.24),Math.min(-3,delta.y+2*i),delta.z*(1-i*.24));
                if(clear(p,BlockPos.containing(next))){eye=next;pos=BlockPos.containing(eye);delta=eye.subtract(deck);break;}
            }
        }
        if(!clear(p,pos)){
            if(begin)anchor=null;else stop(p);
            return;
        }
        float yaw=(float)Math.toDegrees(Math.atan2(delta.x,-delta.z));
        if(!begin)yaw=lastYaw+net.minecraft.util.Mth.wrapDegrees(yaw-lastYaw);
        lastYaw=yaw;
        float pitch=(float)Math.toDegrees(Math.atan2((style==Cut.DIVE?64:24)+delta.y,Math.max(.2,delta.horizontalDistance())));
        anchor.snapTo(eye.x,eye.y,eye.z,yaw,Math.clamp(pitch,20f,85f));
        if(begin){
            p.connection.send(new ClientboundAddEntityPacket(anchor.getId(),anchor.getUUID(),eye.x,eye.y,eye.z,
                anchor.getXRot(),anchor.getYRot(),anchor.getType(),0,Vec3.ZERO,yaw));
            var data=anchor.getEntityData().getNonDefaultValues();
            if(data!=null)p.connection.send(new ClientboundSetEntityDataPacket(anchor.getId(),data));
            p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
            hide(p,room);
            p.connection.send(new ClientboundSetCameraPacket(anchor));
            Platform.tell(p,style.label+" · Shift 跳过个人镜头");
        }else p.connection.send(ClientboundEntityPositionSyncPacket.of(anchor));
        int part=Math.min(2,(int)(t*3));
        if(beat!=part){
            beat=part;
            switch(style){
                case CHASE,BUILD,GUESS,RISE,COLOR,PAINT,RAIN,PASS->{
                    if(accent!=null)accent.clear(p);
                    accent=new StageDisplay();
                    accent.accent(p,style,eye.add(anchor.getLookAngle().scale(6)),part);
                }
                default->{}
            }
        }
        if((now-start)%20==0){
            var focus=eye.add(anchor.getLookAngle().scale(5));
            p.level().sendParticles(p,switch(style){
            case SNOW->ParticleTypes.SNOWFLAKE;case DIVE->ParticleTypes.SPLASH;case RUN,PASS->ParticleTypes.SMALL_FLAME;
            case PAINT,COLOR->ParticleTypes.WAX_ON;default->ParticleTypes.END_ROD;
        },false,false,focus.x,focus.y,focus.z,5,1.6,.35,1.6,.01);
        }
    }
}
