package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.resources.Identifier;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Server-thread adapter. Only owns entities created by this instance, never by name. */
final class WolfTargets implements AutoCloseable, CaptureRound.World, CaptureTools.Area {
    private static final class TemporaryWolf extends Wolf {
        private final Set<ServerPlayer> tracking=new HashSet<>();
        private final Map<ServerPlayer,Byte> marked=new HashMap<>();
        void mark(ServerPlayer viewer,boolean show){
            if(!tracking.contains(viewer) || (!show && !marked.containsKey(viewer)))return;
            byte flags=getEntityData().get(DATA_SHARED_FLAGS_ID);
            if(show){
                byte visible=(byte)(flags | (1<<FLAG_GLOWING));
                if(Objects.equals(marked.put(viewer,visible),visible))return;
                flags=visible;
            }else if(marked.remove(viewer)==null)return;
            viewer.connection.send(new ClientboundSetEntityDataPacket(getId(),
                    List.of(SynchedEntityData.DataValue.create(DATA_SHARED_FLAGS_ID,flags))));
        }
        void clearMarks(){
            for(var player:List.copyOf(marked.keySet()))mark(player,false);
        }
        @Override public void startSeenByPlayer(ServerPlayer viewer){
            super.startSeenByPlayer(viewer);
            tracking.add(viewer);
        }
        @Override public void stopSeenByPlayer(ServerPlayer viewer){
            tracking.remove(viewer);
            marked.remove(viewer);
            super.stopSeenByPlayer(viewer);
        }
        TemporaryWolf(ServerLevel level){super(EntityType.WOLF,level);}
        @Override public boolean shouldBeSaved(){return false;}
        @Override public boolean canUsePortal(boolean passengers){return false;}
        @Override public boolean isFood(net.minecraft.world.item.ItemStack item){return false;}
        @Override public boolean canMate(net.minecraft.world.entity.animal.Animal other){return false;}
        @Override public net.minecraft.world.InteractionResult mobInteract(net.minecraft.world.entity.player.Player player,
                net.minecraft.world.InteractionHand hand){return net.minecraft.world.InteractionResult.FAIL;}
    }
    private static final Identifier SPEED=Identifier.parse("smallgame:capture_speed");
    private final Map<Integer,ServerPlayer> online=new HashMap<>();
    private final Map<UUID,Vec3> removed=new HashMap<>();
    private final Map<UUID,Integer> frozen=new HashMap<>();
    private final Map<ServerPlayer,Integer> modified=new HashMap<>();
    private TargetMatch match;
    private int now;
    private int bursts;
    private void highlights(){
        for(var entry:owned.entrySet()){
            var wolf=entry.getValue().entity;
            if(!wolf.marked.isEmpty())for(var viewer:List.copyOf(wolf.marked.keySet()))
                if(!online.containsValue(viewer))wolf.mark(viewer,false);
            if(!match.rare(entry.getKey()))continue;
            online.forEach((seat,viewer)->wolf.mark(viewer,
                    match.tools.highlight(seat,now,true,viewer.distanceToSqr(wolf))));
        }
    }
    void prepare(TargetMatch targets,int tick,Collection<ServerPlayer> players){
        thread();
        match=targets;
        now=tick;
        match.tools.area=this;
        bursts=0;
        removed.clear();
        online.clear();
        for(var player:players)online.put(match.seats.indexOf(player.getUUID()),player);
        for(var player:List.copyOf(modified.keySet()))if(!players.contains(player))reset(player);
    }
    void reset(ServerPlayer player){
        for(var o:owned.values())o.entity.mark(player,false);
        clearSpeed(player);
    }
    private void clearSpeed(ServerPlayer player){
        if(modified.remove(player)!=null)player.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED);
    }
    public List<CaptureRound.Request> near(int seat){
        thread();
        var result=new ArrayList<CaptureRound.Request>();
        var p=online.get(seat);
        if(p==null)return result;
        var eye=p.getEyePosition();
        for(var entry:owned.entrySet()){
            var o=entry.getValue();
            if(o.until<=now || !o.entity.isAlive() || o.entity.level()!=level || !layout.roads.contains(local(o.entity)))continue;
            var center=o.entity.getBoundingBox().getCenter();
            double distance=p.position().distanceTo(o.entity.position());
            if(distance>3 || level.clip(new ClipContext(eye,center,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
            result.add(new CaptureRound.Request(seat,entry.getKey(),CaptureRound.Button.NET,true,true,distance));
        }
        return result;
    }
    public Set<Integer> victims(UUID id){
        thread();
        var victims=new HashSet<Integer>();
        Vec3 center=removed.get(id);
        if(center!=null)online.forEach((i,p)->{if(p.position().distanceToSqr(center)<=9)victims.add(i);});
        return victims;
    }
    public void burst(UUID target){
        thread();
        Vec3 at=removed.get(target);
        if(at==null || bursts>=8)return;
        bursts++;
        var packet=new ClientboundLevelParticlesPacket(ParticleTypes.EXPLOSION,false,false,
                at.x,at.y+.5,at.z,0,0,0,0,1);
        for(var viewer:online.values())if(viewer.position().distanceToSqr(at)<=256)viewer.connection.send(packet);
    }
    public void push(UUID target,int seat){
        thread();
        var p=online.get(seat);
        var offset=p.position().subtract(removed.get(target)).multiply(1,0,1).normalize();
        p.push(offset.scale(.45).add(0,.22,0));
        p.hurtMarked=true;
    }
    public void freeze(UUID id,int until){
        thread();
        frozen.put(id,until);
    }
    private void syncSpeed(){
        online.forEach((i,p)->{
            int percent=match.tools.slow[i]>now?-40:
                    match.tools.event.equals("speed")||match.tools.active(i,CaptureTools.Item.BOOTS,now)?30:0;
            if(modified.getOrDefault(p,0)==percent)return;
            clearSpeed(p);
            if(percent!=0){
                var attr=p.getAttribute(Attributes.MOVEMENT_SPEED);
                attr.addTransientModifier(new AttributeModifier(SPEED,percent/100.0,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                modified.put(p,percent);
            }
        });
    }
    private int cursor;
    void moveTargets(Collection<ServerPlayer> players){
        thread();
        syncSpeed();
        highlights();
        frozen.entrySet().removeIf(e->e.getValue()<=now || !owned.containsKey(e.getKey()));
        for(UUID id:frozen.keySet())owned.get(id).entity.setDeltaMovement(Vec3.ZERO);
        if(owned.isEmpty())return;
        var threats=players.stream().map(p->p.blockPosition().subtract(base))
                .map(p->new Pos(p.getX(),0,p.getZ())).toList();
        var ids=List.copyOf(owned.keySet());
        for(int i=0;i<Math.min(ids.size(),8);i++)flee(ids.get(cursor++%ids.size()),threats);
    }
    private record Owned(TemporaryWolf entity,int until,double speed) {}
    private final Map<UUID,Owned> owned=new LinkedHashMap<>();
    private final ServerLevel level;
    private final BlockPos base;
    private final EnclosedLayout layout;
    private final TargetRules.Budget budget;
    private final int limit;
    private boolean closed;
    private int tick=-1,spawned,moved;

    WolfTargets(ServerLevel level, BlockPos base, EnclosedLayout layout, TargetRules.Budget budget,int players,int perSeat) {
        this.level=Objects.requireNonNull(level);
        this.base=base.immutable();
        this.layout=Objects.requireNonNull(layout);
        this.budget=budget;
        if(players<1 || players>16 || perSeat<1 || perSeat>64) throw new IllegalArgumentException("targets.population");
        limit=Math.min(64,players*perSeat);
        thread();
        budget.reserve(limit);
    }
    private void thread() {
        if(!level.getServer().isSameThread()) throw new IllegalStateException("仅服务器线程");
    }
    private Pos local(Wolf w) {
        BlockPos p=w.blockPosition().subtract(base);
        return new Pos(p.getX(),p.getY()-1,p.getZ());
    }
    public void begin(int now) {
        thread();
        if(closed || now<=tick) throw new IllegalStateException("目标时钟无效");
        tick=now;
        spawned=moved=0;
        owned.values().removeIf(o->{
            TemporaryWolf w=o.entity;
            if(o.until>now && w.isAlive() && w.level()==level && layout.roads.contains(local(w))) return false;
            w.clearMarks();
            w.discard();
            return true;
        });
    }
    public boolean present(UUID id){thread();return owned.containsKey(id);}
    public UUID spawn(CaptureRound.Spawn request,int expiry) {
        Pos tile=request.tile();
        String name=request.name();
        boolean baby=request.baby();
        int duration=expiry-tick;
        thread();
        if(name.isBlank() || name.codePointCount(0,name.length())>32 || name.codePoints().anyMatch(Character::isISOControl)
                || duration<1 || duration>1800) throw new IllegalArgumentException("targets 名称或寿命无效");
        if(tick<0 || closed || spawned>=4 || owned.size()>=limit || !layout.roads.contains(tile)) return null;
        BlockPos p=base.offset(tile.x(),1,tile.z());
        if(!level.hasChunkAt(p) || !level.getBlockState(p.below()).isCollisionShapeFullBlock(level,p.below())) return null;
        TemporaryWolf w=new TemporaryWolf(level);
        w.setNoAi(true);
        w.setInvulnerable(true);
        w.setBaby(baby);
        if(request.scalePercent()!=100)w.getAttribute(Attributes.SCALE).setBaseValue(request.scalePercent()/100.0);
        w.setCustomName(Component.literal(name));
        w.setCustomNameVisible(true);
        w.setPos(p.getX()+0.5,p.getY(),p.getZ()+0.5);
        if(!level.noCollision(w) || !level.getEntities(w,w.getBoundingBox()).isEmpty()) return null;
        if(!level.addFreshEntity(w)) return null;
        owned.put(w.getUUID(),new Owned(w,expiry,0.16*request.speedPercent()/100.0));
        spawned++;
        return w.getUUID();
    }
    boolean flee(UUID id,List<Pos> threats) {
        thread();
        Owned o=owned.get(id);
        if(o==null || frozen.containsKey(id) || moved>=8 || threats.size()>16) return false;
        Wolf w=o.entity;
        Pos here=local(w);
        var busy=new HashSet<>(threats);
        for(Owned other:owned.values()) busy.add(local(other.entity));
        Pos dest=TargetRules.escape(layout,here,busy,threats);
        moved++;
        if(dest.equals(here)) return false;
        BlockPos to=base.offset(dest.x(),1,dest.z());
        if(!level.hasChunkAt(to)) return false;
        double x=to.getX()+0.5-w.getX(), z=to.getZ()+0.5-w.getZ();
        double length=Math.hypot(x,z);
        if(match!=null)for(var entry:online.entrySet()){
            Vec3 delta=entry.getValue().position().subtract(w.position());
            if(match.tools.active(entry.getKey(),CaptureTools.Item.FOOD,now) && delta.lengthSqr()<=36){
                x=delta.x;z=delta.z;length=Math.hypot(x,z);break;
            }
        }
        double speed=match!=null&&match.tools.event.equals("fast")?o.speed*1.5:o.speed;
        if(length==0) return false;
        w.setDeltaMovement(x/length*speed,w.getDeltaMovement().y,z/length*speed);
        return true;
    }
    CaptureRound.Request aim(int seat,ServerPlayer player,UUID id,CaptureRound.Button button) {
        thread();
        Owned o=owned.get(id);
        if(o==null || !o.entity.isAlive() || o.entity.level()!=level || player.level()!=level
                || !player.isAlive() || player.isSpectator() || !player.getMainHandItem().isEmpty()) return null;
        var eye=player.getEyePosition();
        var box=o.entity.getBoundingBox();
        var hit=box.contains(eye)?eye:box.clip(eye,eye.add(player.getViewVector(1).scale(3))).orElse(null);
        if(hit==null) return null;
        var ray=level.clip(new ClipContext(eye,hit,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        return new CaptureRound.Request(seat,id,button,true,ray.getType()==HitResult.Type.MISS,eye.distanceTo(hit));
    }
    public boolean remove(UUID id) {
        thread();
        Owned o=owned.remove(id);
        if(o==null) return false;
        removed.put(id,o.entity.position());
        o.entity.clearMarks();
        o.entity.discard();
        return true;
    }
    public void close() {
        thread();
        if(closed) return;
        for(var p:List.copyOf(modified.keySet()))reset(p);
        if(match!=null)match.tools.area=null;
        online.clear();removed.clear();frozen.clear();
        for(Owned o:owned.values()){o.entity.clearMarks();o.entity.discard();}
        owned.clear();
        budget.release(limit);
        closed=true;
    }
}
