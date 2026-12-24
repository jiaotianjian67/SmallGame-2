package io.github.jiaotianjian67.smallgame;

import java.util.Set;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** One viewer, one room. The empty display is sent only to the viewer and never added to a level. */
final class SpectatorView {
    static final int DURATION=60;
    static final int SETTLEMENT=12*20;

    record Shot(Vec3 eye,float yaw,float pitch){}
    private long release;
    private StageDisplay podium;
    private IntroShot mask;
    private boolean skip;
    private final Shot shot;
    private int camera;
    private net.minecraft.world.entity.Display.BlockDisplay railCamera;
    void awardPath(ServerPlayer p,AwardShow show,long age){
        if(railCamera==null||age%5!=0||show.layout.from().equals(show.layout.to())&&age!=0)return;
        double t=Math.clamp(age/95.0,0,1);
        var eye=shot.eye.add(show.layout.from().lerp(show.layout.to(),t*t*(3-2*t)));
        var at=shot.eye.add(0,-.75,6).add(show.layout.podium()).subtract(eye);
        float yaw=(float)Math.toDegrees(Math.atan2(-at.x,at.z));
        float pitch=(float)Math.toDegrees(Math.atan2(-at.y,Math.max(.01,at.horizontalDistance())));
        railCamera.snapTo(eye.x,eye.y,eye.z,yaw,pitch);
        p.connection.send(net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket.of(railCamera));
    }
    private java.util.UUID following,focus,remembered;
    private boolean free,aimed;
    long suppressAimThrough;
    void aim(ServerPlayer p,Room r){
        if(p.getLastClientInput().shift()||!r.liveMatch()||r.game.roles==null||locked()||aimed||following!=null||focus!=null||
            !(free||r.guests.contains(p.getUUID()))||p.level()!=r.matchLevel)return;
        var eye=p.getEyePosition();
        var end=eye.add(p.getViewVector(1).scale(32));
        var hit=r.matchLevel.clip(new net.minecraft.world.level.ClipContext(eye,end,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        double best=eye.distanceToSqr(hit.getLocation());
        java.util.UUID selected=null;
        for(var id:r.members.keySet())if(eligible(r,id)){
            var box=r.matchLevel.getPlayerByUUID(id).getBoundingBox().inflate(.08);
            var pt=box.clip(eye,end);
            if(pt.isPresent()&&eye.distanceToSqr(pt.get())<best){best=eye.distanceToSqr(pt.get());selected=id;}
        }
        if(selected==null)return;
        p.setCamera(p);focus=selected;aimed=true;autoFocus=false;free=false;track(p,r);
        p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("跟拍 · Shift 恢复自由视角"));
    }

    static <T> T resumeTarget(java.util.List<T> order,T previous,java.util.function.Predicate<T> eligible){
        if(previous!=null&&eligible.test(previous))return previous;
        int at=order.indexOf(previous);
        for(int n=1;n<=order.size();n++){
            T candidate=order.get((at+n)%order.size());
            if(eligible.test(candidate))return candidate;
        }
        return null;
    }
    void toggle(ServerPlayer p,Room r){
        Social.require(r.liveMatch()&&r.game.roles!=null&&r.observerBar(p.getUUID())&&!locked()&&p.level()==r.matchLevel,"当前不能切换自由视角");
        if(!free){
            aimed=false;remembered=focus;
            var feet=p.position();
            detach(p);focus=null;autoFocus=false;free=true;
            move(p,r,feet,p.getYRot(),p.getXRot());
            FollowRail.controls(p);
        }else{
            focus=resumeTarget(new java.util.ArrayList<>(r.members.keySet()),remembered,id->eligible(r,id));
            if(focus==null){p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("暂无可跟随的玩家"));return;}
            free=false;autoFocus=true;track(p,r);
        }
        p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(free?"自由观察 · 再次右键返回跟拍":"旁观 · "+r.members.get(focus)));
    }
    private int angle;
    private boolean autoFocus;
    private final FollowRail rail=new FollowRail();
    static <T> T nearest(Iterable<T> ids,Vec3 origin,java.util.function.Function<T,Vec3> position){
        T result=null;
        double best=Double.POSITIVE_INFINITY;
        for(T id:ids){
            var at=position.apply(id);
            if(at==null)continue;
            double distance=origin.distanceToSqr(at);
            if(distance<best){result=id;best=distance;}
        }
        return result;
    }
    private void reacquire(ServerPlayer p,Room r){
        rail.clear(p);
        focus=nearest(r.members.keySet(),p.position(),id->eligible(r,id)?r.matchLevel.getPlayerByUUID(id).position():null);
        if(focus!=null)track(p,r);
        else if(p.getEyePosition().distanceToSqr(shot.eye)>.01)move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
    }

    static <T> T nextFocus(java.util.List<T> targets,T current,boolean free){
        if(targets.isEmpty())return null;
        int next=current==null?0:targets.indexOf(current)+1;
        if(next==targets.size()&&free)return null;
        return targets.get(next%targets.size());
    }
    private static boolean eligible(Room r,java.util.UUID id){
        if(!MatchItems.present(r,id)||!(r.matchLevel.getPlayerByUUID(id) instanceof ServerPlayer q)
                ||q.hasDisconnected()||q.level()!=r.matchLevel)return false;
        if(r.game.roles!=null&&!r.game.roles.alive(id))return false;
        return r.search==null||r.search.round.seeking(r.search.match.index(id));
    }
    void rotate(ServerPlayer p,Room r){
        Social.require(r.observerBar(p.getUUID())&&p.level()==r.matchLevel,"当前不能切换视角");
        autoFocus=false;
        detach(p);
        if(p.getCamera()!=p)p.setCamera(p);
        if(r.returnAt!=0){
            angle=(angle+1)%4;
            move(p,r,p.position(),shot.yaw+angle*90,shot.pitch);
            return;
        }
        var targets=r.members.keySet().stream().filter(id->eligible(r,id)).toList();
        aimed=false;focus=nextFocus(targets,free?remembered:focus,r.search==null&&r.game.roles==null);
        free=false;remembered=null;
        if(focus==null){
            move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
        }else track(p,r);
        p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(focus==null?"自由旁观":"旁观 · "+r.members.get(focus)));
    }
    private void track(ServerPlayer p,Room r){
        var q=(ServerPlayer)r.matchLevel.getPlayerByUUID(focus);
        rail.follow(p,q);
    }

    static boolean switchable(Room r){
        return r.liveMatch()&&r.game.roles==null&&r.game.search==null;
    }

    static <T> T cycle(java.util.List<T> ids,T current,String direction){
        Social.require(direction.equals("next")||direction.equals("prev"),"使用 next、prev 或 free");
        Social.require(!ids.isEmpty(),"没有可跟随的玩家");
        int i=current==null?-1:ids.indexOf(current);
        if(i<0)i=direction.equals("next")?-1:0;
        return ids.get(Math.floorMod(i+(direction.equals("next")?1:-1),ids.size()));
    }

    void select(ServerPlayer p,Room r,String direction){
        Social.require(!locked()&&p.isSpectator()&&p.level()==r.matchLevel&&switchable(r),"当前不能切换视角");
        if(r.observerBar(p.getUUID())){
            var targets=r.members.keySet().stream().filter(id->eligible(r,id)).toList();
            var next=direction.equals("free")?null:cycle(targets,focus,direction);
            detach(p);
            aimed=false;free=next==null;autoFocus=false;focus=next;
            if(focus!=null)track(p,r);
            return;
        }
        aimed=false;autoFocus=false;focus=null;
        if(direction.equals("free")){
            following=null;p.setCamera(p);return;
        }
        var targets=r.members.keySet().stream().filter(id->MatchItems.present(r,id))
            .filter(id->r.matchLevel.getPlayerByUUID(id) instanceof ServerPlayer target&&!target.hasDisconnected()).toList();
        following=cycle(targets,following,direction);
        p.setCamera(r.matchLevel.getPlayerByUUID(following));
    }

    SpectatorView(long now,Shot shot){
        release=now+DURATION;
        this.shot=shot;
    }
    boolean held(long now){return now<release;}
    boolean locked(){return camera!=0;}
    boolean skipped(){return skip;}
    boolean tracking(){return rail.attached();}

    static Shot overview(Room r,double focusHeight){
        var board=r.game.board();
        int layer=Math.clamp(Math.round((161-focusHeight)/board.spacing()),0,board.layers()-1);
        double height=161-layer*board.spacing();
        double back=Math.min(9,board.size()*.4);
        double rise=layer==0?Math.max(4,back*.8):Math.min(board.spacing()-2,4);
        return new Shot(new Vec3(r.centerX()+.5,height+rise,r.shiftZ+.5-back),0,
            (float)Math.toDegrees(Math.atan2(rise,back)));
    }

    static Vec3 constrain(Api.Board b,int slot,Vec3 point){
        double cx=512*slot+.5,cz=.5,x=point.x-cx,z=point.z-cz;
        double limit=128;
        double distance=Math.hypot(x,z);
        double low=32,high=b.pillars()?352:288;
        if(distance<=limit&&point.y>=low&&point.y<=high)return point;
        double scale=distance<=limit?1:(limit-2)/distance;
        return new Vec3(cx+x*scale,Math.clamp(point.y,low,high),cz+z*scale);
    }

    private static void move(ServerPlayer p,Room r,Vec3 feet,float yaw,float pitch){
        if(!p.teleportTo(r.matchLevel,feet.x,feet.y,feet.z,Set.of(),yaw,pitch,false))
            throw new IllegalStateException("旁观定位失败");
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void start(ServerPlayer p,Room r){
        p.setCamera(p);
        if(r.returnAt!=0){
            flight(p);
            var feet=shot.eye.subtract(0,p.getEyeHeight(),0);
            while(!r.matchLevel.noCollision(p,p.getBoundingBox().move(feet.subtract(p.position())))){
                if(feet.y>=287)throw new IllegalStateException("结算观景点无净空");
                feet=feet.add(0,1,0);
            }
            move(p,r,feet,shot.yaw,shot.pitch);
            r.matchLevel.getChunkSource().move(p);
            if(r.awards!=null&&r.awards.hasWinners&&feet.y+p.getEyeHeight()<=shot.eye.y+.01){
                lockAward(p,r);
            }
            return;
        }
        p.setGameMode(GameType.SPECTATOR);
        if(!p.isSpectator())throw new IllegalStateException("无法切换旁观模式");
        autoFocus=r.observerBar(p.getUUID())&&r.game.roles!=null;
        if(autoFocus)reacquire(p,r);
        else move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
        if(r.observerBar(p.getUUID())){
            FollowRail.controls(p);
            if(r.search!=null)rotate(p,r);
        }
    }

    static void flight(ServerPlayer p){
        var abilities=p.getAbilities();
        if(p.gameMode()==GameType.ADVENTURE&&abilities.invulnerable&&abilities.mayfly&&abilities.flying)return;
        p.setGameMode(GameType.ADVENTURE);
        abilities.invulnerable=true;
        abilities.mayfly=true;
        abilities.flying=true;
        p.onUpdateAbilities();
    }

    void showStage(ServerPlayer p,StageDisplay stage){podium=stage;podium.show(p);}
    void lockAward(ServerPlayer p,Room r){
        mask=SmallGame.live.session(p).intro;
        mask.podium(p,r);
        release+=40;
        attach(p);
        awardPath(p,r.awards,0);
    }
    void attach(ServerPlayer p){
        var anchor=EntityType.BLOCK_DISPLAY.create(p.level(),EntitySpawnReason.COMMAND);
        if(anchor==null)throw new IllegalStateException("无法创建观战视角");
        camera=anchor.getId();
        railCamera=anchor;anchor.setPosRotInterpolationDuration(5);
        anchor.snapTo(shot.eye.x,shot.eye.y,shot.eye.z,shot.yaw,shot.pitch);
        var eye=shot.eye;
        p.connection.send(new ClientboundAddEntityPacket(camera,anchor.getUUID(),eye.x,eye.y,eye.z,
            shot.pitch,shot.yaw,anchor.getType(),0,Vec3.ZERO,shot.yaw));
        var data=anchor.getEntityData().getNonDefaultValues();
        if(data!=null)p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(camera,data));
        p.connection.send(new ClientboundSetCameraPacket(anchor));
    }

    void detach(ServerPlayer p){
        if(podium!=null){podium.clear(p);podium=null;}
        if(mask!=null){mask.unmask(p);mask=null;}
        rail.clear(p);
        if(following!=null&&p!=null&&!p.hasDisconnected())p.setCamera(p);
        following=null;
        if(camera==0)return;
        int old=camera;railCamera=null;
        camera=0;
        if(p==null||p.hasDisconnected())return;
        p.connection.send(new ClientboundSetCameraPacket(p));
        p.connection.send(new ClientboundRemoveEntitiesPacket(old));
    }

    boolean tick(ServerPlayer p,Room r,long now){
        if(aimed&&(!r.liveMatch()||p.getLastClientInput().shift()||focus==null||!eligible(r,focus))){
            aimed=false;free=true;remembered=focus;focus=null;rail.clear(p);p.setCamera(p);
            if(r.liveMatch()&&!r.guests.contains(p.getUUID()))FollowRail.controls(p);
        }
        if(focus!=null||autoFocus&&r.liveMatch()&&now%20==0){
            if(p.level()!=r.matchLevel||!r.liveMatch()){
                rail.clear(p);focus=null;
            }else if(focus==null||!eligible(r,focus)){
                if(focus!=null&&r.game.roles!=null){
                    rail.clear(p);
                    focus=resumeTarget(new java.util.ArrayList<>(r.members.keySet()),focus,id->eligible(r,id));
                    if(focus!=null){track(p,r);return false;}
                }
                reacquire(p,r);
                return false;
            }else{track(p,r);return false;}
        }
        if(following!=null){
            if(switchable(r)&&p.getCamera() instanceof ServerPlayer other&&following.equals(other.getUUID())
                &&!other.hasDisconnected()&&other.level()==r.matchLevel&&MatchItems.present(r,following))return false;
            following=null;
            p.setCamera(p);
            // Vanilla can move an attached spectator with a target returning to the game hall.
            if(r.liveMatch())move(p,r,shot.eye.subtract(0,p.getEyeHeight(),0),shot.yaw,shot.pitch);
            return false;
        }
        if(p.getCamera()!=p){
            var target=p.getCamera();
            if(r.game.roles!=null&&r.liveMatch()&&(free||r.guests.contains(p.getUUID()))&&following==null){
                p.setCamera(p);aim(p,r);return false;
            }
            if(!r.guests.contains(p.getUUID())&&r.game.roles!=null&&!locked()&&r.returnAt==0&&target instanceof ServerPlayer other
                &&MatchItems.present(r,other.getUUID())&&other.level()==r.matchLevel)return false;
            p.setCamera(p);
        }
        if(locked()){
            var feet=shot.eye.subtract(0,p.getEyeHeight(),0);
            if(p.level()!=r.matchLevel||p.position().distanceToSqr(feet)>.001)
                move(p,r,feet,shot.yaw,shot.pitch);
            if(r.awards!=null&&p.getLastClientInput().shift()){
                skip=true;
                detach(p);
                return true;
            }
            if(r.awards!=null)awardPath(p,r.awards,now-release+100);
            if(r.awards!=null&&now==release-60){
                podium=r.awards.stage;
                podium.show(p);
            }
            if(held(now))return false;
            detach(p);
            return true;
        }
        var here=p.position();
        Vec3 bounded;
        if(r.copy!=null&&(r.copy.large()||r.copy.prebuilt())){
            var base=r.mapOrigin();
            var at=new Vec3(Math.clamp(here.x,base.getX()-384,base.getX()+384),Math.clamp(here.y,-32,318),
                Math.clamp(here.z,base.getZ()-384,base.getZ()+384));
            bounded=at.equals(here)?here:at;
        }else bounded=constrain(r.game.board(),r.slot,here);
        if(p.level()!=r.matchLevel||bounded!=here)move(p,r,bounded,p.getYRot(),p.getXRot());
        return false;
    }
}
