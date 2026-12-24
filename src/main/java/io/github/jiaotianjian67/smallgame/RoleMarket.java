package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.mixin.EntityFlags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.RoleShop.Good;

/** One server-thread lease. No player inventory or vanilla villager offers are used. */
final class RoleMarket {
    private static final Identifier BOOST=Identifier.parse("smallgame:market_speed");
    private final RoleRuntime run;
    private final RoleRound round;
    private final Random random=new Random();
    private final Map<Integer,MerchantNpc> sellers=new HashMap<>();
    private final Map<UUID,Long> boost=new HashMap<>(),hidden=new HashMap<>(),radar=new HashMap<>(),blind=new HashMap<>();
    private final Map<UUID,Long> next=new HashMap<>();
    private final List<Cloud> clouds=new ArrayList<>();
    private final Set<Pair> marked=new HashSet<>();
    private record Pair(UUID viewer,UUID target){}
    private record Cloud(Vec3 at,long end){}
    private boolean closed;
    // Private, non-persistent loading only. A room never requests a simulation or forced ticket.
    private static final TicketType MARKET=new TicketType(18001L,TicketType.FLAG_LOADING);
    private final Map<ChunkPos,Integer> pins=new HashMap<>();
    private final MarketQueue<BlockPos> queue;
    private final Set<BlockPos> gold;
    private final List<Direction> dirs=new ArrayList<>(List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST));
    private final class MerchantNpc extends Villager {
        final List<Good> offers;
        MerchantNpc(ServerLevel level,List<Good> offers){
            super(EntityType.VILLAGER,level);
            this.offers=offers;
            setNoAi(true);setInvulnerable(true);setSilent(true);setNoGravity(true);
            setCustomName(Component.literal("金锭商人 · 右键交易"));
            setCustomNameVisible(true);
        }
        @Override public boolean canUsePortal(boolean passengers){return false;}
        @Override public boolean shouldBeSaved(){return false;}
        @Override public boolean isPushable(){return false;}
        @Override public InteractionResult mobInteract(Player p,InteractionHand hand){return InteractionResult.FAIL;}
    }
    RoleMarket(RoleRuntime run,List<BlockPos> points){
        this.run=run;round=run.round;
        int goal=random.nextInt(round.shop.min(),round.shop.max()+1);
        gold=Set.copyOf(points);
        queue=new MarketQueue<>(goal,points);
    }
    private ChunkPos chunk(BlockPos point){return ChunkPos.containing(run.center.offset(point));}
    private void pin(BlockPos point){
        var key=chunk(point);
        if(pins.merge(key,1,Integer::sum)==1)run.world.getChunkSource().addTicketWithRadius(MARKET,key,1);
    }
    private void release(BlockPos point){
        var key=chunk(point);
        if(pins.computeIfPresent(key,(k,n)->n==1?null:n-1)==null)
            run.world.getChunkSource().removeTicketWithRadius(MARKET,key,1);
    }
    private boolean loaded(BlockPos floor){
        var key=ChunkPos.containing(floor);
        return run.world.getChunkSource().getChunkNow(key.x(),key.z())!=null&&run.world.areEntitiesLoaded(key.pack());
    }
    private boolean ready(BlockPos q){
        var block=run.center.offset(q);
        if(!loaded(block))return false;
        for(var direction:dirs)if(!loaded(block.relative(direction,2)))return false;
        return true;
    }
    private boolean place(BlockPos q){
        var block=run.center.offset(q);
        if(run.world.getBlockState(block)!=run.room.copy.blocks().get(q))return false;
        Collections.shuffle(dirs,random);
        for(var dir:dirs){
            var floor=block.relative(dir,2);
            var local=q.relative(dir,2);
            if(!safe(floor)||!Arenas.safe(run.world,block.relative(dir))||gold.contains(local)
                ||run.room.copy.starts().stream().anyMatch(s->s.distSqr(local)<4)
                ||sellers.values().stream().anyMatch(v->v.blockPosition().distSqr(floor)<25))continue;
            var npc=new MerchantNpc(run.world,round.shop.offers(random));
            npc.setPos(Vec3.atBottomCenterOf(floor.above()));
            if(!run.world.addFreshEntity(npc))continue;
            sellers.put(npc.getId(),npc);return true;
        }
        return false;
    }
    private boolean safe(BlockPos floor){
        var rel=floor.subtract(run.center);
        var b=run.room.copy.wet().bounds;
        return run.world.hasChunkAt(floor)&&run.room.copy.within(rel.getX(),rel.getZ())
            &&rel.getY()>=b.low().getY()&&rel.getY()<=b.high().getY()
            &&run.room.copy.markers().zones().stream().noneMatch(z->z.kind()==MapMarkers.Area.EXCLUDE&&z.contains(rel))
            &&Arenas.safe(run.world,floor)&&run.world.getFluidState(floor).isEmpty()
            &&run.world.getEntities(null,new AABB(floor.above()).expandTowards(0,1,0)).isEmpty();
    }
    static ItemStack icon(Good item,String suffix){
        var stack=new ItemStack(switch(item){
            case SPEED->Items.SUGAR;case INVISIBLE->Items.POTION;case SMOKE->Items.GUNPOWDER;
            case FLASH->Items.GLOWSTONE_DUST;case PEARL->Items.ENDER_PEARL;case RADAR->Items.COMPASS;
            case CHARM->Items.TOTEM_OF_UNDYING;case BOX->Items.CHEST;
        });
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+item.label+" · "+suffix));
        return stack;
    }
    private boolean active(ServerPlayer p){
        return !closed&&round.active()&&!p.isSpectator()&&run.player(p.getUUID())==p&&MatchItems.present(run.room,p.getUUID());
    }
    private boolean near(ServerPlayer p,MerchantNpc npc){
        return active(p)&&npc.isAlive()&&sellers.get(npc.getId())==npc&&p.distanceToSqr(npc)<=16
            &&p.isWithinEntityInteractionRange(npc.getBoundingBox(),0)&&p.hasLineOfSight(npc);
    }
    boolean open(ServerPlayer p,int id){
        var npc=sellers.get(id);
        if(npc==null)return false;
        if(near(p,npc)&&p.containerMenu==p.inventoryMenu){
            var bar=SmallGame.live.sessions.get(p.getUUID()).bar;
            try{p.openMenu(new SimpleMenuProvider((window,inv,who)->{
                bar.opening=window;
                return new Menu(window,p,npc);
            },Component.literal("金锭商人 · 左键购买")));}
            finally{bar.opening=-1;}
        }
        return true;
    }
    final class Menu extends ChestMenu {
        private final MerchantNpc seller;
        private final ServerPlayer owner;
        private boolean used;
        Menu(int id,ServerPlayer p,MerchantNpc npc){
            super(MenuType.GENERIC_9x1,id,p.getInventory(),new SimpleContainer(9),1);
            seller=npc;owner=p;
            for(int i=0;i<3;i++){
                var good=npc.offers.get(i);
                getSlot(2+2*i).set(icon(good,round.shop.prices().get(good)+" 金"));
            }
        }
        @Override public boolean stillValid(Player p){return p==owner&&!used&&near(owner,seller);}
        @Override public void clicked(int slot,int button,ContainerInput type,Player p){}
        @Override public ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
        void buy(ServerPlayer p,ServerboundContainerClickPacket packet){
            int slot=packet.slotNum();
            if(!stillValid(p)||p.containerMenu!=this||packet.containerId()!=containerId||packet.stateId()!=getStateId()
                ||!getCarried().isEmpty()||packet.buttonNum()!=0||packet.containerInput()!=ContainerInput.PICKUP
                ||slot<2||slot>6||slot%2!=0){sendAllDataToRemote();return;}
            used=true;
            var item=seller.offers.get(slot/2-1);
            boolean paid=round.buy(p.getUUID(),item);
            Feel.personal(p,paid?Feel.Event.PURCHASE:Feel.Event.FAILED);
            p.closeContainer();
            p.sendSystemMessage(Component.literal(paid?"已购买"+item.label+" · 余额 "+round.gold(p.getUUID()):"购买失败，请检查余额和三个道具槽"));
            SmallGame.live.display(p);
        }
    }
    void use(ServerPlayer p){
        int slot=p.getInventory().getSelectedSlot();
        int i=switch(slot){case 2->0;case 3->1;case 5->2;default->-1;};
        var id=p.getUUID();
        if(i<0||!active(p)||p.containerMenu!=p.inventoryMenu||round.tick<next.getOrDefault(id,0L))return;
        if(round.consume(id,i,item->apply(p,item))){
            next.put(id,round.tick+10);SmallGame.live.display(p);
        }
    }
    private boolean apply(ServerPlayer p,Good item){
        var id=p.getUUID();
        switch(item){
            case SPEED->{boost.put(id,round.tick+100);speed(p,.4);}
            case INVISIBLE->hidden.put(id,round.tick+100);
            case SMOKE->{
                if(clouds.size()>=8)return false;
                clouds.add(new Cloud(p.position().add(0,1,0),round.tick+80));
            }
            case FLASH->{
                for(var other:run.room.members.keySet()){
                    var q=run.player(other);
                    if(q!=null&&q!=p&&active(q)&&q.distanceToSqr(p)<=64&&p.hasLineOfSight(q)&&!q.hasEffect(MobEffects.BLINDNESS)){
                        blind.put(other,round.tick+40);
                        q.connection.send(new ClientboundUpdateMobEffectPacket(q.getId(),new MobEffectInstance(MobEffects.BLINDNESS,40),true));
                    }
                }
            }
            case PEARL->{
                var starts=new ArrayList<>(run.room.copy.starts());Collections.shuffle(starts,random);
                for(var point:starts){
                    var b=run.center.offset(point);
                    if(!safe(b))continue;
                    Arenas.teleport(p,run.world,b.getX()+.5,b.getY()+1,b.getZ()+.5,p.getYRot(),p.getXRot());
                    return true;
                }
                return false;
            }
            case RADAR->radar.put(id,round.tick+60);
            case BOX,CHARM->{return false;}
        }
        return true;
    }
    private void speed(ServerPlayer p,double amount){
        MatchItems.modifier(p.getAttribute(Attributes.MOVEMENT_SPEED),BOOST,amount);
    }
    int flags(ServerPlayer viewer,ServerPlayer target){
        if(closed||viewer==target||!round.alive(target.getUUID())||!run.room.viewers().contains(viewer.getUUID()))return 0;
        return (hidden.getOrDefault(target.getUUID(),0L)>round.tick?32:0)
            |(radar.getOrDefault(viewer.getUUID(),0L)>round.tick&&viewer.distanceToSqr(target)<=256?64:0);
    }
    private void flags(Pair pair,int extra){
        var p=run.player(pair.viewer);var q=run.player(pair.target);
        if(p==null||q==null)return;
        var key=EntityFlags.smallgameFlags();
        p.connection.send(new ClientboundSetEntityDataPacket(q.getId(),List.of(DataValue.create(key,(byte)(q.getEntityData().get(key)|extra)))));
    }
    void tick(){
        if(closed)return;
        if(round.outcome!=RoleRound.Outcome.OPEN){close();return;}
        if(!queue.done()){
            queue.tick(round.tick,this::pin,this::ready,this::place,this::release);
            if(queue.done()&&queue.count()<round.shop.min())
                SmallGame.LOG.warn("安全交易点不足，实际启用 {} 个",queue.count());
        }
        if(!round.active())return;
        long now=round.tick;
        for(var id:List.copyOf(boost.keySet()))if(boost.get(id)<=now||!round.alive(id)){
            var p=run.player(id);if(p!=null)speed(p,0);boost.remove(id);
        }
        for(var id:List.copyOf(blind.keySet()))if(blind.get(id)<=now||!round.alive(id))clearBlind(id);
        if(now%5!=0&&!hidden.containsValue(now)&&!radar.containsValue(now))return;
        clouds.removeIf(c->c.end<=now);
        hidden.entrySet().removeIf(e->e.getValue()<=now||!round.alive(e.getKey()));
        radar.entrySet().removeIf(e->e.getValue()<=now||!round.alive(e.getKey()));
        var current=new HashSet<Pair>();
        for(var viewer:run.room.viewers()){
            var p=run.player(viewer);if(p==null)continue;
            for(var cloud:clouds)if(p.distanceToSqr(cloud.at)<1024)
                run.world.sendParticles(p,ParticleTypes.LARGE_SMOKE,false,false,cloud.at.x,cloud.at.y,cloud.at.z,90,1.6,.9,1.6,.01);
            if(hidden.isEmpty()&&!radar.containsKey(viewer))continue;
            for(var id:run.room.members.keySet()){
                var q=run.player(id);if(q==null||p==q||!round.alive(id))continue;
                int extra=flags(p,q);
                if(extra!=0){var pair=new Pair(viewer,id);flags(pair,extra);current.add(pair);}
            }
        }
        for(var pair:marked)if(!current.contains(pair))flags(pair,0);
        marked.clear();marked.addAll(current);
    }
    private void clearBlind(UUID id){
        var p=run.player(id);
        if(blind.remove(id)!=null&&p!=null&&!p.hasEffect(MobEffects.BLINDNESS))
            p.connection.send(new ClientboundRemoveMobEffectPacket(p.getId(),MobEffects.BLINDNESS));
    }
    void detach(ServerPlayer p){
        var id=p.getUUID();
        if(p.containerMenu instanceof Menu)p.closeContainer();
        if(boost.remove(id)!=null)speed(p,0);
        clearBlind(id);hidden.remove(id);radar.remove(id);
        marked.removeIf(pair->{
            if(!pair.viewer.equals(id)&&!pair.target.equals(id))return false;
            flags(pair,0);return true;
        });
    }
    void close(){
        if(closed)return;closed=true;
        for(var npc:sellers.values())npc.discard();
        sellers.clear();
        queue.close(this::release);
        for(var id:run.room.viewers()){var p=run.player(id);if(p!=null)detach(p);}
        clouds.clear();marked.clear();
    }
}
