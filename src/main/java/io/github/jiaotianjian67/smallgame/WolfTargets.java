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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.fish.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Server-thread adapter. Only owns entities created by this instance, never by name. */
final class WolfTargets implements AutoCloseable, CaptureRound.World, CaptureTools.Area {
    private static final class Marks {
        private EntityDataAccessor<Byte> flags;
        private Mob animal;
        private int glow,color=-1,lastParticle=-10;
        private final Set<ServerPlayer> tracking=new HashSet<>();
        private final Map<ServerPlayer,Byte> marked=new HashMap<>();
        void mark(ServerPlayer viewer,boolean show){
            if(!tracking.contains(viewer) || (!show && !marked.containsKey(viewer)))return;
            byte flags=animal.getEntityData().get(this.flags);
            if(show){
                byte visible=(byte)(flags | glow);
                if(Objects.equals(marked.put(viewer,visible),visible))return;
                flags=visible;
            }else if(marked.remove(viewer)==null)return;
            viewer.connection.send(new ClientboundSetEntityDataPacket(animal.getId(),
                    List.of(SynchedEntityData.DataValue.create(this.flags,flags))));
        }
        void clearMarks(){
            for(var player:List.copyOf(marked.keySet()))mark(player,false);
        }
    }
    private static Mob fish(ServerLevel level,String variant){
        return switch(variant){
            case "cod" -> new Cod(EntityType.COD,level){
                @Override public boolean shouldBeSaved(){return false;}
                @Override public boolean canUsePortal(boolean passengers){return false;}
                @Override protected void handleAirSupply(ServerLevel world,int air){setAirSupply(getMaxAirSupply());}
                @Override public void aiStep(){} // controlled motion only, no autonomous flop or sting
                @Override public InteractionResult mobInteract(Player p,InteractionHand h){return InteractionResult.FAIL;}
            };
            case "salmon" -> new Salmon(EntityType.SALMON,level){
                @Override public boolean shouldBeSaved(){return false;}
                @Override public boolean canUsePortal(boolean passengers){return false;}
                @Override protected void handleAirSupply(ServerLevel world,int air){setAirSupply(getMaxAirSupply());}
                @Override public void aiStep(){} // controlled motion only, no autonomous flop or sting
                @Override public InteractionResult mobInteract(Player p,InteractionHand h){return InteractionResult.FAIL;}
            };
            case "tropical_fish" -> new TropicalFish(EntityType.TROPICAL_FISH,level){
                @Override public boolean shouldBeSaved(){return false;}
                @Override public boolean canUsePortal(boolean passengers){return false;}
                @Override protected void handleAirSupply(ServerLevel world,int air){setAirSupply(getMaxAirSupply());}
                @Override public void aiStep(){} // controlled motion only, no autonomous flop or sting
                @Override public InteractionResult mobInteract(Player p,InteractionHand h){return InteractionResult.FAIL;}
            };
            case "pufferfish" -> new Pufferfish(EntityType.PUFFERFISH,level){
                @Override public boolean shouldBeSaved(){return false;}
                @Override public boolean canUsePortal(boolean passengers){return false;}
                @Override protected void handleAirSupply(ServerLevel world,int air){setAirSupply(getMaxAirSupply());}
                @Override public void aiStep(){} // controlled motion only, no autonomous flop or sting
                @Override public InteractionResult mobInteract(Player p,InteractionHand h){return InteractionResult.FAIL;}
                @Override public void playerTouch(Player p){}
            };
            default -> throw new IllegalArgumentException("未知鱼种");
        };
    }
    private static final class TemporaryWolf extends Wolf {
        private final Marks marks;
        TemporaryWolf(ServerLevel level,Marks marks){
            super(EntityType.WOLF,level);
            this.marks=marks;
            marks.flags=DATA_SHARED_FLAGS_ID;
            marks.glow=1<<FLAG_GLOWING;
        }
        @Override public void startSeenByPlayer(ServerPlayer viewer){
            super.startSeenByPlayer(viewer);
            marks.tracking.add(viewer);
        }
        @Override public void stopSeenByPlayer(ServerPlayer viewer){
            marks.tracking.remove(viewer);
            marks.marked.remove(viewer);
            super.stopSeenByPlayer(viewer);
        }
        @Override public boolean shouldBeSaved(){return false;}
        @Override public boolean canUsePortal(boolean passengers){return false;}
        @Override public boolean isFood(net.minecraft.world.item.ItemStack item){return false;}
        @Override public boolean canMate(net.minecraft.world.entity.animal.Animal other){return false;}
        @Override public net.minecraft.world.InteractionResult mobInteract(net.minecraft.world.entity.player.Player player,
                net.minecraft.world.InteractionHand hand){return net.minecraft.world.InteractionResult.FAIL;}
    }
    private static final class TemporaryCat extends Cat {
        private final Marks marks;
        TemporaryCat(ServerLevel level,Marks marks){
            super(EntityType.CAT,level);
            this.marks=marks;
            marks.flags=DATA_SHARED_FLAGS_ID;
            marks.glow=1<<FLAG_GLOWING;
        }
        @Override public void startSeenByPlayer(ServerPlayer viewer){
            super.startSeenByPlayer(viewer);
            marks.tracking.add(viewer);
        }
        @Override public void stopSeenByPlayer(ServerPlayer viewer){
            marks.tracking.remove(viewer);
            marks.marked.remove(viewer);
            super.stopSeenByPlayer(viewer);
        }
        @Override public boolean shouldBeSaved(){return false;}
        @Override public boolean canUsePortal(boolean passengers){return false;}
        @Override public boolean isFood(net.minecraft.world.item.ItemStack item){return false;}
        @Override public boolean canMate(net.minecraft.world.entity.animal.Animal other){return false;}
        @Override public net.minecraft.world.InteractionResult mobInteract(net.minecraft.world.entity.player.Player player,
                net.minecraft.world.InteractionHand hand){return net.minecraft.world.InteractionResult.FAIL;}
    }
    private static final class TemporaryFox extends Fox {
        private final Marks marks;
        TemporaryFox(ServerLevel level,Marks marks){
            super(EntityType.FOX,level);
            this.marks=marks;
            marks.flags=DATA_SHARED_FLAGS_ID;
            marks.glow=1<<FLAG_GLOWING;
        }
        @Override public void startSeenByPlayer(ServerPlayer viewer){
            super.startSeenByPlayer(viewer);
            marks.tracking.add(viewer);
        }
        @Override public void stopSeenByPlayer(ServerPlayer viewer){
            marks.tracking.remove(viewer);
            marks.marked.remove(viewer);
            super.stopSeenByPlayer(viewer);
        }
        @Override public boolean canHoldItem(net.minecraft.world.item.ItemStack item){return false;}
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
    static final class Condition {
        int freezeEnd,fireEnd,damage;
        final int[] slowEnds=new int[81];
        void add(int tick,TargetMatch.Status effect){
            int end=tick+effect.ticks();
            if(effect.kind().equals("fire"))fireEnd=Math.max(fireEnd,end);
            else freezeEnd=Math.max(freezeEnd,end);
            int slow=effect.slowPercent();
            slowEnds[slow]=Math.max(slowEnds[slow],end);
            damage=Math.min(1280,damage+effect.damage());
        }
        int slow(int tick){
            for(int i=80;i>0;i--)if(slowEnds[i]>tick)return i;
            return 0;
        }
        float drain(float hp){
            float result=Math.min(hp,Math.max(1,hp-damage));
            damage=0;
            return result;
        }
        boolean active(int tick){return fireEnd>tick||freezeEnd>tick;}
    }
    private final Map<ServerPlayer,Condition> conditions=new HashMap<>();
    private final Map<ServerPlayer,Integer> modified=new HashMap<>();
    private TargetMatch match;
    private int now;
    private int bursts;
    private final BitSet sounded=new BitSet(16);
    static boolean firstSound(BitSet sounded,int seat){
        if(sounded.get(seat))return false;
        sounded.set(seat);
        return true;
    }
    private int particleCursor;
    private void particles(){
        if(owned.isEmpty())return;
        var targets=List.copyOf(owned.values());
        int sent=0;
        for(int i=0;i<targets.size()&&sent<8;i++){
            particleCursor%=targets.size();
            var o=targets.get(particleCursor++);
            var m=o.marks;
            if(m.color<0||now-m.lastParticle<10||m.tracking.isEmpty())continue;
            var v=o.entity.position();
            var packet=new ClientboundLevelParticlesPacket(new DustParticleOptions(m.color,.65f),
                false,false,v.x,v.y+o.entity.getBbHeight(),v.z,.08f,.05f,.08f,0,1);
            for(var viewer:online.values())if(m.tracking.contains(viewer)&&viewer.distanceToSqr(v)<=256)
                viewer.connection.send(packet);
            m.lastParticle=now;
            sent++;
        }
    }
    Room audience;
    private final Map<UUID,FlightDisplay> beacons=new HashMap<>();
    private void highlights(){
        for(var entry:owned.entrySet()){
            var wolf=entry.getValue().marks;
            if(!wolf.marked.isEmpty())for(var viewer:List.copyOf(wolf.marked.keySet()))
                if(!online.containsValue(viewer))wolf.mark(viewer,false);
            boolean rare=match.rare(entry.getKey());
            if(rare&&audience!=null&&now%4==0){
                var at=wolf.animal.position().add(0,wolf.animal.getBbHeight(),0);
                var beam=beacons.get(entry.getKey());
                if(beam==null)beacons.put(entry.getKey(),new FlightDisplay(audience,at,"rare",10));
                else beam.move(audience,at);
                if(now%12==0)for(var viewer:online.values())if(viewer.distanceToSqr(at)<2304)
                    viewer.level().sendParticles(viewer,net.minecraft.core.particles.ParticleTypes.END_ROD,false,false,at.x,at.y,at.z,2,.22,.2,.22,.01);
            }
            online.forEach((seat,viewer)->wolf.mark(viewer,
                    rare||match.tools.highlight(seat,now,false,viewer.distanceToSqr(wolf.animal))));
        }
    }
    void prepare(TargetMatch targets,int tick,Collection<ServerPlayer> players){
        thread();
        for(var player:online.values())if(!players.contains(player))reset(player);
        match=targets;
        now=tick;
        match.tools.area=this;
        bursts=0;
        sounded.clear();
        removed.clear();
        online.clear();
        for(var player:players){
            online.put(match.seats.indexOf(player.getUUID()),player);
            if(match.settings.reachTenths()>30&&extended.add(player))
                HolderDisplay.reach(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE),match.settings.reachTenths());
        }
        for(var player:List.copyOf(modified.keySet()))if(!players.contains(player))reset(player);
    }
    private final Set<ServerPlayer> extended=new HashSet<>();
    private final TargetBoxes boxes=new TargetBoxes();
    UUID resolve(ServerPlayer player,int entityId){
        var actual=level.getEntity(entityId);
        return actual==null?boxes.resolve(player,entityId):actual.getUUID();
    }
    private void clearCondition(ServerPlayer p){
        if(conditions.remove(p)==null)return;
        p.clearFire();
        p.setSharedFlagOnFire(false);
        p.setTicksFrozen(0);
    }
    void reset(ServerPlayer player){
        clearCondition(player);
        boxes.detach(player);
        if(extended.remove(player))HolderDisplay.reach(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE),0);
        for(var o:owned.values())o.marks.mark(player,false);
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
            if(o.until<=now || !o.entity.isAlive() || o.entity.level()!=level || !validRoad(o.entity))continue;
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
    public void status(int seat,TargetMatch.Status effect){
        thread();
        var p=online.get(seat);
        if(p!=null&&p.isAlive())conditions.computeIfAbsent(p,k->new Condition()).add(now,effect);
    }
    public void feedback(UUID target,int seat,String theme){
        thread();
        var at=removed.get(target);
        var source=online.get(seat);
        if(at==null||source==null)return;
        int color=switch(theme){
            case "ice"->0x62dfff;case "bomb"->0xf44336;case "fast"->0x22eecc;
            case "gold"->0xffbf00;case "lucky"->0x88ee66;case "giant"->0x9444ee;
            case "baby"->0xff99bb;case "rainbow"->0xff44dd;default->0xffffff;
        };
        var sound=switch(theme){
            case "ice"->net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT;
            case "bomb"->net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS;
            case "gold","lucky","rainbow"->net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME;
            default->net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING;
        };
        float pitch=switch(theme){
            case "bomb","giant"->.6f;case "ice","lucky"->.85f;case "gold","baby"->1.5f;
            case "rainbow","fast"->1.8f;default->1.1f;
        };
        if(firstSound(sounded,seat))source.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(sound,
            net.minecraft.sounds.SoundSource.PLAYERS,at.x,at.y,at.z,.8f,pitch,now));
        for(var effect:List.<net.minecraft.core.particles.ParticleOptions>of(ParticleTypes.POOF,ParticleTypes.CRIT,new DustParticleOptions(color,.85f))){
            var packet=new ClientboundLevelParticlesPacket(effect,false,false,at.x,at.y+.5,at.z,.2f,.22f,.2f,.03f,4);
            for(var viewer:online.values())if(viewer.distanceToSqr(at)<=256)viewer.connection.send(packet);
        }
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
            var state=conditions.get(p);
            int slow=match.tools.slow[i]>now?40:0;
            if(state!=null){
                if(!state.active(now))clearCondition(p);
                else{
                    if(state.damage>0&&p.isAlive())p.setHealth(state.drain(p.getHealth()));
                    p.setTicksFrozen(state.freezeEnd>now?p.getTicksRequiredToFreeze():0);
                    p.setRemainingFireTicks(Math.max(0,state.fireEnd-now));
                    p.setSharedFlagOnFire(state.fireEnd>now);
                    slow=Math.max(slow,state.slow(now));
                }
            }
            int percent=slow>0?-slow:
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

