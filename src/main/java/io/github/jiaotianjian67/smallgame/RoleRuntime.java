package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.resources.Identifier;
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
    final RoleMarket market;
    private final List<BlockPos> points;
    private int cursor;
    private long nextBatch;
    private record Drop(RoomDrop entity,UUID token,long expires,Set<UUID> glow,UUID owner,long unlock){}
    private record Shot(UUID owner,Vec3 pos,Vec3 velocity,int age,FlightDisplay display){}
    private final Map<UUID,String> names;
    private final Set<UUID> drowned=new HashSet<>();
    private static final Identifier HIDDEN=Identifier.parse("smallgame:private_locator");
    static void locator(ServerPlayer p,boolean hide){
        if(p==null)return;
        var tx=p.getAttribute(Attributes.WAYPOINT_TRANSMIT_RANGE);
        var rx=p.getAttribute(Attributes.WAYPOINT_RECEIVE_RANGE);
        if(tx==null||rx==null||(tx.getModifier(HIDDEN)!=null)==hide&&(rx.getModifier(HIDDEN)!=null)==hide)return;
        var manager=p.level().getWaypointManager();
        manager.removePlayer(p);
        range(tx,hide);range(rx,hide);
        if(!p.hasDisconnected())manager.addPlayer(p);
    }
    static void range(net.minecraft.world.entity.ai.attributes.AttributeInstance attribute,boolean hide){
        MatchItems.modifier(attribute,HIDDEN,hide?-1:0);
    }
    static Component roleTitle(String name,RoleRound.Role role){
        var text=Component.literal(name);
        if(role==ATTACKER)text.withStyle(ChatFormatting.RED);
        if(role==INVESTIGATOR)text.withStyle(ChatFormatting.BLUE);
        return text;
    }
    static void title(ServerPlayer p,String title,String subtitle){
        title(p,Component.literal(title),subtitle);
    }
    private static void title(ServerPlayer p,Component title,String subtitle){
        p.connection.send(new ClientboundSetTitlesAnimationPacket(4,55,10));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }
    void reveal(){
        var result=round.reveal(names);
        if(result.isEmpty())return;
        var recipients=new HashSet<>(room.members.keySet());
        recipients.addAll(room.guests);
        for(var id:recipients){
            var p=player(id);
            if(p!=null)note(p,"本局身份 · "+result);
        }
    }
    RoleRuntime(Room room){
        names=Map.copyOf(room.members);
        this.room=room;round=room.game.roles;world=room.matchLevel;center=room.mapOrigin();
        facilities=new RoomFacilities(this);
        points=new ArrayList<>(room.copy.pickups());Collections.shuffle(points,random);
        nextBatch=round.clock.reveal();
        for(var id:room.members.keySet()){
            var p=Objects.requireNonNull(player(id));
            profiles.put(id,p.getGameProfile());positions.put(id,p.position());
            String names=String.join("、",room.members.keySet().stream().filter(other->round.visible(id,other)&&!other.equals(id)).map(room.members::get).toList());
            String mission=switch(round.role(id)){
                case CIVILIAN->"平民 · 首十金换弓箭，之后每十金补一箭";
                case INVESTIGATOR->"侦探 · 射空后 5 秒补 1 箭，十金可额外补箭 · /sg arrows 查询 · 避免误伤";
                case ATTACKER->"杀手 · 清除守方"+(names.isEmpty()?"":" · 同伴 "+names);
            };
            note(p,mission);
            title(p,roleTitle(mission.split(" · ",2)[0],round.role(id)),round.role(id)==ATTACKER?"清除所有守方玩家":"活到时间结束或消灭杀手");
        }
        market=round.shop==null?null:new RoleMarket(this,points);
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
    private final Map<UUID,Integer> cooldownText=new HashMap<>();
    void cancelBlade(ServerPlayer p){
        var id=p.getUUID();
        if(!round.unlockMode()||!round.unlocked(id)||drawing.remove(id)==null)return;
        round.cancelCharge(id);
        p.sendOverlayMessage(Component.empty());
    }
    private void resetBlade(ServerPlayer p){
        if(p==null||!round.unlockMode()||!round.unlocked(p.getUUID())&&!cooldownText.containsKey(p.getUUID()))return;
        drawing.remove(p.getUUID());round.cancelCharge(p.getUUID());
        cooldownText.remove(p.getUUID());
        if(!p.hasDisconnected()){
            p.connection.send(new ClientboundCooldownPacket(Hotbar.BLADE_GROUP,0));
            p.sendOverlayMessage(Component.empty());
        }
    }
    private void bladeHud(ServerPlayer p,boolean sync){
        var id=p.getUUID();
        if(!round.unlocked(id)||!round.alive(id))return;
        int left=(int)round.bladeRemaining(id);
        if(sync)p.connection.send(new ClientboundCooldownPacket(Hotbar.BLADE_GROUP,left));
        var since=drawing.get(id);
        if(since!=null){
            int bars=Math.clamp((round.tick-since)/2,0,10);
            p.sendOverlayMessage(Component.literal("§e飞刀蓄力 §a"+"▌".repeat(bars)+"§7"+"▌".repeat(10-bars)));
        }else{
            int seconds=(left+19)/20;
            if(!Objects.equals(cooldownText.put(id,seconds),seconds)||sync)
                p.sendOverlayMessage(Component.literal(seconds==0?"§a飞刀就绪 · 按住右键":"§e飞刀恢复 · "+seconds+" 秒"));
        }
    }
    void disconnect(ServerPlayer p){
        cooldownText.remove(p.getUUID());
        cancelArrow(p.getUUID());
        if(market!=null)market.detach(p);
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
        var online=player(id);
        if(online!=null&&round.alive(id))bladeHud(online,true);
        var f=figures.get(id);
        if(f!=null&&!f.down){figures.remove(id);f.clear();}
    }
    void detach(ServerPlayer p){
        resetBlade(p);
        cancelArrow(p.getUUID());
        if(market!=null)market.detach(p);
        for(var drop:drops)drop.glow.remove(p.getUUID());
        for(var f:figures.values())f.hide(p);
        for(var s:shots)s.display.detach(p.getUUID());
        drawing.remove(p.getUUID());
    }
    private boolean bowChanged;
    BlockPos fallenBow(ServerPlayer p){
        if(!round.alive(p.getUUID())||round.role(p.getUUID())==ATTACKER)return null;
        BlockPos result=null;double nearest=Double.POSITIVE_INFINITY;
        for(var drop:drops)if(drop.token!=null&&!drop.entity.isRemoved()){
            double distance=p.distanceToSqr(drop.entity);
            if(distance<nearest){nearest=distance;result=drop.entity.blockPosition();}
        }
        return result;
    }
    BlockPos pursuitTarget(ServerPlayer p){
        var target=round.nearest(p.getUUID(),id->{
            var other=player(id);
            return other==null||other.isSpectator()?Double.POSITIVE_INFINITY:p.distanceToSqr(other);
        });
        return target==null?null:player(target).blockPosition();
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
        // The attack packet has already selected its target. Never retarget from a later look vector.
        for(var id:positions.keySet()){
            if(!round.alive(id)||id.equals(p.getUUID()))continue;
            var victim=player(id);var proxy=figures.get(id);
            if(victim!=null?victim.getId()!=entity:proxy==null||proxy.down||proxy.entity!=entity)continue;
            var bounds=box(id);
            double distance=Math.sqrt(bounds.distanceToSqr(eye));
            if(distance>3||!p.isWithinEntityInteractionRange(bounds,0))return;
            Vec3 aim=victim==null?bounds.getCenter():victim.getEyePosition();
            if(clip(p,eye,aim).distanceToSqr(aim)>1e-8)return;
            var field=room.rolePlan.field();
            int delay=20;
            if(field!=null&&field.swordSpeed()){
                var speed=net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED;
                var modifiers=Items.IRON_SWORD.components().get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
                double rate=modifiers.compute(speed,p.getAttributeBaseValue(speed),net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                delay=(int)Math.ceil(20.0/rate);
            }
            if(round.melee(p.getUUID(),id,distance,delay))drawing.remove(p.getUUID());
            return;
        }
    }
    boolean facility(ServerPlayer p,BlockPos pos){return (room.rolePlan.blockUse()||room.copy.large())&&facilities.use(p,pos);}
    void use(ServerPlayer p){
        if(market!=null)market.use(p);
        if(!held(p)||!round.active())return;
        UUID id=p.getUUID();
        if(round.role(id)==ATTACKER?round.charge(id):round.bow(id)&&round.arrows(id)>0)drawing.putIfAbsent(id,round.tick);
    }
    void release(ServerPlayer p){
        if(round.unlockMode()&&round.unlocked(p.getUUID())){cancelBlade(p);return;}
        if(!held(p)||round.role(p.getUUID())==ATTACKER)return;
        var at=drawing.remove(p.getUUID());if(at==null)return;
        double power=net.minecraft.world.item.BowItem.getPowerForTime((int)(round.tick-at));
        if(power>=.1)launch(p,false,power*3);
    }
    private void launch(ServerPlayer p,boolean blade,double speed){
        var id=p.getUUID();
        if(shots.size()+arrows.size()>=48){
            if(blade)round.cancelCharge(id);
            return;
        }
        var at=p.getEyePosition();
        var display=blade?new FlightDisplay(room,at,Items.IRON_SWORD):null;
        if(!round.launch(id)){
            if(display!=null)display.clear();
            if(blade)round.cancelCharge(id);
            return;
        }
        if(blade){
            shots.add(new Shot(id,at,p.getLookAngle().scale(speed),0,display));
            bladeHud(p,true);
        }
        else{
            var arrow=new MatchArrow(p);
            arrow.shootFromRotation(p,p.getXRot(),p.getYRot(),0,(float)speed,1);
            arrow.setCritArrow(speed>=3);
            if(!world.addFreshEntity(arrow)){round.failedArrow(id);arrow.discard();return;}
            arrows.put(id,arrow);
            if(round.detectiveBow(id)&&round.arrows(id)==0)
                p.sendOverlayMessage(Component.literal("§e箭已射完 · 5 秒后自动补 1 支"));
            sound(at,SoundEvents.ARROW_SHOOT,1f/(p.getRandom().nextFloat()*.4f+1.2f)+(float)speed/6);
        }
        SmallGame.live.display(p);
    }
    private final Map<UUID,MatchArrow> arrows=new HashMap<>();
    private void sound(Vec3 at,SoundEvent sound,float pitch){
        for(var id:room.viewers()){
            var listener=player(id);
            if(listener!=null&&listener.distanceToSqr(at)<256)
                listener.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(sound),SoundSource.PLAYERS,
                    at.x,at.y,at.z,1,pitch,world.getRandom().nextLong()));
        }
    }
    private void cancelArrow(UUID owner){
        var arrow=arrows.get(owner);
        if(arrow!=null)arrow.finish(null);
    }
    // Vanilla drives movement, drag, gravity and block clipping. Only the lease can resolve an impact.
    private final class MatchArrow extends Arrow {
        private final UUID shooter;
        private UUID proxy;
        private final long born=round.tick;
        MatchArrow(ServerPlayer p){
            super(p.level(),p,Items.ARROW.getDefaultInstance(),Items.BOW.getDefaultInstance());
            shooter=p.getUUID();pickup=Pickup.DISALLOWED;
        }
        @Override public boolean shouldBeSaved(){return false;}
        @Override public boolean isIgnoringBlockTriggers(){return true;}
        @Override public void playerTouch(net.minecraft.world.entity.player.Player p){}
        @Override protected void applyEffectsFromBlocks(){}
        @Override public void applyEffectsFromBlocks(Vec3 a,Vec3 b){}
        @Override public boolean broadcastToPlayer(ServerPlayer p){
            return room.roleRuntime==RoleRuntime.this&&player(p.getUUID())==p;
        }
        @Override protected boolean canHitEntity(net.minecraft.world.entity.Entity e){
            return e instanceof ServerPlayer target&&target!=getOwner()&&!target.isSpectator()
                &&player(target.getUUID())==target&&round.alive(target.getUUID())&&!target.getUUID().equals(shooter);
        }
        @Override protected Collection<EntityHitResult> findHitEntities(Vec3 from,Vec3 to){
            proxy=null;
            EntityHitResult first=null;
            double best=from.distanceToSqr(to);
            for(var hit:super.findHitEntities(from,to)){
                double d=from.distanceToSqr(hit.getLocation());
                if(d<best){first=hit;best=d;}
            }
            // The vanilla segment is already clipped to the first block. Never extend a hit through cover.
            for(var id:room.members.keySet()){
                if(round.role(id)!=ATTACKER||!round.alive(id))continue;
                var target=player(id);
                if(target==null||!canHitEntity(target))continue;
                var hit=MatchItems.contact(target.getBoundingBox().inflate(.52,.36,.52),from,to);
                if(hit.isPresent()&&from.distanceToSqr(hit.get())<best&&
                    clip(target,hit.get(),target.getBoundingBox().getCenter()).distanceToSqr(target.getBoundingBox().getCenter())<1e-6){
                    first=new EntityHitResult(target,hit.get());best=from.distanceToSqr(hit.get());
                }
            }
            for(var entry:figures.entrySet()){
                var id=entry.getKey();
                if(entry.getValue().down||!round.alive(id)||id.equals(shooter))continue;
                var hit=MatchItems.contact(round.role(id)==ATTACKER?box(id).inflate(.52,.36,.52):box(id).inflate(.3),from,to);
                if(hit.isPresent()&&from.distanceToSqr(hit.get())<best&&
                    world.clip(new ClipContext(hit.get(),box(id).getCenter(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this)).getType()==net.minecraft.world.phys.HitResult.Type.MISS){
                    best=from.distanceToSqr(hit.get());proxy=id;
                    first=new EntityHitResult(this,hit.get());
                }
            }
            return first==null?List.of():List.of(first);
        }
        private boolean allowed(Vec3 at){
            return room.copy.allowsFoot(BlockPos.containing(at).subtract(center));
        }
        @Override protected ProjectileDeflection hitTargetOrDeflectSelf(HitResult hit){
            UUID target=hit instanceof EntityHitResult entity?(entity.getEntity()==this?proxy:entity.getEntity().getUUID()):null;
            if(!isRemoved())sound(hit.getLocation(),SoundEvents.ARROW_HIT,1);
            finish(target);
            return ProjectileDeflection.NONE;
        }
        void finish(UUID target){
            if(arrows.remove(shooter,this))round.impact(shooter,target);
            discard();
        }
        @Override public void tick(){
            if(room.roleRuntime!=RoleRuntime.this||player(shooter)==null||!round.alive(shooter)||tickCount>=100){
                finish(null);return;
            }
            var motion=getDeltaMovement();
            int steps=(int)Math.ceil(motion.length()*8);
            if(steps>128){finish(null);return;}
            for(int i=0;i<=steps;i++)if(!allowed(position().add(motion.scale(i/(double)Math.max(1,steps))))){
                finish(null);return;
            }
            super.tick();
            if(isRemoved()||isInGround())finish(null);
        }
    }
    private void fly(){
        for(var arrow:List.copyOf(arrows.values()))
            if(arrow.isRemoved()||!round.alive(arrow.shooter)||player(arrow.shooter)==null||round.tick-arrow.born>=100)
                arrow.finish(null);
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
            if(round.unlockMode()&&best>0){
                var mid=s.pos.add(s.velocity.normalize().scale(Math.sqrt(best)*.5));
                for(var viewer:room.viewers()){
                    var q=player(viewer);
                    if(q!=null&&q.distanceToSqr(mid)<=1024)
                        world.sendParticles(q,net.minecraft.core.particles.ParticleTypes.CRIT,false,false,
                            mid.x,mid.y,mid.z,1,0,0,0,0);
                }
            }
            int age=s.age+1;
            if(victim!=null||stop.distanceToSqr(end)>1e-8||age>=24
                ||!(room.copy.large()?room.copy.within(end.x-center.getX(),end.z-center.getZ()):ArenaGeometry.inside(room.game.board(),end.x-center.getX(),end.z-center.getZ()))){
                s.display.clear();round.impact(s.owner,victim);it.remove();
            }else{
                s.display.spin(room,end,age);
                it.set(new Shot(s.owner,end,s.velocity,age,s.display));
            }
        }
    }
    private Vec3 bowSpot(Vec3 at){
        var base=BlockPos.containing(at).below();
        BlockPos best=null;
        double distance=Double.MAX_VALUE;
        for(int r=0;r<=8;r++){
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
                for(int dy=-4;dy<=5;dy++){
                    var q=base.offset(dx,dy,dz);
                    double sq=q.distSqr(base);
                    if(sq<distance&&room.copy.allowsFoot(q.subtract(center))&&world.hasChunkAt(q)&&Arenas.safe(world,q)){
                        best=q;distance=sq;
                    }
                }
            }
            if(distance<=(r+1)*(r+1))break;
        }
        if(best==null)for(var local:points){
            var q=center.offset(local);
            if(q.distSqr(base)<distance&&world.hasChunkAt(q)&&Arenas.safe(world,q)){best=q;distance=q.distSqr(base);}
        }
        return (best==null?at:Vec3.atBottomCenterOf(best.above())).add(0,.12,0);
    }
    private void spawn(Vec3 at,UUID token){
        var drop=new RoomDrop(world,at,token==null?Items.GOLD_INGOT:Items.BOW);
        if(!world.addFreshEntity(drop))throw new IllegalStateException("掉落物创建失败");
        drops.add(new Drop(drop,token,token==null&&room.rolePlan.field()==null?round.tick+room.rolePlan.drops().lifetime():Long.MAX_VALUE,new HashSet<>(),null,0));
    }
    private final Set<BlockPos> pendingGold=new HashSet<>();
    private final Map<BlockPos,RoomDrop> visibleGold=new HashMap<>();
    private final GoldClock goldClock=new GoldClock();
    private void gold(RolePlan.Field field){
        goldClock.roll(round.tick,field,points,random,pendingGold,visibleGold.keySet());
        if(round.tick%5!=0)return;
        for(var it=pendingGold.iterator();it.hasNext();){
            var q=it.next();
            var floor=center.offset(q);
            if(!world.hasChunkAt(floor))continue;
            var at=Vec3.atBottomCenterOf(floor.above()).add(0,.12,0);
            if(world.getBlockState(floor)!=room.copy.blocks().get(q)
                ||!Arenas.safe(world,floor))continue;
            spawn(at,null);
            visibleGold.put(q,drops.getLast().entity);
            it.remove();
        }
    }
    private int outstanding;
    private void replenish(){
        if(room.rolePlan.field()!=null){gold(room.rolePlan.field());return;}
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
        for(var it=drops.listIterator();it.hasNext();){
            Drop d=it.next();var item=d.entity;
            if(round.tick>=d.expires||item.isRemoved()){
                if(d.token==null&&room.rolePlan.field()!=null){
                    var q=item.blockPosition().below().subtract(center);
                    if(visibleGold.remove(q,item))pendingGold.add(q);
                }
                if(d.token!=null&&round.droppedBow(d.token)){
                    var replacement=new RoomDrop(world,bowSpot(item.position()),Items.BOW);
                    if(world.addFreshEntity(replacement)){
                        it.set(new Drop(replacement,d.token,Long.MAX_VALUE,new HashSet<>(),null,0));
                        bowChanged=true;
                    }
                    continue;
                }
                item.discard();it.remove();continue;
            }
            double best=2.25;int ties=0;
            UUID winner=null;
            for(var id:positions.keySet()){
                var p=player(id);
                if(p==null)continue;
                boolean eligible=round.alive(id)&&!drowned.contains(id)&&MatchItems.present(room,id);
                if(id.equals(d.owner)&&round.tick<d.unlock)continue;
                if(d.token==null&&(!eligible||!round.canCollect(id)))continue;
                double distance=p.position().distanceToSqr(item.position());
                if(d.token!=null){
                    boolean visible=eligible&&round.role(id)!=ATTACKER;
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
            boolean hadBlade=winner!=null&&round.unlocked(winner);
            boolean hadBow=winner!=null&&round.bow(winner);
            if(winner!=null&&(d.token==null?round.collect(winner):round.inherit(winner,d.token))){
                visibleGold.remove(item.blockPosition().below().subtract(center),item);
                if(d.token!=null)bowChanged=true;
                int remaining=item.getItem().getCount()-1;
                while(remaining>0&&d.token==null&&round.collect(winner))remaining--;
                if(remaining==0){item.discard();it.remove();}
                else item.setItem(item.getItem().copyWithCount(remaining));
                var p=player(winner);
                if(!hadBlade&&round.unlocked(winner)){
                    note(p,"§a已用 "+room.rolePlan.pursuit().bladeCost()+" 金解锁飞刀 · 本局免费使用 · 持剑长按右键 1 秒");
                    bladeHud(p,true);
                }else note(p,round.pickupNotice(winner,d.token!=null,hadBow));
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
            if(room.game.waterHazard&&!p.isSpectator()&&MapWater.touches(world,p.getBoundingBox())){
                if(drowned.add(id)){
                    room.sounds.splash(p,SmallGame.live.now);
                    round.drown(id);
                    note(p,room.rolePlan.waterDeath());
                }
                drawing.remove(id);
                continue;
            }
            var floor=p.blockPosition().below().subtract(center);
            if(!room.copy.allowsFoot(floor))round.hazard(id);
            if(drawing.containsKey(id)){
                if(!held(p)){drawing.remove(id);round.cancelCharge(id);}
                else if(round.role(id)==ATTACKER&&tick-drawing.get(id)>=20){drawing.remove(id);launch(p,true,1.25);}
            }
            if(round.detectiveBow(id)&&round.arrows(id)==0&&tick%10==0)
                p.sendOverlayMessage(Component.literal("§e"+round.arrowStatus(id)+" · /sg arrows"));
            if(round.unlocked(id))bladeHud(p,false);
            if(round.guide()&&!round.tracking(id)&&round.role(id)==ATTACKER){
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
        if(market!=null)market.tick();
        for(var id:positions.keySet()){
            if(round.alive(id)||!processed.add(id))continue;
            resetBlade(player(id));
            resume(id);
            var at=positions.get(id);
            if(round.droppedBow(id)&&!room.game.done()){
                announce("侦探已倒下，守方可拾取侦探弓");
                spawn(bowSpot(at),id);bowChanged=true;
            }
            figures.put(id,new RoleFigure(world,profiles.get(id),positions.get(id),true));
        }
        for(var id:room.viewers()){
            var p=player(id);
            if(p==null)continue;
            if(round.refilled(id)){
                SmallGame.live.display(p);
                p.sendOverlayMessage(Component.literal("§a侦探弓 · 已补充 1 支箭"));
            }
            if(market!=null&&round.alive(id)){
                var session=SmallGame.live.sessions.get(id);
                if(session!=null&&!session.bar.currentGoods(round.bag(id)))SmallGame.live.display(p);
            }
            if(round.alive(id)&&round.role(id)==ATTACKER){
                var plan=room.rolePlan.pursuit();
                if(round.tick==plan.swordDelay()||round.tracking(id)&&(round.tick%5==0||round.end()-round.tick==plan.compassTicks()))
                    SmallGame.live.display(p);
            }
            if(round.alive(id)&&round.role(id)!=ATTACKER&&(bowChanged||round.tick%5==0))
                SmallGame.live.display(p);
            for(var f:figures.values())f.show(p);
        }
        bowChanged=false;
    }
    void close(){
        for(var id:positions.keySet())resetBlade(player(id));
        for(var arrow:List.copyOf(arrows.values()))arrow.finish(null);
        if(market!=null)market.close();
        for(var d:drops)d.entity.discard();
        for(var f:figures.values())f.clear();
        for(var s:shots)s.display.clear();
        facilities.close();
    }
}
