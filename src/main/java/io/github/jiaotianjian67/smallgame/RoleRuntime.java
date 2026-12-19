package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.mojang.authlib.GameProfile;
import io.github.jiaotianjian67.smallgame.mixin.EntityFlags;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

/** All contacts, figures, drops and flights are owned by one live lease. */
final class RoleRuntime {
    final Room room;
    final RoleRound round;
    final ServerLevel world;
    final BlockPos center;
    final Map<UUID,Vec3> positions=new LinkedHashMap<>();
    private final Map<UUID,GameProfile> profiles=new HashMap<>();
    private final Map<UUID,RoleFigure> figures=new HashMap<>();
    private final Map<UUID,Long> drawing=new HashMap<>();
    private final Map<BlockPos,Long> cooldown=new HashMap<>();
    private final List<Drop> drops=new ArrayList<>();
    private final List<Shot> shots=new ArrayList<>();
    private final Set<UUID> processed=new HashSet<>();
    private final Random random=new Random();
    private final RoomFacilities facilities;
    private final List<BlockPos> points;
    private int cursor;
    private long nextBatch;
    private record Drop(RoomDrop entity,UUID token,long expires,Set<UUID> glow){}
    private record Shot(UUID owner,Vec3 pos,Vec3 velocity,boolean blade,int age,FlightDisplay display){}
    RoleRuntime(Room room){
        this.room=room;round=room.game.roles;world=room.matchLevel;center=Arenas.center(room.slot);
        facilities=new RoomFacilities(this);
        points=new ArrayList<>(room.copy.pickups());Collections.shuffle(points,random);
        nextBatch=round.clock.reveal();
        for(var id:room.members.keySet()){
            var p=Objects.requireNonNull(player(id));
            profiles.put(id,p.getGameProfile());positions.put(id,p.position());
            String names=String.join("、",room.members.keySet().stream().filter(other->round.visible(id,other)&&!other.equals(id)).map(room.members::get).toList());
            note(p,switch(round.role(id)){
                case CIVILIAN->"平民 · 每十金兑换一把弓";
                case INVESTIGATOR->"侦探 · 保护平民，避免误伤";
                case ATTACKER->"杀手 · 清除守方"+(names.isEmpty()?"":" · 同伴 "+names);
            });
        }
    }
    ServerPlayer player(UUID id){
        if((!room.members.containsKey(id)&&!room.guests.contains(id))||room.offline.containsKey(id))return null;
        var p=world.getServer().getPlayerList().getPlayer(id);
        return p!=null&&p.level()==world&&!p.hasDisconnected()?p:null;
    }
    private static void note(ServerPlayer p,String text){p.sendSystemMessage(Component.literal(text));}
    private void announce(String message){
        for(var id:room.members.keySet()){var p=player(id);if(p!=null)note(p,message);}
    }
    private boolean held(ServerPlayer p){
        return player(p.getUUID())==p&&MatchItems.present(room,p.getUUID())&&!p.isSpectator()
            &&p.getInventory().getSelectedSlot()==0&&p.containerMenu==p.inventoryMenu;
    }
    void disconnect(ServerPlayer p){
        var id=p.getUUID();
        drawing.remove(id);round.cancelCharge(id);
        for(var f:figures.values())f.hide(p);
        for(var drop:drops)drop.glow.remove(id);
        if(round.alive(id)){
            positions.put(id,p.position());
            figures.put(id,new RoleFigure(world,p.getGameProfile(),p.position(),false));
        }
    }
    void resume(UUID id){
        var f=figures.get(id);
        if(f!=null&&!f.down){figures.remove(id);f.clear();}
    }
    void detach(ServerPlayer p){
        for(var drop:drops)drop.glow.remove(p.getUUID());
        for(var f:figures.values())f.hide(p);
        for(var s:shots)s.display.detach(p.getUUID());
        drawing.remove(p.getUUID());
    }
    private AABB box(UUID id){
        var p=player(id);
        if(p!=null)return p.getBoundingBox();
        Vec3 at=positions.get(id);
        return new AABB(at.x-.3,at.y,at.z-.3,at.x+.3,at.y+1.8,at.z+.3);
    }
    private Vec3 clip(ServerPlayer p,Vec3 a,Vec3 b){
        return world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
    }
    void attack(ServerPlayer p,int entity){
        if(!held(p)||round.role(p.getUUID())!=ATTACKER)return;
        var eye=p.getEyePosition();
        var end=clip(p,eye,eye.add(p.getLookAngle().scale(3)));
        for(var id:positions.keySet()){
            if(!round.alive(id)||id.equals(p.getUUID()))continue;
            var victim=player(id);var proxy=figures.get(id);
            if(victim!=null?victim.getId()!=entity:proxy==null||proxy.down||proxy.entity!=entity)continue;
            var hit=MatchItems.contact(box(id),eye,end);
            if(hit.isPresent()&&round.melee(p.getUUID(),id,eye.distanceTo(hit.get())))drawing.remove(p.getUUID());
            return;
        }
    }
    boolean facility(ServerPlayer p,BlockPos pos){return facilities.use(p,pos);}
    void use(ServerPlayer p){
        if(!held(p)||!round.active())return;
        UUID id=p.getUUID();
        if(round.role(id)==ATTACKER?round.charge(id):round.bow(id))drawing.putIfAbsent(id,round.tick);
    }
    void release(ServerPlayer p){
        if(!held(p)||round.role(p.getUUID())==ATTACKER)return;
        var at=drawing.remove(p.getUUID());if(at==null)return;
        double f=Math.min(1,(round.tick-at)/20.0);
        double power=(f*f+2*f)/3;
        if(power>=.1)launch(p,false,power*3);
    }
    private void launch(ServerPlayer p,boolean blade,double speed){
        var id=p.getUUID();
        if(shots.size()>=48||!round.launch(id))return;
        var at=p.getEyePosition();
        shots.add(new Shot(id,at,p.getLookAngle().scale(speed),blade,0,new FlightDisplay(room,at,blade?Items.IRON_SWORD:Items.ARROW)));
        SmallGame.live.display(p);
    }
    private void fly(){
        for(var it=shots.listIterator();it.hasNext();){
            var s=it.next();var p=player(s.owner);
            if(p==null||!round.alive(s.owner)){s.display.clear();round.impact(s.owner,null);it.remove();continue;}
            var end=s.pos.add(s.velocity);
            var stop=clip(p,s.pos,end);
            double best=s.pos.distanceToSqr(stop);
            UUID victim=null;
            for(var id:positions.keySet()){
                if(!round.alive(id)||id.equals(s.owner))continue;
                var contact=MatchItems.contact(box(id).inflate(.12),s.pos,stop);
                if(contact.isPresent()&&s.pos.distanceToSqr(contact.get())<best){
                    victim=id;best=s.pos.distanceToSqr(contact.get());
                }
            }
            int age=s.age+1;
            if(victim!=null||stop.distanceToSqr(end)>1e-8||age>=(s.blade?24:100)
                ||!ArenaGeometry.inside(room.game.board(),end.x-center.getX(),end.z-center.getZ())){
                s.display.clear();round.impact(s.owner,victim);it.remove();
            }else{
                if(s.blade)s.display.spin(room,end,age);else s.display.move(room,end);
                it.set(new Shot(s.owner,end,s.blade?s.velocity:s.velocity.scale(.99).add(0,-.05,0),s.blade,age,s.display));
            }
        }
    }
    private void spawn(Vec3 at,UUID token){
        var drop=new RoomDrop(world,at,token==null?Items.GOLD_INGOT:Items.BOW);
        if(!world.addFreshEntity(drop))throw new IllegalStateException("掉落物创建失败");
        drops.add(new Drop(drop,token,token==null?round.tick+room.rolePlan.drops().lifetime():Long.MAX_VALUE,new HashSet<>()));
    }
    private int outstanding;
    private void replenish(){
        var rules=room.rolePlan.drops();
        int alive=(int)positions.keySet().stream().filter(round::alive).count();
        if(alive==0||round.tick<round.clock.reveal())return;
        var band=rules.forCount(alive);
        if(round.tick>=nextBatch){
            outstanding=nextBatch==round.clock.reveal()?band.initial():band.batch();
            nextBatch=round.tick+rules.interval();
        }
        int total=(int)drops.stream().filter(d->d.token==null).count();
        for(int i=0;i<Math.min(96,points.size())&&total<band.cap()&&outstanding>0;i++){
            var q=points.get(cursor++%points.size());
            if(cooldown.getOrDefault(q,0L)>round.tick)continue;
            var at=Vec3.atBottomCenterOf(center.offset(q).above()).add(0,.12,0);
            if(positions.entrySet().stream().anyMatch(e->round.alive(e.getKey())&&e.getValue().distanceToSqr(at)<2.25)
                ||drops.stream().anyMatch(d->d.entity.position().distanceToSqr(at)<rules.spacing()*rules.spacing()))continue;
            if(!Arenas.safe(world,center.offset(q)))continue;
            spawn(at,null);cooldown.put(q,round.tick+rules.cooldown());total++;outstanding--;
        }
    }
    private void pickup(){
        for(var it=drops.iterator();it.hasNext();){
            Drop d=it.next();var item=d.entity;
            if(round.tick>=d.expires||item.isRemoved()){item.discard();it.remove();continue;}
            double best=2.25;int ties=0;
            UUID winner=null;
            for(var id:positions.keySet()){
                var p=player(id);
                if(p==null)continue;
                boolean eligible=round.alive(id)&&MatchItems.present(room,id);
                if(d.token==null&&(!eligible||!round.canCollect(id)))continue;
                double distance=p.position().distanceToSqr(item.position());
                if(d.token!=null){
                    boolean visible=eligible&&round.role(id)==CIVILIAN&&distance<=400;
                    if(visible?d.glow.add(id):d.glow.remove(id)){
                        var flags=EntityFlags.smallgameFlags();
                        byte value=item.getEntityData().get(flags);
                        p.connection.send(new ClientboundSetEntityDataPacket(item.getId(),List.of(DataValue.create(flags,(byte)(visible?value|64:value)))));
                    }
                    if(!visible)continue;
                }
                if(distance>best||clip(p,p.getEyePosition(),item.position()).distanceToSqr(item.position())>.01)continue;
                if(distance<best){best=distance;ties=0;}
                if(random.nextInt(++ties)==0)winner=id;
            }
            if(winner!=null&&(d.token==null?round.collect(winner):round.inherit(winner,d.token))){
                item.discard();it.remove();
                var p=player(winner);
                note(p,(d.token==null?"拾取金锭":"已继承侦探弓")+" · 余额 "+round.gold(winner));
                p.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.ITEM_PICKUP),SoundSource.PLAYERS,
                    p.getX(),p.getY(),p.getZ(),.5f,1.2f,random.nextLong()));
                SmallGame.live.display(p);
            }
        }
    }
    void before(long tick){
        round.begin(tick);
        for(var id:positions.keySet()){
            if(!round.alive(id))continue;
            var p=player(id);
            if(p==null)continue;
            positions.put(id,p.position());
            var floor=p.blockPosition().below().subtract(center);
            if(Math.abs(floor.getX())>126||Math.abs(floor.getZ())>126||floor.getY()<-121
                ||room.copy.markers().zones().stream().anyMatch(z->z.kind()==MapMarkers.Area.EXCLUDE&&z.contains(floor)))round.hazard(id);
            if(drawing.containsKey(id)){
                if(!held(p)){drawing.remove(id);round.cancelCharge(id);}
                else if(round.role(id)==ATTACKER&&tick-drawing.get(id)>=20){drawing.remove(id);launch(p,true,1.25);}
            }
            if(round.guide()&&round.role(id)==ATTACKER){
                positions.keySet().stream().filter(other->round.alive(other)&&round.role(other)!=ATTACKER)
                    .min(Comparator.comparingDouble(other->positions.get(other).distanceToSqr(p.position()))).ifPresent(other->{
                        var v=positions.get(other).subtract(p.position());
                        note(p,"目标大致方向 · "+List.of("东","东南","南","西南","西","西北","北","东北")
                            .get(Math.floorMod((int)Math.round(Math.atan2(v.z,v.x)*4/Math.PI),8)));
                    });
            }
        }
        facilities.tick();fly();pickup();replenish();
    }
    void after(){
        for(var id:positions.keySet()){
            if(round.alive(id)||!processed.add(id))continue;
            resume(id);
            var at=positions.get(id);
            if(round.role(id)==INVESTIGATOR&&!room.game.done()){
                announce("侦探已倒下，平民可拾取侦探弓");
                if(!Arenas.safe(world,BlockPos.containing(at).below()))
                    at=Vec3.atBottomCenterOf(center.offset(points.getFirst()).above());
                spawn(at.add(0,.12,0),id);
            }
            figures.put(id,new RoleFigure(world,profiles.get(id),positions.get(id),true));
        }
        for(var id:room.viewers()){
            var p=player(id);
            if(p!=null)for(var f:figures.values())f.show(p);
        }
    }
    void close(){
        for(var d:drops)d.entity.discard();
        for(var f:figures.values())f.clear();
        for(var s:shots)s.display.clear();
        facilities.close();
    }
}