    void moveTargets(Collection<ServerPlayer> players){
        thread();
        syncSpeed();
        for(var target:owned.values())if(target.entity instanceof Chicken||target.entity instanceof AbstractFish){
            var marks=target.marks;
            marks.tracking.clear();
            marks.tracking.addAll(net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(target.entity));
            marks.marked.keySet().retainAll(marks.tracking);
        }
        highlights();
        particles();
        frozen.entrySet().removeIf(e->e.getValue()<=now || !owned.containsKey(e.getKey()));
        for(UUID id:frozen.keySet())owned.get(id).entity.setDeltaMovement(Vec3.ZERO);
        if(owned.isEmpty())return;
        var threats=players.stream().map(p->p.blockPosition().subtract(base))
                .map(p->new Pos(p.getX(),0,p.getZ())).toList();
        var busy=new HashSet<>(threats);
        for(var o:owned.values())busy.add(local(o.entity));
        routes=8;
        var order=new java.util.ArrayList<>(owned.values());
        if(match.settings.wander()&&order.size()>8){
            routeOffset=Math.floorMod(routeOffset,order.size());
            java.util.Collections.rotate(order,-routeOffset);
            routeOffset=(routeOffset+8)%order.size();
        }
        for(var o:order){
            boolean held=frozen.containsKey(o.entity.getUUID());
            if(o.flight!=null&&o.flight.airborne){
                advanceJump(o,held);
                busy.add(local(o.entity));
            }else if(!held)walk(o,busy,threats);
            if(match.settings.pickPercent()>100)boxes.sync(o.entity,match.settings.pickPercent(),players,o.marks.tracking);
        }
    }
    private int routes,routeOffset;
    private static final class Flight {
        final Random jumps;
        int nextHop;
        boolean hop(int tick){
            if(nextHop>tick)return false;
            boolean due=nextHop!=0;
            nextHop=tick+40+jumps.nextInt(51);
            return due;
        }
        final TargetRules.Pace pace;
        boolean airborne;
        int start;
        Vec3 origin,travel;
        double rise;
        Flight(long seed){pace=new TargetRules.Pace(seed);jumps=new Random(seed);}
    }
    private record Owned(Mob entity,Marks marks,int until,double speed,TargetRules.Walk path,Flight flight) {}
    private boolean jump(Owned o,Vec3 travel){
        var w=o.entity;
        var box=w.getBoundingBox();
        // Check the full swept volume, including clearance for scaled targets.
        if(!level.noCollision(w,box.expandTowards(travel).expandTowards(0,.6,0))
            ||level.noCollision(w,box.move(travel).move(0,-.05,0)))return false;
        return startJump(o,travel,0);
    }
    private boolean startJump(Owned o,Vec3 travel,double rise){
        var w=o.entity;
        var f=o.flight;
        f.rise=rise;
        f.airborne=true;
        f.start=now;
        f.origin=w.position();
        f.travel=travel;
        w.setNoGravity(true);
        advanceJump(o,false);
        return true;
    }
    private void advanceJump(Owned o,boolean held){
        var w=o.entity;
        var f=o.flight;
        int age=Math.min(6,now-f.start+1);
        Vec3 next=f.origin.add(f.travel.scale(TargetRules.Pace.progress(age,f.rise)))
            .add(0,TargetRules.Pace.elevation(age,f.rise),0);
        Vec3 delta=next.subtract(w.position());
        if(held||delta.horizontalDistanceSqr()>.42*.42+1e-9||!level.noCollision(w,w.getBoundingBox().expandTowards(delta))){
            age=6;
            delta=new Vec3(0,Math.min(f.origin.y,f.origin.y+f.rise)-w.getY(),0);
        }
        w.setDeltaMovement(Vec3.ZERO);
        w.move(net.minecraft.world.entity.MoverType.SELF,delta);
        if(age==6){
            f.airborne=false;
            w.setNoGravity(false);
            w.resetFallDistance();
            o.path.goal=null;
        }
    }
    private final Map<UUID,Owned> owned=new LinkedHashMap<>();
    private final ServerLevel level;
    private final BlockPos base;
    private final EnclosedLayout layout;
    private final TargetRules.Budget budget;
    private final int limit;
    private boolean closed;
    private int tick=-1,spawned;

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
    private boolean terrain(){return match!=null&&match.settings.terrainWalk();}
    private boolean validRoad(Mob w){
        if(!terrain())return layout.roads.contains(local(w));
        double y=w.getY()-base.getY()-1;
        return y>=-.01&&y<=1.61&&layout.terrain.contains(local(w));
    }
    private Pos local(Mob w) {
        BlockPos p=w.blockPosition().subtract(base);
        return new Pos(p.getX(),terrain()?0:p.getY()-1,p.getZ());
    }
    public void begin(int now) {
        thread();
        if(closed || now<=tick) throw new IllegalStateException("目标时钟无效");
        tick=now;
        spawned=0;
        owned.values().removeIf(o->{
            Mob w=o.entity;
            if(o.until>now && w.isAlive() && w.level()==level && validRoad(w)) return false;
            var beam=beacons.remove(w.getUUID());if(beam!=null)beam.clear();
            o.marks.clearMarks();
            w.discard();
            return true;
        });
    }
    public boolean present(UUID id){thread();return owned.containsKey(id);}
    public UUID spawn(CaptureRound.Spawn request,int expiry) {
        Pos tile=request.tile();
        String name=request.name();
        boolean baby=request.nativeBaby();
        int duration=expiry-tick;
        thread();
        if(name.isBlank() || name.codePointCount(0,name.length())>32 || name.codePoints().anyMatch(Character::isISOControl)
                || duration<1 || duration>1800) throw new IllegalArgumentException("targets 名称或寿命无效");
        if(tick<0 || closed || spawned>=4 || owned.size()>=limit || !layout.roads.contains(tile)) return null;
        BlockPos p=base.offset(tile.x(),1,tile.z());
        if(!level.hasChunkAt(p) || !level.getBlockState(p.below()).isCollisionShapeFullBlock(level,p.below())) return null;
        if(layout.mapped){
            var ground=level.getBlockState(p.below());
            if(!ground.is(net.minecraft.world.level.block.Blocks.STONE)&&!ground.is(net.minecraft.world.level.block.Blocks.STONE_BRICKS))return null;
        }
        var marks=new Marks();
        var look=request.look();
        Mob w=switch(look==null?"minecraft:wolf":look.entity()){
            case "minecraft:fish"->fish(level,look.variant());
            case "minecraft:chicken"->{
                var chicken=new Chicken(EntityType.CHICKEN,level){
                    @Override public boolean shouldBeSaved(){return false;}
                    @Override public boolean canUsePortal(boolean passengers){return false;}
                    @Override public void aiStep(){eggTime=Integer.MAX_VALUE;super.aiStep();}
                    @Override public boolean isFood(net.minecraft.world.item.ItemStack item){return false;}
                    @Override public boolean canMate(net.minecraft.world.entity.animal.Animal other){return false;}
                    @Override public InteractionResult mobInteract(Player p,InteractionHand h){return InteractionResult.FAIL;}
                };
                var key=ResourceKey.create(Registries.CHICKEN_VARIANT,Identifier.parse("minecraft:"+look.variant()));
                chicken.setVariant(level.registryAccess().lookupOrThrow(Registries.CHICKEN_VARIANT).getOrThrow(key));
                yield chicken;
            }
            case "minecraft:cat"->{
                var cat=new TemporaryCat(level,marks);
                var key=ResourceKey.create(Registries.CAT_VARIANT,Identifier.parse("minecraft:"+look.variant()));
                cat.setComponent(DataComponents.CAT_VARIANT,level.registryAccess().lookupOrThrow(Registries.CAT_VARIANT).getOrThrow(key));
                yield cat;
            }
            case "minecraft:fox"->{
                var fox=new TemporaryFox(level,marks);
                fox.setComponent(DataComponents.FOX_VARIANT,look.variant().equals("snow")?Fox.Variant.SNOW:Fox.Variant.RED);
                yield fox;
            }
            case "minecraft:wolf"->new TemporaryWolf(level,marks);
            default->throw new IllegalArgumentException("未知受控目标");
        };
        marks.animal=w;
        if(look!=null&&look.particle())marks.color=look.color();
        w.setCanPickUpLoot(false);
        w.setNoAi(true);
        w.setInvulnerable(true);
        if(w instanceof Chicken||w instanceof AbstractFish){
            marks.flags=io.github.jiaotianjian67.smallgame.mixin.EntityFlags.smallgameFlags();
            marks.glow=64;
        }else w.setBaby(baby);
        if(request.entityScale()!=1)w.getAttribute(Attributes.SCALE).setBaseValue(request.entityScale());
        var title=Component.literal(name);
        if(look!=null&&look.color()>=0)title.withColor(look.color());
        w.setCustomName(title);
        w.setCustomNameVisible(true);
        w.setPos(p.getX()+0.5,p.getY(),p.getZ()+0.5);
        if(!level.noCollision(w) || !level.getEntities(w,w.getBoundingBox()).isEmpty()) return null;
        if(request.armorColor()>=0){
            var armor=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WOLF_ARMOR);
            armor.set(net.minecraft.core.component.DataComponents.DYED_COLOR,
                new net.minecraft.world.item.component.DyedItemColor(request.armorColor()));
            var slot=net.minecraft.world.entity.EquipmentSlot.BODY;
            w.setItemSlot(slot,armor);
            w.setDropChance(slot,0f);
        }
        if(!level.addFreshEntity(w)) return null;
        owned.put(w.getUUID(),new Owned(w,marks,expiry,0.16*request.speedPercent()/100.0,new TargetRules.Walk(w.getUUID().getLeastSignificantBits()),
            w instanceof AbstractFish||request.agile()||match!=null&&match.settings.wander()?new Flight(w.getUUID().getMostSignificantBits()):null));
        spawned++;
        return w.getUUID();
    }
    // CaptureRound has already accepted this tick's requests. Only survivors move.
    private boolean climb(Owned o,Vec3 travel){
        var mob=o.entity;
        var box=mob.getBoundingBox();
        var end=box.move(travel);
        double top=Double.NEGATIVE_INFINITY;
        var probe=new net.minecraft.world.phys.AABB(end.minX+.001,end.minY-1.01,end.minZ+.001,end.maxX-.001,end.minY+1.01,end.maxZ-.001);
        for(var shape:level.getBlockCollisions(mob,probe))
            top=Math.max(top,shape.max(net.minecraft.core.Direction.Axis.Y));
        double rise=top-end.minY;
        if(!Double.isFinite(rise)||Math.abs(rise)>1.00001||Math.abs(rise)<.001||top<base.getY()+1||top>base.getY()+2)return false;
        double high=Math.max(0,rise)+.11;
        if(!level.noCollision(mob,box.expandTowards(0,high,0))
            ||!level.noCollision(mob,box.move(0,high,0).expandTowards(travel))
            ||!level.noCollision(mob,end.move(0,rise,0).expandTowards(0,high-rise,0)))return false;
        return startJump(o,travel,rise);
    }
    private void walk(Owned o,Set<Pos> busy,List<Pos> threats){
        var w=o.entity;
        var path=o.path;
        var here=local(w);
        w.setDeltaMovement(Vec3.ZERO);
        Pos lure=null;
        boolean near=false,aimed=false;
        for(var entry:online.entrySet()){
            var p=entry.getValue();
            double d2=p.distanceToSqr(w);
            if(d2>36)continue;
            if(match.tools.active(entry.getKey(),CaptureTools.Item.FOOD,now)){
                lure=new Pos(p.getBlockX()-base.getX(),0,p.getBlockZ()-base.getZ());break;
            }
            near=true;
            if(d2<=10&&!aimed&&now>=path.nextRoll){
                var ray=aim(entry.getKey(),p,w.getUUID(),CaptureRound.Button.ATTACK,false);
                aimed=ray!=null&&ray.visible();
            }
        }
        boolean evade=false;
        if(lure!=null){path.boost=0;if(here.equals(lure))return;}
        else evade=path.dodge(now,aimed);
        if(terrain()&&near&&lure==null&&now>=path.until-10&&routes>0)path.goal=null;
        if(evade&&o.flight!=null)path.goal=null;
        if(path.goal==null||now>=path.until||lure!=null){
            if(match.settings.wander()&&routes==0){
                if(path.goal==null)return;
            }else{
                routes--;
                var roads=terrain()?(w.getBbWidth()>1?layout.wideTerrain:layout.terrain):(w.getBbWidth()>1?layout.wide:layout.roads);
                path.choose(roads,here,busy,threats,lure,match.settings.wander());
            }
            path.until=now+18;
        }
        var goal=path.goal;
        if(!level.hasChunkAt(base.offset(goal.x(),1,goal.z())))return;
        double dx=base.getX()+goal.x()+.5-w.getX(),dz=base.getZ()+goal.z()+.5-w.getZ();
        double length=Math.hypot(dx,dz);
        if(length<.001){path.goal=null;return;}
        double speed=o.speed*(match.tools.event.equals("fast")?1.5:1);
        if(o.flight!=null)speed*=o.flight.pace.scale(now);
        double step=Math.min(length,Math.min(.42,speed*(now<path.boost?1.85:near||lure!=null?1:o.flight==null?.6:.85)));
        var delta=new Vec3(dx*step/length,0,dz*step/length);
        var box=w.getBoundingBox().move(delta);
        if(!level.noCollision(w,box)||level.noCollision(w,box.move(0,-.05,0))){
            if(terrain()&&o.flight!=null&&climb(o,delta.scale(Math.min(1.2,length)/step))){
                busy.add(goal);return;
            }
            path.blocked=goal;path.goal=null;return;
        }
        float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
        w.setYRot(net.minecraft.util.Mth.approachDegrees(w.getYRot(),yaw,40));
        w.setYHeadRot(w.getYRot());w.setYBodyRot(w.getYRot());
        boolean hop=o.flight!=null&&lure==null&&(w instanceof AbstractFish?(now+w.getId())%12==0:match.settings.wander()&&o.flight.hop(now));
        if((evade||hop)&&o.flight!=null&&jump(o,delta.scale(Math.min(6,length/step)))){
            busy.add(goal);
            return;
        }
        w.move(net.minecraft.world.entity.MoverType.SELF,delta);
        busy.add(goal);
        if(step>=length)path.goal=null;
    }
    CaptureRound.Request aim(int seat,ServerPlayer player,UUID id,CaptureRound.Button button) {
        return aim(seat,player,id,button,true);
    }
    private CaptureRound.Request aim(int seat,ServerPlayer player,UUID id,CaptureRound.Button button,boolean capture) {
        thread();
        Owned o=owned.get(id);
        if(o==null || !o.entity.isAlive() || o.entity.level()!=level || player.level()!=level
                || !player.isAlive() || player.isSpectator() || !player.getMainHandItem().isEmpty()) return null;
        var eye=player.getEyePosition();
        var box=o.entity.getBoundingBox();
        double range=capture?Math.max(3,match.settings.reachTenths()/10.0):3;
        if(capture)box=TargetBoxes.expand(box,match.settings.pickPercent());
        var hit=box.contains(eye)?eye:box.clip(eye,eye.add(player.getViewVector(1).scale(range+1e-6))).orElse(null);
        if(hit==null||eye.distanceTo(hit)>range)return null;
        if(capture&&match.settings.pickPercent()>100&&level.clip(new ClipContext(eye,o.entity.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()!=HitResult.Type.MISS)return null;
        var ray=level.clip(new ClipContext(eye,hit,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        return new CaptureRound.Request(seat,id,button,true,ray.getType()==HitResult.Type.MISS,eye.distanceTo(hit));
    }
    public boolean remove(UUID id) {
        thread();
        Owned o=owned.remove(id);
        if(o==null) return false;
        var beam=beacons.remove(id);if(beam!=null)beam.clear();
        boxes.remove(id);
        removed.put(id,o.entity.position());
        o.marks.clearMarks();
        o.entity.discard();
        return true;
    }
    public void close() {
        thread();
        if(closed) return;
        for(var p:List.copyOf(conditions.keySet()))reset(p);
        for(var p:List.copyOf(modified.keySet()))reset(p);
        for(var p:List.copyOf(extended))reset(p);
        beacons.values().forEach(FlightDisplay::clear);beacons.clear();
        boxes.clear();
        if(match!=null)match.tools.area=null;
        online.clear();removed.clear();frozen.clear();
        for(Owned o:owned.values()){o.marks.clearMarks();o.entity.discard();}
        owned.clear();
        budget.release(limit);
        closed=true;
    }
}
