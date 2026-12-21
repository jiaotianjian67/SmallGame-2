package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class SmallGame implements ModInitializer {
    static final Logger LOG=LoggerFactory.getLogger("smallgame");
    static Platform live;
    public static boolean managedWater(ServerLevel w,BlockPos from,BlockPos to,net.minecraft.world.level.block.state.BlockState next){
        return live!=null&&live.arenas!=null&&w.getServer().isSameThread()
            &&(next.isAir()||next.is(net.minecraft.world.level.block.Blocks.WATER))&&live.arenas.fluid(w,from,to,next,live.now);
    }
    public static void levelLoaded(ServerPlayer player){
        if(live==null)return;
        var session=live.sessions.get(player.getUUID());
        if(session!=null)session.loadDeadline=0;
    }
    @Override public void onInitialize(){
        Wire.register();
        InventoryLock.register();
        net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents.START_TRACKING.register(Hotbar::startTracking);
        net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p,from,to)->{
            if(live!=null){
                var session=live.sessions.get(p.getUUID());
                if(session!=null){session.waitForLevel(live.now);session.resetUse();session.invalidate();session.vanilla.clearSide(p);}
            }
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->
            !(entity instanceof ServerPlayer p)||live==null||allowDamage(p,source));
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.register((entity,source,amount)->{
            if(live==null||!(entity instanceof ServerPlayer p))return true;
            var r=live.seats.get(p.getUUID());
            if(r==null&&live.arenas.hall(p.getUUID()).isEmpty())return true;
            if(r==null||r.game==null||r.building||p.level()!=r.matchLevel){
                p.setHealth(p.getMaxHealth());
                return false;
            }
            // Match participants normally have damage protection. Handle bypass damage
            // before vanilla respawn can replace the player and lose their room.
            p.setHealth(p.getMaxHealth());
            r.game.eliminate(p.getUUID(),live.now+1,source.getEntity() instanceof ServerPlayer?"对抗":"角色死亡");
            return false;
        });
        ServerEntityEvents.ALLOW_LOAD.register((entity,world,reason,loaded)->live==null||live.arenas.allowEntity(entity,world));
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message,sender,params)->{
            var r=live==null?null:live.seats.get(sender.getUUID());
            if(r==null||r.game==null||(!r.guests.contains(sender.getUUID())&&(r.roleRuntime==null||r.game.alive(sender.getUUID()))))return true;
            for(var id:r.viewers()){
                var viewer=r.matchLevel.getServer().getPlayerList().getPlayer(id);
                if(viewer!=null&&!r.game.alive(id))viewer.sendSystemMessage(Component.literal("旁观 · "+sender.getName().getString()+"  "+message.signedContent()));
            }
            return false;
        });
        CommandRegistrationCallback.EVENT.register((d,c,e)->Routes.register(d));
        ServerLifecycleEvents.AFTER_SAVE.register((s,flush,force)->{
            if(flush&&live!=null)live.arenas.scenes.checkpoint();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(s->{live=new Platform(s);live.start();});
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{if(live!=null)live.stop();live=null;});
        ServerTickEvents.END_SERVER_TICK.register(s->{if(live!=null)live.tick();});
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.LEAVE.register(p->{
            if(live!=null)live.disconnect(p);
            Wire.disconnect(p);
        });
        ServerPlayConnectionEvents.JOIN.register((h,sender,s)->{if(live!=null)live.arrivals.add(h.getPlayer());});
    }
    static void command(CommandSourceStack src,String input){
        if(live==null)throw new IllegalStateException("平台尚未就绪");
        live.command(src,input);
    }
    static Collection<String> suggestions(String key){return live==null?List.of():live.suggestions(key);}
    public static void intent(ServerPlayer p,String key,String action){
        if(live!=null)live.intent(p,key,action);
    }
    public static void refresh(ServerPlayer p){
        if(live!=null)live.refresh(p);
    }
    public static void closed(ServerPlayer p,String key){
        if(live!=null)live.closed(p,key);
    }
    public static boolean locked(ServerPlayer p){
        return live!=null && live.locked(p);
    }
    public static boolean concealed(ServerPlayer subject,ServerPlayer viewer){
        if(live==null||subject==viewer)return false;
        Room r=live.seats.get(subject.getUUID());
        if(r!=null&&(r.returnAt!=0||r.guests.contains(subject.getUUID())))return true;
        if(r==null||r.game==null||r.game.search==null||r.game.done())return false;
        var m=r.game.search;
        return m.round.hiding(m.index(subject.getUUID()))||r!=live.seats.get(viewer.getUUID())||
            r.search!=null&&r.search.roles.get(viewer.getUUID())==SearchRound.Role.WAIT;
    }
    public static boolean pickShape(ServerPlayer p,BlockPos pos){
        Room r=live==null?null:live.seats.get(p.getUUID());
        return r!=null&&r.search!=null&&r.search.pick(p,pos);
    }
    public static void inspect(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.search!=null)r.search.input(p,true);
        if(assisting(r)&&MatchItems.present(r,p.getUUID()))r.contact.swing(p.getUUID(),live.now+1);
    }
    private static boolean assisting(Room r){
        return r!=null&&r.game!=null&&r.opening==null&&r.game.ownership()!=null&&r.game.ownership().assist!=null;
    }
    public static void suppressSwing(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(assisting(r))r.contact.block(p.getUUID(),live.now+1);
    }
    public static boolean previewing(ServerPlayer viewer){
        Room room=live==null?null:live.seats.get(viewer.getUUID());
        return room!=null&&room.opening!=null&&!room.opening.hovering();
    }
    public static boolean observerBar(ServerPlayer p){
        Room room=live==null?null:live.seats.get(p.getUUID());
        return room!=null&&room.observerBar(p.getUUID());
    }
    public static boolean settling(ServerPlayer player){
        Room room=live==null?null:live.seats.get(player.getUUID());
        return room!=null&&room.returnAt!=0&&room.spectators.containsKey(player.getUUID());
    }
    public static boolean hovering(ServerPlayer player){
        Room room=live==null?null:live.seats.get(player.getUUID());
        return room!=null&&room.opening!=null&&room.opening.hovering();
    }
    public static boolean outsideCamera(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundMovePlayerPacket packet){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r==null||r.search==null||!r.search.flying(p.getUUID()))return false;
        if(r.search.inside(packet.getX(p.getX()),packet.getY(p.getY()),packet.getZ(p.getZ())))return false;
        r.search.cameras.get(r.search.match.index(p.getUUID())).flying=false;
        return true;
    }
    public static boolean watching(ServerPlayer p,boolean lockedOnly){
        if(live==null)return false;
        Room r=live.seats.get(p.getUUID());
        if(r==null)return false;
        if(r.observerBar(p.getUUID()))return !lockedOnly||r.spectators.get(p.getUUID()).locked();
        if(r.search!=null&&(r.search.locked(p.getUUID())||!lockedOnly&&r.search.flying(p.getUUID())))return true;
        if(r.opening!=null)return true;
        var view=r.spectators.get(p.getUUID());
        return view!=null&&(!lockedOnly||view.locked());
    }
    public static boolean floorTool(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundUseItemOnPacket packet){
        if(live==null)return false;
        UUID id=p.getUUID();
        var r=live.seats.get(id);
        if(r==null||r.game==null||r.game.territory==null||p.getInventory().getSelectedSlot()!=0)return false;
        var s=live.sessions.get(id);
        if(s==null||r.building||r.finished||!MatchItems.present(r,id)||p.level()!=r.matchLevel||p.isSpectator()
            ||packet.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||p.containerMenu!=p.inventoryMenu
            ||!s.acceptUse(packet.getSequence()))return true;
        var pos=packet.getHitResult().getBlockPos();
        var center=Arenas.center(r.slot);
        var cell=new Pos(pos.getX()-center.getX(),pos.getY()-center.getY(),pos.getZ()-center.getZ());
        if(r.game.territory.cells.contains(cell)&&live.aimed(p,pos))
            r.game.territory.offer(id,cell,p.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)));
        return true;
    }
    public static boolean build(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundUseItemOnPacket packet){
        var run=SupplyRuntime.active(p);
        if(run==null||run.build==null||p.getInventory().getSelectedSlot()==8)return false;
        if(packet.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||!live.sessions.get(p.getUUID()).acceptUse(packet.getSequence()))return true;
        try{
            if(run.rewards==null||!run.rewards.use(p,live.now))run.place(p,packet.getHitResult(),live.now);
            live.display(p);
            // Reconcile predicted placement even on a rejected write with unchanged inventory.
            live.sessions.get(p.getUUID()).bar.resendSelected(p);
            var hit=packet.getHitResult();
            var base=hit.getBlockPos();
            if(base.closerToCenterThan(p.getEyePosition(),6)){
                var adjacent=base.relative(hit.getDirection());
                if(p.level().hasChunkAt(base))p.connection.send(new ClientboundBlockUpdatePacket(p.level(),base));
                if(p.level().hasChunkAt(adjacent))p.connection.send(new ClientboundBlockUpdatePacket(p.level(),adjacent));
            }
        }
        catch(RuntimeException ex){LOG.error("Build aborted",ex);live.finish(run.room,false);}
        return true;
    }
    public static boolean isolatedInventory(ServerPlayer p){
        var room=live==null?null:live.seats.get(p.getUUID());
        return room!=null&&room.game!=null&&room.game.supply!=null;
    }
    public static boolean buildingBag(ServerPlayer p){var run=SupplyRuntime.active(p);return run!=null&&run.build!=null;}
    public static boolean storageAction(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action action){
        var room=live==null?null:live.seats.get(p.getUUID());
        if(room!=null&&room.game!=null&&room.game.pickups!=null&&p.containerMenu==p.inventoryMenu
                &&action==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND){
            room.items.swap(room,p,live.now);
            live.display(p);
            return true;
        }
        var storage=SupplyRuntime.active(p);
        if(storage==null)return false;
        if(p.containerMenu==p.inventoryMenu){
            int slot=p.getInventory().getSelectedSlot();
            var id=p.getUUID();
            long before=storage.bags.revision(id);
            if(action==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND)
                storage.bags.swap(id,slot,MatchStorage.OFFHAND,live.now,storage.bags.revision(id));
            else storage.drop(p,slot,live.now,action==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS);
            live.display(p);
            if(before==storage.bags.revision(id))p.inventoryMenu.sendAllDataToRemote();
        }else p.containerMenu.sendAllDataToRemote();
        return true;
    }
    public static void use(ServerPlayer p,net.minecraft.world.InteractionHand hand,int sequence){
        if(live!=null)live.use(p,hand,sequence);
    }
    public static boolean capture(ServerPlayer player,int entityId,boolean attack,boolean mainHand){
        if(live==null)return false;
        Room r=live.seats.get(player.getUUID());
        if(!attack&&mainHand&&r!=null&&r.roleRuntime!=null&&r.roleRuntime.market!=null
            &&r.roleRuntime.market.open(player,entityId))return true;
        if(r==null || r.wolves==null)return false;
        UUID target=r.wolves.resolve(player,entityId);
        if(target==null || !r.wolves.present(target))return false;
        if(mainHand && r.game.alive(player.getUUID()) && !r.game.done()){
            var targets=r.game.targets;
            int seat=targets.seats.indexOf(player.getUUID());
            int slot=player.getInventory().getSelectedSlot();
            if(slot==8||seat>=0&&slot==7&&targets.tools.held[seat]!=null)return false;
            if(seat>=0&&player.containerMenu==player.inventoryMenu)targets.offer(r.wolves.aim(seat,player,target,
                    attack?CaptureRound.Button.ATTACK:CaptureRound.Button.INTERACT));
        }
        return true;
    }
    private static boolean allowDamage(ServerPlayer victim,net.minecraft.world.damagesource.DamageSource source){
        if(live.arenas.hub.contains(victim.level()))return false;
        var room=live.seats.get(victim.getUUID());
        if(room==null)return true;
        // Also check secondary sweep victims. Environmental damage remains managed by the game.
        return source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
            &&source.getDirectEntity() instanceof ServerPlayer attacker
            &&vanillaAttack(attacker,victim.getId())
            &&(room.supplies==null||!room.supplies.actions.blocks(victim.getUUID(),live.now+1));
    }
    public static boolean vanillaAttack(ServerPlayer p,int targetEntityId){
        if(live==null||p.isSpectator()||p.containerMenu!=p.inventoryMenu)return false;
        var r=live.seats.get(p.getUUID());
        if(r==null||p.level()!=r.matchLevel||!r.pvp()
                ||!(p.level().getEntity(targetEntityId) instanceof ServerPlayer victim)
                ||victim.isSpectator()||live.seats.get(victim.getUUID())!=r
                ||!r.canFight(p.getUUID(),victim.getUUID()))return false;
        var s=r.supplies;
        return s==null||(!s.protectedAt(p.getUUID(),live.now+1)
            &&!s.protectedAt(victim.getUUID(),live.now+1));
    }
    public static void releaseRoleItem(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.roleRuntime!=null)r.roleRuntime.release(p);
    }
    public static boolean gate(ServerPlayer p,int entity,BlockPos pos){
        return live!=null&&live.gate(p,entity,pos);
    }
    public static boolean blockLocked(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        return r!=null&&r.rolePlan!=null&&!r.rolePlan.blockUse()&&r.game!=null;
    }
    public static boolean denyBlock(ServerPlayer p,BlockPos pos,net.minecraft.core.Direction side){
        if(!blockLocked(p))return false;
        if(p.isWithinBlockInteractionRange(pos,1)){
            for(var q:List.of(pos,pos.relative(side),pos.above(),pos.below()))
                if(p.level().hasChunkAt(q))p.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(p.level(),q));
        }
        return true;
    }
    public static boolean facility(ServerPlayer p,BlockPos pos){
        Room r=live==null?null:live.seats.get(p.getUUID());
        return r!=null&&r.roleRuntime!=null&&r.roleRuntime.facility(p,pos);
    }
    public static void attack(ServerPlayer p,int targetEntityId){
        if(live!=null)live.attack(p,targetEntityId);
    }
    public static void dig(ServerPlayer p,BlockPos pos,int sequence,boolean start){
        if(live!=null)live.dig(p,pos,sequence,start);
    }
    public static boolean staticChunk(ServerLevel level,int x,int z){
        return live!=null&&live.arenas.staticChunk(level,x,z);
    }
    public static boolean protectedSnow(ServerLevel level,BlockPos pos){
        return live!=null && live.arenas.protectedSnow(level,pos);
    }
}

final class Platform {
    private final MinecraftServer server;
    private final Path root;
    private final Packs packs;
    final Arenas arenas;
    private final Timers timers=new Timers();
    private final boolean serverLobby;
    private final ExecutorService loader=Executors.newSingleThreadExecutor();
    private boolean busy,stopped;
    private String directoryStatus="";
    private long maxNanos, samples,totalNanos;
    long now;
    Map<String,Pack> catalog=Map.of();
    final Map<String,Room> rooms=new HashMap<>();
    private final Map<String,String> previousFootprints=new HashMap<>();
    private final Map<String,String> previousMaps=new HashMap<>();
    final Set<String> blocked=new HashSet<>();
    final Map<UUID,Session> sessions=new HashMap<>();
    final Career career;
    final Social social;
    final HubGates gates;
    final RoleHistory roleHistory;
    private final MatchReport.Inbox reports=new MatchReport.Inbox();
    // Location index includes guests for inventory locking, commands and recovery.
    final Map<UUID,Room> seats=new HashMap<>();
    private final Map<UUID,Room> reconnectViews=new HashMap<>();
    int seatCount(){return seats.size()-rooms.values().stream().mapToInt(r->r.guests.size()).sum();}
    static final class Session {
        final Vanilla vanilla=new Vanilla();
        final Hotbar bar=new Hotbar();
        long lastCompass=-10;
        int lastShortcut=-1;
        int lastUse=-1;
        DigProgress dig;
        long nextDig,lastCorrection=-1,lastCrack=-1;
        // Vanilla prediction sequences belong to the client level, not the connection.
        void resetUse(){lastUse=-1;lastCompass=-10;nextDig=0;lastCorrection=-1;}
        boolean acceptUse(int sequence){
            if(sequence<=lastUse)return false;
            lastUse=sequence;
            return true;
        }
        String page="",detail="",pending="",key="";
        String roomParent="detail",confirmParent="lobby";
        MatchReport report;
        int offset,occupiedOffset;
        boolean pendingView;
        String negotiation="";
        // Vanilla's login/respawn timer does not restart on ordinary dimension transfers.
        long loadDeadline;
        void waitForLevel(long tick){loadDeadline=tick+40;}
        boolean canOpen(ServerPlayer p,long tick){
            return tick>=loadDeadline&&p.connection.hasClientLoaded()&&!p.isChangingDimension();
        }
        int historyPage,pointsPage,profilePage,socialPage;
        String socialList="friends";
        UUID contact;
        long last=-100,expires;
        View sent;
        void invalidate(){key="";sent=null;}
    }
    Platform(MinecraftServer s){
        server=s;root=s.getWorldPath(LevelResource.ROOT).resolve("smallgame");
        gates=new HubGates(root);
        social=new Social(root);
        career=new Career(root);roleHistory=new RoleHistory(root);
        packs=new Packs(root);arenas=new Arenas(s,root);
        serverLobby=Boolean.parseBoolean(System.getProperty("smallgame.serverLobby",Boolean.toString(s.isDedicatedServer())));
    }
    boolean locked(ServerPlayer p){
        if(stopped)return false;
        boolean managed=seats.containsKey(p.getUUID())||!arenas.hall(p.getUUID()).isEmpty();
        return interactionLocked(managed,arenas.hub.contains(p.level()),serverLobby&&!catalog.isEmpty(),arenas.hub.editing(p));
    }
    static boolean interactionLocked(boolean managed,boolean hub,boolean lobby,boolean editor){
        if(managed)return true;
        return hub?!editor:lobby;
    }
    private int harvestWrites;
    private void cancelDig(UUID id){
        Session s=sessions.get(id);
        if(s!=null && s.dig!=null){
            s.dig.feedback(-1,false);
            s.dig=null;
        }
    }
    private boolean canDig(ServerPlayer p,Room r,Session s,BlockPos pos,Pos cell){
        var id=p.getUUID();
        if(!MatchItems.present(r,id)||r.matchLevel!=p.level()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()
            ||p.containerMenu!=p.inventoryMenu||(!s.page.isEmpty()&&!s.page.equals("hud"))
            ||!r.isTool(id,p.getInventory().getSelectedSlot())
            ||!MatchItems.inside(r,MatchItems.bounds(r),p.position()))return false;
        var cover=r.game.cover();
        if(cover==null||cover.layers(cell)==0||(cover.ice(cell)>0?!cover.frozen(cell,pos.getY()-160):pos.getY()!=160+cover.targetY(cell)))return false;
        return pos.closerToCenterThan(p.getEyePosition(),5.5);
    }
    boolean aimed(ServerPlayer p,BlockPos pos){
        var eye=p.getEyePosition();
        var ray=p.level().clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(4.5)),
            ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return ray.getType()==HitResult.Type.BLOCK && pos.equals(ray.getBlockPos());
    }
    void dig(ServerPlayer p,BlockPos pos,int sequence,boolean start){
        UUID id=p.getUUID();
        Room r=seats.get(id);
        Session s=sessions.get(id);
        var supply=SupplyRuntime.active(p);
        if(supply!=null&&supply.build!=null){
            if(!start||s!=null&&s.acceptUse(sequence))supply.dig(p,pos,start,now);
            return;
        }
        if(s==null||r==null||r.game==null||r.game.cover()==null||p.level()!=r.matchLevel)return;
        if(!start&&s.dig!=null){
            if(!s.dig.pos.equals(pos))return;
            cancelDig(id);
        }
        if(start && s.acceptUse(sequence)){
            // Repeated START while the same verified block is held must not starve a slow tool.
            if(s.dig!=null&&s.dig.room==r&&s.dig.owner==p&&s.dig.pos.equals(pos)
                    &&!s.dig.expired(now)&&canDig(p,r,s,pos,s.dig.cell)&&aimed(p,pos))return;
            cancelDig(id);
            Pos cell=new Pos(pos.getX()-512*r.slot,0,pos.getZ());
            if(now>=s.nextDig && canDig(p,r,s,pos,cell)){
                if(r.game.cover().segmented()){
                    s.dig=new DigProgress(r,p,pos,cell,now);
                    if(!aimed(p,pos))s.dig.awaitAim();
                    else if(s.lastCrack!=now){
                        s.lastCrack=now;
                        s.dig.feedback(0,false);
                    }
                    return;
                }
                if(aimed(p,pos)&&harvest(p,r,s,cell))return;
            }
        }
        if(s.lastCorrection!=now && pos.closerToCenterThan(p.getEyePosition(),5.5)){
            s.lastCorrection=now;
            p.connection.send(new ClientboundBlockUpdatePacket(p.level(),pos));
            s.bar.resendSelected(p);
        }
    }
    boolean shatter(Room r,Pos cell){
        int cost=r.game.cover().ice(cell);
        if(cost==0||harvestWrites+cost>Arenas.WRITE_LIMIT)return false;
        harvestWrites+=cost;
        return arenas.shatter(r,cell);
    }
    private boolean harvest(ServerPlayer p,Room r,Session s,Pos cell){
        if(r.game.cover().ice(cell)>0)return shatter(r,cell);
        int cost=(r.game.cover().segmented()?3:2)+r.game.cover().height(cell);
        if(harvestWrites+cost>Arenas.WRITE_LIMIT)return false;
        harvestWrites+=cost;
        try{
            int before=r.game.cover().layers(cell);
            if(!arenas.harvest(r,cell))return false;
            s.nextDig=now+r.game.cover().cooldownTicks();
            int removed=before-r.game.cover().layers(cell);
            for(int i=0;i<removed;i++)r.harvested(p.getUUID());
            display(p);
            return true;
        }catch(RuntimeException failure){
            blocked.add(r.key);
            SmallGame.LOG.error("Harvest aborted "+r.key,failure);
            finish(r,false);
            return false;
        }
    }
    private void tickDig(ServerPlayer p,Session s){
        var d=s.dig;
        if(d==null)return;
        var id=p.getUUID();
        var r=d.room;
        if(p!=d.owner||seats.get(id)!=r||!canDig(p,r,s,d.pos,d.cell)){
            cancelDig(id);return;
        }
        var cover=r.game.cover();
        int layers=cover.layers(d.cell);
        if(d.expired(now)){cancelDig(id);return;}
        if(!aimed(p,d.pos)){
            // A packet can precede its rotation. Drop progress immediately, never retarget
            // without START, and allow only a short, non-renewable revalidation interval.
            if(!d.waiting()){
                d.feedback(-1,false);
                d.miss(now);
            }
            return;
        }
        if(d.waiting()){
            d.confirm(now,layers);
            d.feedback(0,false);
            return;
        }
        if(d.remaining!=layers){
            // Another miner won this layer. Start a new interval, never award twice.
            d.feedback(-1,false);
            d.restart(now,layers);
        }
        int stage=d.stage(now);
        if(stage<10){d.feedback(stage,false);return;}
        if(harvestWrites+3+cover.height(d.cell)>Arenas.WRITE_LIMIT)return;
        if(!harvest(p,r,s,d.cell)){cancelDig(id);return;}
        d.feedback(-1,true);
        if(cover.layers(d.cell)==0||160+cover.targetY(d.cell)!=d.pos.getY())s.dig=null;
        else d.restart(now,cover.layers(d.cell));
    }
    void attack(ServerPlayer p,int targetEntityId){
        Room r=seats.get(p.getUUID());
        if(r!=null&&r.roleRuntime!=null){r.roleRuntime.attack(p,targetEntityId);return;}
        if(r==null||r.game==null||(!r.pvp()&&r.supplies==null&&r.game.ownership()==null))return;
        try{
            if(targetEntityId==-1){r.contact.block(p.getUUID(),now+1);return;}
            if(!r.contact.attack(r,p,targetEntityId,now+1))return;
            tell(p,"已传出标记");
            r.holders.sync(r,now+1,(ServerPlayer)p.level().getEntity(targetEntityId));
            update(r);
        }catch(RuntimeException e){
            SmallGame.LOG.error("Contact aborted "+r.key,e);
            finish(r,false);
        }
    }
    void use(ServerPlayer p,net.minecraft.world.InteractionHand hand,int sequence){
        if(SmallGame.observerBar(p)){
            if(hand==net.minecraft.world.InteractionHand.MAIN_HAND&&p.containerMenu==p.inventoryMenu
                    &&(sequence<0||session(p).acceptUse(sequence)))clickShortcut(p,p.getInventory().getSelectedSlot());
            return;
        }
        if(SmallGame.watching(p,false))return;
        Session s=session(p);
        Room r=seats.get(p.getUUID());
        boolean playing=r!=null && r.game!=null && !r.building;
        if(!locked(p))return;
        if(sequence>=0 && !s.acceptUse(sequence)){
            if(playing && r.hasLoadout())s.bar.resendSelected(p);
            return;
        }
        if(playing && p.getInventory().getSelectedSlot()!=8){
            if(r.roleRuntime!=null){
                if(sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND)r.roleRuntime.use(p);
                return;
            }
            if(r.search!=null){
                if(sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND)r.search.input(p,false);
                return;
            }
            if(r.game.territory!=null){
                if(sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND&&p.getInventory().getSelectedSlot()==1
                    &&r.game.territory.tools!=null&&!r.finished&&MatchItems.present(r,p.getUUID())&&p.level()==r.matchLevel
                    &&p.containerMenu==p.inventoryMenu&&!p.isSpectator())AreaDisplay.use(r,p);
                return;
            }
            if(r.game.landing!=null){
                if(sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND&&r.game.alive(p.getUUID())
                    &&p.containerMenu==p.inventoryMenu&&p.level()==r.matchLevel)
                    r.game.landing.turn(p.getUUID(),p.getInventory().getSelectedSlot());
                return;
            }
            if(r.supplies!=null&&r.supplies.rewards!=null&&sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND
                &&SupplyRuntime.active(p)!=null){
                try{if(!r.supplies.scoop(p,now)){
                    var held=r.supplies.bags.get(p.getUUID(),p.getInventory().getSelectedSlot());
                    if(held!=null&&held.key().equals("water_bucket"))r.supplies.place(p,r.supplies.ray(p),now);
                    else r.supplies.rewards.use(p,now);
                }display(p);}
                catch(RuntimeException ex){SmallGame.LOG.error("Reward aborted",ex);finish(r,false);}
                return;
            }
            if(r.wolves!=null && r.game.targets!=null && p.getInventory().getSelectedSlot()==7){
                if(sequence>=0 && hand==net.minecraft.world.InteractionHand.MAIN_HAND && p.containerMenu==p.inventoryMenu
                        && r.game.alive(p.getUUID()))r.game.targets.tools.use(r.game.targets.seats.indexOf(p.getUUID()));
                return;
            }
            if(r.hasLoadout()||r.game!=null&&r.game.retained!=null){
                if(sequence<0 || hand!=net.minecraft.world.InteractionHand.MAIN_HAND ||
                    p.containerMenu!=p.inventoryMenu || (!s.page.isEmpty()&&!s.page.equals("hud")) ||
                    !r.items.use(r,p,now))s.bar.resendSelected(p);
                else display(p);
                return;
            }
            if(sequence>=0 && p.containerMenu==p.inventoryMenu && r.hasItem(p.getUUID())){
                r.items.use(r,p,now);
                display(p);
            }
            return;
        }
        if(hand==net.minecraft.world.InteractionHand.MAIN_HAND&&p.containerMenu==p.inventoryMenu)
            clickShortcut(p,p.getInventory().getSelectedSlot());
    }
    void clickShortcut(ServerPlayer p,int slot){
        Session s=session(p);
        boolean settlement=SmallGame.observerBar(p);
        if((!settlement&&SmallGame.watching(p,false))||!s.bar.projected(p,slot))return;
        if(s.lastCompass==now||(s.lastShortcut==slot&&now-s.lastCompass<5))return;
        Room r=seats.get(p.getUUID());
        boolean playing=r!=null&&r.game!=null&&!r.building;
        String action=settlement?Pages.settlementShortcut(slot):r!=null&&!playing?Pages.shortcut(slot,r.ready.contains(p.getUUID()),r.building)
            :slot==(playing?8:0)?"open":"";
        if(action.isEmpty())return;
        s.lastCompass=now;s.lastShortcut=slot;
        try{panelAction(p,action);}catch(IllegalStateException ex){tell(p,ex.getMessage());}
    }
    void display(ServerPlayer p){
        Room r=seats.get(p.getUUID());
        session(p).bar.update(p,locked(p),r);
        timers.update(p,r,now);
    }
    void start(){SmallGame.LOG.info("SmallGame {} | {}",root,packs.reload());publish();}
    private void publish(){
        gates.clear();
        catalog=packs.all();
        arenas.catalog(catalog.values());
        String info=arenas.bind(catalog.keySet());
        directoryStatus=info;
        SmallGame.LOG.info("SmallGame catalog {} · {}",catalog.keySet(),info);
        try{Routes.write(root,catalog.values());}
        catch(Exception e){directoryStatus+=" · 指令树.md 写入失败，请检查世界目录权限";SmallGame.LOG.error("指令树.md 更新失败",e);}
        for(var p:server.getPlayerList().getPlayers()){
            server.getCommands().sendCommands(p);
            Session s=session(p);
            String hall=arenas.hall(p.getUUID());
            if(!hall.isEmpty()&&!catalog.containsKey(hall)){
                arenas.restore(p);s.detail="";display(p);
            }
            if(s.page.equals("detail")&&!catalog.containsKey(s.detail))s.page="lobby";
            if(s.page.equals("detail")||s.page.equals("lobby")){s.invalidate();render(p);}
        }
    }
    private void load(CommandSourceStack src,Supplier<String> op){
        if(busy)throw new IllegalStateException("正在处理另一条编辑或重载指令");
        busy=true;
        CompletableFuture.supplyAsync(op,loader).whenComplete((result,error)->server.execute(()->{
            busy=false;
            if(stopped)return;
            if(error!=null){src.sendFailure(Component.literal("加载失败 "+error.getMessage()));return;}
            try{if(catalog!=packs.all())publish();else if(!Files.isRegularFile(root.resolve("指令树.md")))Routes.write(root,catalog.values());}
            catch(Exception ex){src.sendFailure(Component.literal("更新失败 "+ex.getMessage()));}
            answer(src,result+" · "+directoryStatus);
        }));
    }
    private static void answer(CommandSourceStack src,String text){src.sendSuccess(()->Component.literal(text),false);}
    Collection<String> suggestions(String key){
        return switch(key){
            case "toggle"->List.of("on","off");
            case "id"->catalog.keySet();
            case "alias"->catalog.values().stream().map(Pack::alias).toList();
            case "room"->catalog.keySet().stream().flatMap(id->java.util.stream.IntStream.rangeClosed(1,4).mapToObj(i->id+":"+i)).toList();
            case "size"->List.of("9","13","17","21","25");
            case "radius"->List.of("4","8","12","16");
            case "margin"->List.of("0","3","6");
            case "cap"->List.of("8","16","20");
            case "choice"->List.of("detail","lobby");
            case "path"->List.of("manifest.countdown","arena.layers","arena.spacing","arena.size","arena.radius","arena.outerMargin","arena.maxLayers",
                "rules.modes.0.grant.intervalTicks","rules.modes.1.grant.intervalTicks","rules.modes.2.grant.intervalTicks",
                "rules.modes.3.grant.intervalTicks","views.title","views.fields","views.buttons","rules.events","rules.variables");
            default->List.of();
        };
    }
    boolean lobbyHelp(){return serverLobby;}
    void command(CommandSourceStack src,String input){
        String[] a=input.split("\\s+",4);
        if(a[0].equals("help")){
            CommandGuide.show(src,catalog.values(),input.substring(4).trim());
            return;
        }
        if(Routes.admin(src)){
            switch(a[0]){
                case "gate"->{answer(src,gates.configure(this,src.getPlayer(),a));return;}
                case "scene"->{
                    answer(src,arenas.scenes.command(src.getPlayer(),input,rooms.isEmpty()&&seats.isEmpty()&&terrain.isEmpty()&&!packs.editing()));return;
                }
                case "setspawn","spawninfo","resetspawn"->{
                    answer(src,arenas.hub.configure(a[0],src.getPlayer()));return;
                }
                case "reload"->{load(src,packs::reload);return;}
                case "init"->{answer(src,arenas.init());publish();return;}
                case "edit"->{load(src,()->packs.edit(a[1],a[2],a.length==4?a[3]:""));return;}
                case "status"->{
                    answer(src,"已加载 "+catalog.keySet()+" 房间 "+rooms.keySet()+" 席位 "+seatCount()+" 隔离 "+blocked
                        +" 平均/峰值 μs "+totalNanos/Math.max(1,samples)/1000+"/"+maxNanos/1000+" "+Wire.stats());return;
                }
            }
        }
        var p=src.getPlayer();
        if(p==null)throw new IllegalArgumentException("需要玩家身份");
        if(a[0].equals("host")||a[0].equals("unlock")){
            hostCommand(p,a);return;
        }
        if(Set.of("friend","party","quick","random").contains(a[0])){
            socialCommand(p,a,input);return;
        }
        if(a[0].equals("report")){
            Session s=session(p);
            String token=a.length==1&&s.report!=null?s.report.ticket():a.length>1?a[1]:"";
            Room current=seats.get(p.getUUID());
            if(s.report==null||!s.report.valid(now,token)
                    ||current!=null&&(current.game!=null&&current.returnAt==0||!current.key.equals(s.report.room())))
                throw new IllegalStateException("战报已失效");
            switch(a.length==1?"detail":a.length==3?a[2]:""){
                case "detail"->open(p,"result");
                case "lobby"->act(p,"detail "+s.report.room().split(":")[0]);
                default->throw new IllegalArgumentException("无效的战报操作");
            }
            return;
        }
        String action=switch(a[0]){
            case "game"->"detail "+catalog.values().stream().filter(pack->pack.alias().equals(a[1])).findFirst().orElseThrow(()->new IllegalArgumentException("未知玩法")).id();
            case ""->"open";
            default->input;
        };
        act(p,action);
    }
    boolean gate(ServerPlayer p,int entity,BlockPos pos){
        if(arenas.hub.editing(p)||seats.containsKey(p.getUUID()))return false;
        String hall=arenas.hall(p.getUUID());
        if(!arenas.hub.contains(p.level())&&hall.isEmpty())return false;
        var gate=gates.click(p,entity,pos);
        if(gate==null||!catalog.containsKey(gate.game()))return false;
        if(gate.slot()>0){
            if(!hall.equals(gate.game())||!arenas.matches(hall,p.level().dimension().identifier().toString()))return false;
            try{act(p,"join "+hall+":"+gate.slot());}
            catch(IllegalStateException|IllegalArgumentException ex){tell(p,ex.getMessage());}
            var s=session(p);s.lastCompass=now;s.lastShortcut=0;
            return true;
        }
        if(!arenas.hub.contains(p.level()))return false;
        if(gate.direct()){
            try{
                visitHall(p,gate.game(),null);
                // One right-click may also send a use-item packet after the dimension change.
                var s=session(p);s.lastCompass=now;s.lastShortcut=0;
            }
            catch(IllegalStateException|IllegalArgumentException ex){tell(p,ex.getMessage());}
        }else{
            session(p).detail=gate.game();open(p,"detail");
        }
        return true;
    }
    private void hostCommand(ServerPlayer p,String[] a){
        var id=p.getUUID();var r=seats.get(id);
        if(a[0].equals("unlock")){
            Social.require(a.length==3&&rooms.containsKey(a[1])&&r==null,"在大厅使用 /sg unlock 房间 口令");
            rooms.get(a[1]).unlock(id,a[2],now);
            act(p,"join "+a[1]);return;
        }
        Social.require(r!=null,"请先进入准备房间");
        r.requireHost(id);
        if(a.length==1){
            tell(p,(r.restricted()?"私人 · 口令 "+r.code(id):"公开")+" · 观战 "+(r.audience?"开":"关")
                +" · 中途进入 "+(r.late?"开":"关")+" · 准备 "+r.prepareTicks/20+" 秒 · "+r.modeLabel());return;
        }
        String value=a.length==3?a[2]:"";
        switch(a[1]){
            case "teams","practice"->{
                if(a[1].equals("teams"))r.format(id,value.equals("off")?0:Integer.parseInt(value),r.practice);
                else{
                    Social.require(value.equals("on")||value.equals("off"),"练习使用 on / off");
                    r.format(id,r.teamCount,value.equals("on"));
                }
                announce(r,"当前规则 · "+r.modeLabel()+(r.practice?" · 不计战绩":""));
            }
            case "public","private"->r.privacy(id,a[1].equals("private"));
            case "watch","late"->{
                Social.require(value.equals("on")||value.equals("off"),"使用 on 或 off");
                if(a[1].equals("watch"))r.audience=value.equals("on");else r.late=value.equals("on");
            }
            case "countdown"->{
                int seconds=Integer.parseInt(value);
                Social.require(r.rolePlan==null&&seconds>=5&&seconds<=60,"普通准备房间可设置 5 到 60 秒");
                r.prepareTicks=seconds*20;
            }
            case "invite"->{
                var other=lookup(value);
                Social.require(!seats.containsKey(other),"对方不在大厅");
                r.invite(id,other,now);
                tell(player(other),onlineName(id)+" 邀请你加入 "+r.pack.name()+" · 60 秒内 /sg join "+r.key);
            }
            case "transfer"->{r.host(id,lookup(value));announce(r,"房主已转交给 "+onlineName(r.leader()));}
            case "kick"->{
                var other=lookup(value);
                r.exclude(id,other);var target=player(other);
                remove(r,other,target,true);tell(target,"已被房主移出准备房间");
            }
            case "start"->{r.force(id,now);announce(r,"房主已启动准备倒计时");}
            default->throw new IllegalArgumentException("使用 /sg help 查看房间管理指令");
        }
        update(r);
        tell(p,a[1].equals("private")?"本房口令 "+r.code(id)+" · 仅用于本房，请勿使用账号密码":"房间设置已更新");
    }
    private String onlineName(UUID id){
        var p=player(id);
        return p==null?"离线":p.getScoreboardName();
    }
    String socialState(UUID id){
        if(player(id)==null)return "离线";
        var room=seats.get(id);
        if(room==null)return "在线";
        if(room.spectators.containsKey(id)||room.guests.contains(id))return "观战中";
        return room.game==null?"准备中":"游戏中";
    }
    private UUID lookup(String name){
        var other=server.getPlayerList().getPlayerByName(name);
        if(other==null)throw new IllegalArgumentException("未找到在线玩家");
        return other.getUUID();
    }
    private void socialCommand(ServerPlayer p,String[] args,String input){
        var id=p.getUUID();
        var r=seats.get(id);
        String cmd=args[0],verb=args.length>1?args[1]:"list";
        if(cmd.equals("quick")||cmd.equals("random")){
            quick(p,cmd.equals("random"),args.length>1?verb:"");
            return;
        }
        if(cmd.equals("friend")&&verb.equals("list")){
            var friends=social.list(id);
            tell(p,"好友 "+friends.size()+" / 100");
            friends.forEach((other,name)->tell(p,(player(other)==null?name:onlineName(other))+" · "+socialState(other)));
            return;
        }
        if(cmd.equals("party")&&verb.equals("list")){
            if(!social.grouped(id)){tell(p,"尚未组队 · /sg party create");return;}
            for(var other:social.roster(id))tell(p,(social.leader(other)?"队长 ":"队员 ")+onlineName(other)+" · "+socialState(other));
            return;
        }
        if(cmd.equals("party")&&verb.equals("leave")){
            social.leave(id);tell(p,"已离队");return;
        }
        // Do not use team chat, invites or presence actions to bypass hidden-role isolation.
        Social.require(r==null||r.game==null&&!r.building,"比赛期间暂停社交操作");
        if(cmd.equals("party")){
            switch(verb){
                case "create"->{social.create(id);tell(p,"队伍已创建 · /sg party invite 玩家名");return;}
                case "disband"->{social.manage(id,verb,id);tell(p,"已解散队伍");return;}
                case "chat"->{
                    Social.require(social.grouped(id)&&args.length>=3,"组队后输入 /sg party chat 消息");
                    var text=input.split("\\s+",3)[2];
                    Social.require(text.length()<=160&&text.indexOf('§')<0,"消息过长或含格式码");
                    for(var member:social.roster(id)){
                        var target=player(member);var seat=seats.get(member);
                        if(target!=null&&(seat==null||seat.game==null&&!seat.building))
                            tell(target,"[队伍] "+p.getScoreboardName()+" · "+text);
                    }
                    return;
                }
            }
        }
        Social.require(args.length==3,"请指定一名玩家");
        if(cmd.equals("friend")&&verb.equals("remove")){
            var matches=social.list(id).entrySet().stream().filter(e->(player(e.getKey())==null?e.getValue():onlineName(e.getKey()))
                .equalsIgnoreCase(args[2])).toList();
            Social.require(matches.size()==1,"好友名称不存在或不唯一");
            social.forget(id,matches.getFirst().getKey());tell(p,"好友关系已解除");return;
        }
        UUID other=lookup(args[2]);var target=player(other);var seat=seats.get(other);
        if(cmd.equals("friend")&&verb.equals("watch")){
            Social.require(social.has(id,other)&&seat!=null&&seat.liveMatch()&&seat.members.containsKey(other),"好友当前未在比赛");
            act(p,"join "+seat.key);return;
        }
        Social.require(seat==null||seat.game==null&&!seat.building,"对方正在比赛");
        switch(cmd+" "+verb){
            case "party transfer","party kick"->social.manage(id,verb,other);
            case "party accept"->social.join(id,other,now);
            case "friend accept"->social.accept(id,onlineName(id),other,onlineName(other),now);
            case "friend reject","party reject"->social.reply(id,other,cmd,now);
            case "friend add","party invite"->{
                social.offer(id,other,cmd,now);
                tell(target,onlineName(id)+(cmd.equals("party")?" 邀请你组队":" 申请成为好友")+" · 60 秒内 /sg "+cmd+" accept "+onlineName(id));
                tell(p,"已发送");return;
            }
            case "friend invite"->{
                Social.require(r!=null&&social.has(id,other),"请在准备房间邀请好友");
                if(r.restricted())r.invite(id,other,now);
                tell(target,onlineName(id)+" 邀请你加入 "+r.pack.name()+" · /sg join "+r.key);
                tell(p,"已发送");return;
            }
            default->throw new IllegalArgumentException("未知操作，使用 /sg help");
        }
        tell(p,"已处理 "+onlineName(other)+" · "+verb);
        tell(target,onlineName(id)+" · "+verb);
    }
    private void quick(ServerPlayer captain,boolean random,String filter){
        var id=captain.getUUID();
        Social.require(!social.grouped(id)||social.leader(id),"请由队长匹配");
        var group=social.roster(id);
        var options=new ArrayList<Social.Choice>();
        for(var pack:catalog.values()){
            if(!filter.isEmpty()&&!filter.equals(pack.id())&&!filter.equals(pack.alias()))continue;
            for(int i=1;i<=4;i++){
                String key=pack.id()+":"+i;
                var room=rooms.get(key);
                if(room!=null&&(room.game!=null||room.countdown>0||room.practice||room.restricted()||group.stream().anyMatch(u->!room.permits(u,now,false)))||!reason(pack,i).isEmpty())continue;
                options.add(new Social.Choice(key,room==null?0:room.members.size(),room==null?pack.max():room.maximum()));
            }
        }
        var key=Social.pick(options,group.size(),random,java.util.concurrent.ThreadLocalRandom.current()).room();
        if(group.size()==1){
            Social.require(!seats.containsKey(id),"请先返回大厅");
            join(captain,key,null);
        }else partyJoin(group,key);
    }
    private void partyJoin(List<UUID> group,String key){
        int slot=Lobby.targetSlot(key);
        var pack=catalog.get(key.substring(0,key.indexOf(':')));
        Social.require(pack!=null&&reason(pack,slot).isEmpty(),"该房间不可加入");
        Room existing=rooms.get(key);
        var room=existing==null?new Room(pack,slot):existing;
        Social.require(room.game==null&&room.countdown==0&&room.members.size()+group.size()<=room.maximum(),"队伍无法完整加入");
        var members=new ArrayList<ServerPlayer>();
        for(var id:group){
            var p=player(id);
            Social.require(room.permits(id,now,false),"有队员未获入房许可");
            Social.require(p!=null&&!seats.containsKey(id)&&!room.members.containsKey(id)&&!arenas.hub.editing(p),"请全队在线并返回大厅");
            members.add(p);
        }
        var entered=new ArrayList<ServerPlayer>();
        try{
            for(var p:members){
                String error=arenas.enter(p,pack.id(),slot);
                Social.require(error.isEmpty(),error);
                entered.add(p);
            }
            for(var p:members)room.add(p.getUUID(),p.getScoreboardName(),pack);
            room.evaluate(now);
        }catch(RuntimeException failure){
            for(var p:entered.reversed()){
                room.members.remove(p.getUUID());
                try{arenas.restore(p);}catch(RuntimeException rollback){blocked.add(key);failure.addSuppressed(rollback);}
            }
            throw failure;
        }
        rooms.put(key,room);
        for(var p:members)seats.put(p.getUUID(),room);
        for(var p:members){
            var s=session(p);s.report=null;s.pending="";s.detail="";
            display(p);tell(p,"队伍已加入 "+key);
            if(Wire.enhanced(p)||p.containerMenu instanceof Vanilla.Menu)open(p,"room");else close(p);
        }
        update(room);
    }
    int online(){return server.getPlayerCount();}
    int capacity(){return server.getMaxPlayers();}
    private Session session(ServerPlayer p){return sessions.computeIfAbsent(p.getUUID(),id->new Session());}
    List<UUID> onlineIds(){return server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList();}
    ServerPlayer player(UUID id){return server.getPlayerList().getPlayer(id);}
    static void tell(ServerPlayer p,String text){p.sendSystemMessage(Component.literal("§b[SG] §f"+text));}
    void closed(ServerPlayer p,String key){
        Session s=sessions.get(p.getUUID());
        if(s!=null&&s.key.equals(key)&&!s.page.equals("hud")){
            Room r=seats.get(p.getUUID());
            s.pending="";
            boolean hall=r==null&&!arenas.hall(p.getUUID()).isEmpty();
            s.page=hall||r!=null&&!r.building&&(r.game!=null||Wire.enhanced(p))?"hud":"";
            s.invalidate();
            if(s.page.equals("hud")){
                if(Wire.enhanced(p))render(p);
                else s.pendingView=true; // After Menu.removed has returned.
            }
        }
    }
    void refresh(ServerPlayer p){
        Session s=session(p);
        if(Wire.enhanced(p)){
            s.invalidate();s.vanilla.clear(p);
            InventoryLock.sync(p,locked(p)&&SupplyRuntime.active(p)==null);
        }
        render(p);
    }
    void intent(ServerPlayer p,String key,String action){
        Session s=session(p);
        if(!s.key.equals(key)||s.sent==null||!Frames.permits(s.sent,action)){
            tell(p,"操作已失效，已刷新");render(p);return;
        }
        if(s.page.equals("occupied")&&action.startsWith("join ")){
            Room target=rooms.get(action.substring(5));
            if(target==null||target.members.size()<=target.offline.size()){
                tell(p,"该房间已无人在线");render(p);return;
            }
        }
        if(now==s.last)return;
        s.last=now;
        try{panelAction(p,action);}
        catch(RuntimeException e){tell(p,e.getMessage());render(p);}
    }
    private void panelAction(ServerPlayer p,String action){
        if(action.startsWith("ui ")){
            var s=session(p);
            Social.require(Lobby.socialPage(s.page),"请重新打开社交面板");
            var seat=seats.get(p.getUUID());
            Social.require(seat==null||seat.game==null&&!seat.building,"比赛期间暂停社交操作");
            String op=action.substring(3);
            if(op.startsWith("list ")){
                var parts=op.split(" ");
                s.socialList=parts[1];s.socialPage=Integer.parseInt(parts[2]);
                open(p,"people");return;
            }
            if(op.startsWith("contact ")){
                s.contact=UUID.fromString(op.substring(8));open(p,"contact");return;
            }
            if(op.equals("forget")){
                social.forget(p.getUUID(),s.contact);open(p,"social");return;
            }
            if(s.page.equals("contact")){
                var target=player(s.contact);
                Social.require(target!=null,"玩家已离线");
                op+=" "+target.getScoreboardName();
            }
            socialCommand(p,op.split(" "),op);
            if(Lobby.socialPage(s.page))open(p,seats.containsKey(p.getUUID())&&op.startsWith("quick")?"room":"social");
            return;
        }
        if(action.matches("host (teams (2|3|4|off)|practice (on|off))")){
            Social.require(session(p).page.equals("room"),"请重新打开房间面板");
            hostCommand(p,action.split(" "));
            return;
        }
        if(action.equals("refresh")){session(p).invalidate();render(p);return;}
        act(p,action);
    }
    private void open(ServerPlayer p,String page){
        Session s=session(p);
        if(!s.page.equals(page)){
            if(s.page.equals("confirm"))s.pending="";
            if((page.equals("room")||page.equals("controls"))&&!s.page.equals("confirm"))
                s.roomParent=Lobby.roomParent(s.page);
            if(page.equals("confirm"))s.confirmParent=s.page;
            s.invalidate();
        }
        s.page=page;
        render(p);
    }
    private void close(ServerPlayer p){
        Session s=session(p);s.page="";s.pending="";s.pendingView=false;s.invalidate();
        s.vanilla.clear(p);Wire.clear(p);
    }
    private void act(ServerPlayer p,String action){
        if(SmallGame.watching(p,true)&&!Set.of("leave","exit","lobby").contains(action))return;
        Session s=session(p);UUID id=p.getUUID();Room r=seats.get(id);
        String[] a=action.split(" ",2);
        switch(a[0]){
            case "open"->open(p,r!=null&&r.ballot!=null&&r.game==null&&r.countdown>now?"vote":r!=null&&r.returnAt!=0?"result":Pages.panel(Wire.enhanced(p),r!=null&&r.game!=null&&!r.building,r!=null,catalog.containsKey(s.detail)));
            case "back"->{
                String parent=Lobby.parent(s.page,s.roomParent,s.confirmParent);
                if(s.page.equals("confirm"))s.pending="";
                if(parent.equals("detail")){
                    if(r!=null&&!s.page.equals("confirm"))s.detail=r.pack.id();
                    if(!catalog.containsKey(s.detail))parent="lobby";
                }
                if(r==null&&Set.of("room","controls","hud").contains(parent))parent="lobby";
                if(r!=null&&parent.equals("room")&&r.game!=null&&!r.building)parent="controls";
                open(p,parent);
            }
            case "directory"->open(p,"lobby");
            case "social"->{
                Social.require(r==null||r.game==null&&!r.building,"比赛期间暂停社交操作");
                open(p,"social");
            }
            case "view"->{
                if(r!=null&&r.observerBar(id)&&action.equals("view cycle")){
                    r.spectators.get(id).rotate(p,r);
                    open(p,"hud");
                    return;
                }
                Social.require(r!=null&&r.spectators.containsKey(id)&&r.liveMatch(),"请在观战期间使用");
                if(a.length==1){open(p,"controls");return;}
                r.spectators.get(id).select(p,r,a[1]);
                open(p,"hud");
            }
            case "controls"->open(p,"controls");
            case "profile","points","history"->{
                int page=a.length==1?0:Integer.parseInt(a[1]);
                switch(a[0]){
                    case "profile"->s.profilePage=page;
                    case "points"->s.pointsPage=page;
                    default->s.historyPage=page;
                }
                open(p,a[0]);
            }
            case "server"->open(p,action);
            case "occupied"->{s.occupiedOffset=a.length==1?0:Integer.parseInt(a[1]);open(p,"occupied");}
            case "page"->{s.offset=Integer.parseInt(a[1]);open(p,"lobby");}
            case "lobby"->{
                if(r!=null)remove(r,id,p,false);
                else if(!arenas.hall(id).isEmpty()){arenas.restore(p);display(p);}
                else arenas.hub.home(p);
                s.detail="";open(p,"lobby");
            }
            case "detail"->{
                if(!catalog.containsKey(a[1]))throw new IllegalArgumentException("玩法已停用");
                if(Lobby.enterHallOnSelection(r!=null,arenas.hall(id))){
                    String error=arenas.enterHall(p,a[1]);
                    if(!error.isEmpty())throw new IllegalStateException(error);
                    display(p);
                }
                s.detail=a[1];open(p,"detail");
            }
            case "hall"->{
                visitHall(p,a[1],r);
            }
            case "room","cancel"->{
                s.pending="";
                if(r==null)throw new IllegalStateException("尚未加入");
                open(p,r.game==null||r.building?"room":"hud");
            }
            case "limits"->{
                if(r==null||a.length!=2||!a[1].matches("[0-9]{1,3} +[0-9]{1,3}"))
                    throw new IllegalArgumentException("入房后使用 /sg limits 最低人数 上限");
                var bounds=a[1].split(" +");
                r.limits(id,Integer.parseInt(bounds[0]),Integer.parseInt(bounds[1]),now);
                open(p,"room");update(r);
            }
            case "pvp"->{
                if(r==null||a.length!=2||!Set.of("on","off").contains(a[1]))
                    throw new IllegalArgumentException("入房后使用 /sg pvp on 或 /sg pvp off");
                boolean before=r.pvp();
                r.pvp(id,a[1].equals("on"));
                if(before!=r.pvp())announce(r,"本局 PvP 已"+r.pvpLabel());
                open(p,"room");update(r);
            }
            case "species"->{
                if(r==null||a.length!=2)throw new IllegalArgumentException("请先入房并指定目标");
                r.selectProfile(id,a[1],now);
                announce(r,"目标已切换为 "+r.profile().label());
                open(p,"room");update(r);
            }
            case "mode"->{
                if(r==null||a.length!=2)throw new IllegalArgumentException("请先入房并指定模式");
                var previous=r.selectedMode();
                r.selectMode(id,a[1]);
                r.evaluate(now);
                if(previous!=r.selectedMode())announce(r,"模式已切换为 "+r.modeLabel());
                open(p,"room");update(r);
            }
            case "vote"->{
                if(r==null||r.game!=null||r.ballot==null||a.length!=2||!r.ballot.cast(id,a[1],now))
                    throw new IllegalStateException("投票已结束或地图无效");
                tell(p,"选票已记录，截止前可修改");
            }
            case "ready","unready"->{
                if(r==null)throw new IllegalStateException("尚未加入");
                boolean before=r.ready.contains(id);
                r.ready(id,action.equals("ready"),now);
                if(before!=r.ready.contains(id))announce(r,r.members.get(id)+(before?" §7取消了准备":" §a已准备"),true);
                update(r);
            }
            case "join"->{
                String target=a[1];
                Lobby.targetSlot(target); // Validate command input before opening a confirmation view.
                if(r!=null){
                    if(r.key.equals(target)){open(p,r.game==null||r.building?"room":"controls");return;}
                    confirm(p,"join "+target);return;
                }
                join(p,target,null);
            }
            case "exit","leave"->{
                if(r!=null)remove(r,id,p,!action.equals("exit"));
                if(action.equals("exit")){
                    close(p);arenas.restore(p);display(p);s.report=null;s.detail="";
                }else if(!arenas.hall(id).isEmpty())open(p,"detail");
                else open(p,"lobby");
            }
            case "confirm"->{
                if(r==null||!s.page.equals("confirm")||s.pending.isEmpty()||now>s.expires)
                    throw new IllegalStateException("确认已过期");
                String pending=s.pending;s.pending="";
                if(!pending.startsWith("join "))throw new IllegalStateException("确认已过期");
                try{join(p,pending.substring(5),r);}
                catch(RuntimeException failure){
                    if(seats.get(id)==r)act(p,"cancel");
                    throw failure;
                }
            }
            default->throw new IllegalArgumentException("未知操作");
        }
    }
    private void visitHall(ServerPlayer p,String game,Room from){
        Pack pack=catalog.get(game);
        if(pack==null)throw new IllegalStateException("玩法已停用");
        String error=from==null?arenas.enterHall(p,game)
            :arenas.transferToHall(p,from.pack.id(),from.slot,game);
        if(!error.isEmpty())throw new IllegalStateException(error);
        if(from!=null)remove(from,p.getUUID(),p,false,true);
        Session s=session(p);
        s.detail=game;
        display(p);
        open(p,"hud");
    }
    private void confirm(ServerPlayer p,String action){
        Session s=session(p);s.invalidate();s.pending=action;s.expires=now+200;
        open(p,"confirm");
    }
    String reason(Pack pack,int slot,UUID visitor){
        var r=rooms.get(pack.id()+":"+slot);
        if(r!=null&&!r.members.containsKey(visitor)&&!r.guests.contains(visitor)&&!r.permits(visitor,now,r.liveMatch()))
            return r.liveMatch()&&(!r.audience||!r.late)?"不开放观战":"限受邀玩家";
        return reason(pack,slot);
    }
    String reason(Pack pack,int slot){
        if(pack.mapped()&&!arenas.scenes.maps.available(pack.mapPool()))return "尚无通过预检的地图副本";
        String key=pack.id()+":"+slot;
        if(!arenas.available(pack.id()))return "未初始化或维度不足";
        if(blocked.contains(key))return "场地隔离";
        if(clearing.contains(key))return "清场中";
        Room r=rooms.get(key);
        if(r!=null&&r.liveMatch()&&r.pack.hash().equals(pack.hash()))return "";
        return r==null?"":r.unavailable(pack);
    }
    private void join(ServerPlayer p,String target,Room from){
        int slot=Lobby.targetSlot(target);
        Pack pack=catalog.get(target.substring(0,target.indexOf(':')));
        if(pack==null)throw new IllegalStateException("玩法已停用");
        String msg=reason(pack,slot);
        if(!msg.isEmpty())throw new IllegalStateException(msg);
        UUID id=p.getUUID();Room r=rooms.get(target);
        Social.require(r==null||r.permits(id,now,r.liveMatch()),"房间受限，请检查邀请、口令或观战设置");
        if(from==null&&social.leader(id)&&social.roster(id).size()>1&&(r==null||!r.liveMatch())){
            partyJoin(social.roster(id),target);return;
        }
        if(r==null)r=new Room(pack,slot);
        if(from!=null&&from==r)throw new IllegalStateException("已在该房间");
        String error=from==null?arenas.enter(p,pack.id(),slot)
            :arenas.transfer(p,from.pack.id(),from.slot,pack.id(),slot);
        if(!error.isEmpty())throw new IllegalStateException(error);
        if(from!=null)remove(from,id,p,false,true);
        if(r.liveMatch()){
            enterAudience(p,r);
            return;
        }
        r.add(id,p.getName().getString(),pack);
        r.evaluate(now);
        rooms.put(target,r);seats.put(id,r);
        display(p);
        Session s=session(p);s.report=null;s.pending="";s.detail="";
        tell(p,"已加入 "+target+" · "+(Wire.enhanced(p)?Pages.wording(pack.description()):Pages.goal(pack)+" · "+Pages.WIN));
        onPreparationEntry(p,r);
    }

    private void enterAudience(ServerPlayer p,Room r){
        UUID id=p.getUUID();
        try{
            arenas.spectate(p,r.pack.id(),r.slot);
            r.admitGuest(id);
            seats.put(id,r);
            var s=session(p);s.report=null;s.detail="";
            close(p);
            var view=new SpectatorView(now,shot(r));
            r.spectators.put(id,view);
            view.start(p,r);
            display(p);
            open(p,"hud");
            tell(p,"正在观战 "+r.pack.name()+" · "+r.slot+" 号房 · /sg view 视角 · /sg leave 退出");
        }catch(RuntimeException error){
            if(r.guests.contains(id))remove(r,id,p);
            else arenas.restore(p);
            throw error;
        }
    }

    private void endAudience(Room r){
        reconnectViews.values().removeIf(room->room==r);
        for(var id:List.copyOf(r.guests)){
            var p=player(id);
            try{
                remove(r,id,p,true);
                if(p!=null)tell(p,"本局观战已结束");
            }catch(RuntimeException failure){SmallGame.LOG.error("Observer restore "+r.key,failure);}
        }
    }

    private void announce(Room r,String text){announce(r,text,false);}
    private void announce(Room r,String text,boolean overlayBoth){
        for(UUID id:r.members.keySet()){
            var p=player(id);
            if(p!=null&&!r.offline.containsKey(id)){
                tell(p,text);
                if(overlayBoth||!Wire.enhanced(p))p.sendOverlayMessage(Component.literal(text));
            }
        }
    }
    private void onPreparationEntry(ServerPlayer p,Room r){
        if(Wire.enhanced(p)||p.containerMenu instanceof Vanilla.Menu)open(p,"room");
        else close(p);
        update(r);
    }

    void render(ServerPlayer p){
        if(SmallGame.watching(p,true))return;
        Session s=session(p);
        s.pendingView=false;
        if(s.page.isEmpty())return;
        // Respawn replaces the vanilla LocalPlayer and its menu. Wait for the new level.
        if(!Wire.enhanced(p)&&!s.canOpen(p,now)){
            s.invalidate();s.pendingView=true;
            return;
        }
        View v=Pages.build(this,p,s);
        if(v==null){close(p);return;}
        if(s.sent==null||!s.sent.buttons().equals(v.buttons())||!s.sent.title().equals(v.title())||!s.sent.page().equals(v.page()))
            s.key=Long.toString(++serial,36);
        View sent=new View(s.key,v.page(),v.title(),v.fields(),v.buttons(),now,v.deadline(),v.started());
        if(s.sent==null||!sent.page().equals(s.sent.page()))
            SmallGame.LOG.info("View {} {} {} fields={} actions={}",Wire.enhanced(p)?"enhanced":"vanilla",sent.page(),sent.title(),Lobby.socialPage(sent.page())?sent.fields().size():sent.fields().stream().map(Field::id).toList(),sent.buttons().size());
        s.sent=sent;
        String negotiation=Wire.negotiation(p);
        if(!negotiation.equals(s.negotiation)){
            s.negotiation=negotiation;
            SmallGame.LOG.info("SmallGame handshake: {}",negotiation);
        }
        if(Wire.enhanced(p))Wire.show(p,sent);else s.vanilla.show(p,sent);
    }
    private long serial;
    private void update(Room r){
        for(UUID id:r.viewers()){
            var p=player(id);
            if(p==null||r.offline.containsKey(id))continue;
            if(r.game==null&&r.ballot==null&&session(p).page.equals("vote")){
                open(p,"hud");
                continue;
            }
            if(!Wire.enhanced(p)){
                if(r.game==null)session(p).vanilla.preparation(p,r);
                else if(r.building)session(p).vanilla.clearSide(p);
            }
            render(p);
        }
    }
    private void returnFromRoom(ServerPlayer p,Room r,boolean normal){
        if(!(p.containerMenu instanceof Vanilla.Menu))close(p);
        Session s=session(p);
        s.pending="";s.detail="";
        if(normal&&!stopped&&catalog.containsKey(r.pack.id())){
            String error=arenas.enterHall(p,r.pack.id());
            if(error.isEmpty()){
                s.detail=r.pack.id();
                tell(p,"已返回 "+r.pack.name()+" 大厅 · 第一格打开面板 · /hub 返回主城");
            }else tell(p,error+"，恢复入场前位置");
        }
        if(s.detail.isEmpty())arenas.restore(p);
        display(p);
        if(p.containerMenu instanceof Vanilla.Menu)open(p,s.detail.isEmpty()?"lobby":"detail");
        else if(!s.detail.isEmpty())open(p,"hud");
    }
    private void remove(Room r,UUID id,ServerPlayer p){remove(r,id,p,false);}
    private void remove(Room r,UUID id,ServerPlayer p,boolean toHall){remove(r,id,p,toHall,false);}
    private void remove(Room r,UUID id,ServerPlayer p,boolean toHall,boolean transferring){
        var departure=r.departure(id);
        if(departure!=null)saveResults(r,List.of(departure));
        if(r.rolePlan!=null&&r.game==null&&p!=null)p.sendOverlayMessage(Component.empty());
        if(r.roleRuntime!=null&&p!=null)r.roleRuntime.detach(p);
        if(r.search!=null&&p!=null)r.search.detach(p);
        if(r.game!=null&&r.game.pickups!=null)r.game.pickups.detach(id);
        if(r.guests.contains(id)&&r.projection!=null)r.projection.detach(id);
        if(r.supplies!=null&&!r.guests.contains(id))r.supplies.leave(id);
        if(r.opening!=null)r.opening.detach(p);
        var view=r.spectators.remove(id);
        if(view!=null)view.detach(p);
        if(p!=null && r.wolves!=null)r.wolves.reset(p);
        cancelDig(id);seats.remove(id);r.items.remove(id);r.holders.remove(id);r.contact.remove(id);
        if(!r.guests.remove(id))r.remove(id,r.game!=null&&r.game.ownership()!=null?now+1:now);
        try{
            if(p!=null&&!transferring)returnFromRoom(p,r,toHall);
        }catch(RuntimeException failure){
            blocked.add(r.key);SmallGame.LOG.error("Player restore "+r.key,failure);
            throw new IllegalStateException("恢复失败，已隔离房间，请重连恢复",failure);
        }finally{
            if(r.building&&!r.members.isEmpty()&&!stopped)restartPreparation(r);
            else if(r.building)finish(r,false);
            else if(r.members.isEmpty()&&r.game==null)rooms.remove(r.key);
            else if(r.game==null)update(r);
        }
    }
    private void restartPreparation(Room r){
        boolean returnToBench=r.skyWait&&r.copy!=null||r.opening!=null;
        for(var id:r.members.keySet()){
            var p=player(id);
            if(p==null||p.hasDisconnected())continue;
            if(r.opening!=null)r.opening.detach(p);
            if(returnToBench)arenas.bench(p,r.pack.id(),r.slot);
        }
        terrain.remove(r);
        var cleanup=r.restartPreparation(now);
        clearing.add(r.key);terrain.addLast(cleanup);
        for(var id:r.members.keySet()){
            var p=player(id);
            if(p!=null&&!p.hasDisconnected()){display(p);open(p,"hud");}
        }
        announce(r,r.countdown!=0?"人数变化，保留准备状态并继续开局":"人数不足，已留在准备大厅等待补位",true);
    }
    // JOIN can fire before vanilla registers the player in its initial level.
    // Cross-level placement must wait until that registration is complete.
    final Set<ServerPlayer> arrivals=new LinkedHashSet<>();
    private void connect(ServerPlayer p){
        UUID id=p.getUUID();Room r=seats.get(id);
        try{
            if(!arenas.recoverInventory(p))arenas.hub.home(p);
            var report=reports.take(id,now);
            var previous=reconnectViews.remove(id);
            if(r!=null&&r.returnAt==0&&r.offline.getOrDefault(id,Long.MAX_VALUE)<=now){
                remove(r,id,null);
                r=null;
            }
            if(r==null&&previous!=null&&previous.resumeWatch(id)&&rooms.get(previous.key)==previous&&!blocked.contains(previous.key)){
                String reason=arenas.enter(p,previous.pack.id(),previous.slot);
                if(!reason.isEmpty())throw new IllegalStateException(reason);
                enterAudience(p,previous);
                return;
            }
            if(r==null||!r.offline.containsKey(id)){
                if(r==null&&report!=null){
                    session(p).report=report;
                    tell(p,"上局个人战报仍有效 · /sg report");
                }
                return;
            }
            if(r.returnAt!=0){
                remove(r,id,null);
                if(report!=null){session(p).report=report;tell(p,"上局个人战报仍有效 · /sg report");}
                return;
            }
            String reason=arenas.enter(p,r.pack.id(),r.slot);
            if(!reason.isEmpty())throw new IllegalStateException(reason);
            if(r.supplies!=null&&r.game.alive(id)&&!arenas.supplyBackup(id))throw new IllegalStateException("重连背包备份失败");
            if(r.game!=null&&!r.out(id)){
                try{arenas.resume(p,r.pack.id(),r.slot,r.suspended.get(id));}
                catch(IllegalArgumentException invalidPosition){
                    remove(r,id,null);
                    if(!r.resumeWatch(id)){arenas.restore(p);return;}
                    enterAudience(p,r);
                    return;
                }
            }
            if(r.supplies!=null&&r.game.alive(id))r.supplies.resume(p);
            r.suspended.remove(id);r.offline.remove(id);
            r.resumeReady(id,now);
            if(r.roleRuntime!=null)r.roleRuntime.resume(id);
            if(r.game!=null&&r.out(id)){
                arenas.spectate(p,r.pack.id(),r.slot);
                watch(r,id,shot(r),null);
            }
            open(p,r.game==null||r.building?"room":"hud");
        }catch(Exception ex){
            if(r!=null&&seats.get(id)==r)remove(r,id,p);
            tell(p,"重连恢复失败 "+ex.getMessage());SmallGame.LOG.error("Reconnect",ex);
        }
    }
    void disconnect(ServerPlayer p){
        Arenas.clearLobbySpeed(p);
        gates.detach(p.getUUID());
        social.disconnect(p.getUUID());
        arenas.scenes.drop(p.getUUID());
        arrivals.remove(p);
        var receipt=sessions.get(p.getUUID());
        if(receipt!=null)reports.save(p.getUUID(),receipt.report,now);
        cancelDig(p.getUUID());
        UUID id=p.getUUID();Room r=seats.get(id);
        try{
            if(r!=null&&r.liveMatch())reconnectViews.put(id,r);
            if(r!=null&&r.guests.contains(id)){
                if(r.search!=null)r.search.detach(p);
                if(r.roleRuntime!=null)r.roleRuntime.detach(p);
                remove(r,id,null);
                arenas.disconnect(p);
                return;
            }
            if(r!=null && r.wolves!=null)r.wolves.reset(p);
            if(r!=null&&r.roleRuntime!=null)r.roleRuntime.disconnect(p);
            if(r!=null&&r.supplies!=null){r.supplies.disconnect(p);}
            var anchor=r!=null&&r.search!=null?r.search.anchor(id):null;
            if(r!=null&&r.search!=null)r.search.detach(p);
            if(r!=null&&r.projection!=null)r.projection.disconnect(id);
            if(r!=null){r.items.remove(id);r.offlineItems(id);}
            if(r!=null&&r.returnAt==0&&!r.building&&r.pack.grace()>0&&(r.game==null||r.game.alive(id)||r.roleRuntime!=null)){
                if(r.game!=null)r.suspended.put(id,anchor!=null?anchor:arenas.foot(p,r.pack.id(),r.slot));
                r.offline.put(id,now+20L*r.pack.grace());r.ready.remove(id);r.countdown=0;r.ballot=null;r.votingMaps=null;
                if(r.game==null){announce(r,r.members.get(id)+" 已掉线，准备已取消");update(r);}
            }else if(r!=null)remove(r,id,null);
            arenas.disconnect(p);
        }catch(Exception e){SmallGame.LOG.error("Disconnect recovery",e);}
        finally{timers.clear(p);sessions.remove(id);}
    }
    void tick(){
        now++;
        arenas.scenes.tick();
        long t=System.nanoTime();
        if(now%200==0)reports.expire(now);
        if(!arrivals.isEmpty()){
            var joined=List.copyOf(arrivals);
            arrivals.clear();
            for(var p:joined)if(!p.hasDisconnected()&&player(p.getUUID())==p)connect(p);
        }
        try{arenas.tick();}catch(Exception e){SmallGame.LOG.error("Arena tick",e);}
        for(var r:List.copyOf(rooms.values())){
            try{advance(r);}
            catch(Exception ex){
                SmallGame.LOG.error("Abort {} {} {}",r.key,r.match,r.pack.hash(),ex);
                finish(r,false);
            }
        }
        terrainStep();
        for(var p:server.getPlayerList().getPlayers()){
            arenas.hub.tick(p,now);
            arenas.updateLobbySpeed(p);
            gates.tick(this,p,now);
            display(p);
            Session s=sessions.get(p.getUUID());
            if(s==null)continue;
            if(s.pendingView&&s.canOpen(p,now))render(p);
            if(s.report!=null){
                if(now>=s.report.expires()){
                    s.report=null;
                    if(s.page.equals("result"))close(p);
                }
            }
            if(now%20!=0)continue;
            if(Lobby.directory(s.page)||s.page.equals("detail")||s.page.equals("server"))render(p);
            if(s.page.equals("confirm")&&now>s.expires&&seats.containsKey(p.getUUID()))act(p,"cancel");
        }
        long took=System.nanoTime()-t;maxNanos=Math.max(maxNanos,took);totalNanos+=took;samples++;
    }
    private void resetLanding(Room r){
        var match=r.game.landing;
        for(var id:List.copyOf(match.resets)){
            if(r.offline.containsKey(id))continue;
            match.resets.remove(id);
            if(!r.game.alive(id))continue;
            var p=player(id);
            if(p==null||p.level()!=r.matchLevel||seats.get(id)!=r)continue;
            var pos=match.spawn(match.seats.indexOf(id));
            var b=Arenas.center(r.slot).offset(pos.x(),pos.y(),pos.z());
            if(!r.matchLevel.hasChunkAt(b)||!r.matchLevel.getBlockState(b).isCollisionShapeFullBlock(r.matchLevel,b)
                ||!r.matchLevel.isEmptyBlock(b.above())||!r.matchLevel.isEmptyBlock(b.above(2)))
                throw new IllegalStateException("跳台不可用");
            Arenas.teleport(p,r.matchLevel,b.getX()+.5,b.getY()+1,b.getZ()+.5,match.player(id).side.ordinal()*90f,25);
        }
    }
    private void advanceTargets(Room r){
        var targets=r.game.targets;
        var online=new HashSet<Integer>();
        var players=new ArrayList<ServerPlayer>();
        for(int i=0;i<targets.seats.size();i++){
            var id=targets.seats.get(i);
            var p=player(id);
            if(p!=null && seats.get(id)==r && r.game.alive(id) && !p.isSpectator() && p.level()==r.matchLevel){
                online.add(i);
                players.add(p);
            }
        }
        r.wolves.prepare(targets,Math.toIntExact(now-r.start),players);
        targets.tick(Math.toIntExact(now-r.start),online,r.wolves);
        r.wolves.moveTargets(players);
        String notice=targets.notice(Math.toIntExact(now-r.start));
        if(!notice.isEmpty())announce(r,notice,true);
    }
    private static void closeTargets(Room r){
        if(r.roleRuntime!=null){r.roleRuntime.close();r.roleRuntime=null;}
        if(r.search!=null){r.search.close();r.search=null;r.game.search.input=null;}
        if(r.wolves!=null){r.wolves.close();r.wolves=null;}
    }
    private void advance(Room r){
        if(r.returnAt!=0){
            if(now>=r.returnAt||r.members.isEmpty())finish(r,true);
            else{
                observe(r);
                if((r.returnAt-now)%20==0)for(UUID id:r.spectators.keySet()){
                    var p=player(id);
                    if(p!=null&&(session(p).page.equals("hud")||session(p).page.equals("result")))render(p);
                }
            }
            return;
        }
        for(var e:Map.copyOf(r.offline).entrySet())if(now>=e.getValue())remove(r,e.getKey(),null);
        if(r.members.isEmpty()){finish(r,false);return;}
        if(r.game==null){
            if(r.rolePlan!=null&&now%4==0)for(var id:r.members.keySet()){
                var p=player(id);
                if(p==null||r.offline.containsKey(id))continue;
                long age=now-r.probabilitySince.computeIfAbsent(id,k->now);
                if(age<=20||age%20==0)p.sendOverlayMessage(Component.literal(roleHistory.estimate(r,id,(int)Math.min(age,20))));
            }
            if(r.countdown!=0&&!clearing.contains(r.key)&&!blocked.contains(r.key)){
                if(r.rolePlan!=null){
                    var before=r.ballot;
                    try{
                        if(before==null)r.weights=roleHistory.seats(r.pack.id(),r.members.keySet());
                        if(!r.poll(arenas.scenes.maps,previousMaps.get(r.key),now)){
                            r.countdown=r.ballot.deadline;
                            if(before!=r.ballot)for(var id:r.members.keySet())open(player(id),"vote");
                            return;
                        }
                    }catch(IllegalArgumentException|IllegalStateException e){
                        r.ready.clear();r.countdown=0;r.ballot=null;r.votingMaps=null;
                        announce(r,e.getMessage());update(r);return;
                    }
                    announce(r,"本局地图 · "+r.copy.entry().card().title());
                }
                r.previousFootprint=previousFootprints.get(r.key);
                r.begin(now,arenas.scenes.rules,social::roster);
                r.building=true;
                r.countdown=now+(r.rolePlan==null?r.prepareTicks:r.rolePlan.clock().prepare());
                for(UUID id:r.members.keySet()){
                    var p=Objects.requireNonNull(player(id));
                    session(p).report=null;
                    close(p);
                    if(r.copy!=null){
                        p.sendOverlayMessage(Component.empty());
                        if(r.copy.large())continue;
                        var card=r.copy.entry().card();
                        var pursuit=r.rolePlan.pursuit();
                        RoleRuntime.title(p,pursuit.title(card),pursuit.sourceTitles().containsKey(card.id())
                            ?card.title()+" · "+r.modeLabel():"本局地图 · "+r.modeLabel());
                    }
                }
                SmallGame.LOG.info("Construction {} tick={} columns={} countdownEnd={}",r.key,now,r.game.board().cells().size(),r.countdown);
                terrain.addLast(r);update(r);
            }else if(now%10==0)update(r);
            return;
        }
        if(r.opening!=null||r.skyWait){
            if(r.skyWait?now>=r.countdown:r.opening.complete(r,now)){
                var players=r.members.keySet().stream().map(this::player).map(Objects::requireNonNull).toList();
                if(r.copy!=null)previousMaps.put(r.key,r.copy.entry().card().id());
                if(r.game.cover()!=null)previousFootprints.put(r.key,r.game.board().footprint());
                if(r.skyWait){
                    arenas.start(r.pack.id(),r.slot,r.game.board(),players);
                    r.skyWait=false;
                }else r.opening.release();
                r.opening=null;
                r.countdown=0;
                r.game.rebase(now);r.start=now;r.building=false;
                if(r.game.roles!=null){
                    r.roleRuntime=new RoleRuntime(r);
                    if(!r.practice)roleHistory.start(r.pack.id(),r.match,r.members.keySet(),r.game.roles);
                }
                if(r.game.supply!=null){
                    r.supplies=new SupplyRuntime(r,arenas);
                    r.supplies.tick(now,players);
                }
                if(r.game.targets!=null){
                    r.wolves=arenas.createTargets(r.pack.id(),r.slot,r.game.targets);
                    advanceTargets(r);
                }
                if(r.game.zones!=null){
                    r.projection=new ZoneDisplay(r);
                    r.game.project(r.projection);
                }
                if(r.game.search!=null){
                    r.search=new SearchDisplay(r,arenas.effects(r.pack.id(),r.slot));
                    r.game.search.input=r.search::tick;
                    r.search.tick();
                }
                if(r.game.landing!=null)resetLanding(r);
                r.grantItems(now);
                r.holders.sync(r,now);
                if(r.profile()!=null)SmallGame.LOG.info("Target profile {} {}",r.key,r.profile().id());
                SmallGame.LOG.info("Started {} {} revision {} layers {} tick={}",r.key,r.match,r.pack.hash(),r.game.board().layers(),now);
                Map<Integer,StringJoiner> names=new HashMap<>();
                if(r.teams!=null)r.members.forEach((id,name)->names.computeIfAbsent(r.teams.index(id),k->new StringJoiner("、")).add(name));
                for(var p:players){
                    if(r.teams!=null){
                        String team=r.teams.name(p.getUUID());
                        tell(p,team+" · "+names.get(r.teams.index(p.getUUID())));
                    }
                    if(r.game.roles==null)RoleRuntime.title(p,Pages.headline(r),Pages.victory(r));
                    tell(p,"§e玩法目标 §f"+r.pack.name()+" · "+r.modeLabel()+" · "+Pages.objective(r));
                    tell(p,"§a获胜条件 §f"+Pages.victory(r));
                    if(r.practice)tell(p,"练习局 · 不记录战绩与大厅积分");
                    session(p).pending="";open(p,"hud");
                }
            }
            return;
        }
        if(r.building)return;
        Map<UUID,Foot> feet=HashMap.newHashMap(r.members.size());
        for(UUID id:r.members.keySet()){
            if(!r.game.alive(id)||r.offline.containsKey(id))continue;
            var p=player(id);
            var anchor=r.search==null?null:r.search.anchor(id);
            if(p!=null)feet.put(id,anchor!=null?anchor:arenas.foot(p,r.pack.id(),r.slot));
        }
        for(UUID id:feet.keySet())r.playTicks.merge(id,1L,Long::sum);
        if(r.wolves!=null)advanceTargets(r);
        if(r.supplies!=null)r.supplies.before(now,feet);
        if(r.game.ownership()!=null&&r.game.ownership().assist!=null){
            for(var id:r.contact.drain()){
                var sender=player(id);
                if(sender!=null&&r.contact.attack(r,sender,-1,now)){
                    tell(sender,"已传出标记");
                    r.holders.sync(r,now,(ServerPlayer)r.matchLevel.getEntity(r.contact.recipient()));
                    update(r);
                }
            }
        }
        if(r.roleRuntime!=null)r.roleRuntime.before(now-r.start);
        r.game.tick(now,feet,arenas.effects(r.pack.id(),r.slot));
        if(r.roleRuntime!=null)r.roleRuntime.after();
        if(r.game.territory!=null&&r.game.territory.tools!=null){
            for(UUID id:feet.keySet()){
                var viewer=player(id);
                if(viewer==null||viewer.level()!=r.matchLevel)continue;
                display(viewer);
                AreaDisplay.show(r,viewer,feet.get(id));
            }
        }
        if(r.game.landing!=null&&!r.game.done())resetLanding(r);
        if(r.supplies!=null){
            if(r.game.done()){r.supplies.close();r.supplies=null;}
            else r.supplies.tick(now,feet.keySet().stream().filter(id->!r.offline.containsKey(id)).map(this::player).filter(Objects::nonNull).toList());
        }
        boolean roleChanged=false;
        if(r.game.ownership()!=null){
            r.contact.tick(r,now);
            roleChanged=r.holders.sync(r,now);
        }
        if(!r.game.done() && r.game.cover()!=null && r.game.cover().segmented()){
            var surface=r.game.cover();
            if(surface.collapse!=null){
                var collapse=surface.collapse;
                var message=collapse.advance(now-r.start);
                if(!message.isEmpty())announce(r,message,true);
                harvestWrites+=collapse.drain(surface,Math.min(224,Arenas.WRITE_LIMIT-harvestWrites),cell->arenas.collapse(r,cell),cell->arenas.restoreCenter(r,cell));
            }
            if(surface.hasIce()){
                var onIce=new HashSet<Pos>();
                for(var entry:feet.entrySet())if(r.game.alive(entry.getKey())){
                    var f=entry.getValue();
                    var p=new Pos((int)Math.floor(f.x()),0,(int)Math.floor(f.z()));
                    if(surface.ice(p)>0&&Math.abs(f.y()-surface.ice(p)-1)<.02)onIce.add(p);
                }
                for(var p:surface.stood(onIce))shatter(r,p);
            }
            for(UUID id:r.members.keySet()){
                Session s=sessions.get(id);
                if(s==null || s.dig==null)continue;
                var miner=player(id);
                if(miner==null)cancelDig(id);else tickDig(miner,s);
                if(r.finished)return;
            }
        }
        if(r.game.done()){
            if(r.roleRuntime!=null)r.roleRuntime.reveal();
            endAudience(r);
            closeTargets(r);
            r.returnAt=now+(r.rolePlan==null?SpectatorView.SETTLEMENT:r.rolePlan.clock().result());
            r.items.clear();
            if(r.game.retained!=null)r.game.retained.clear();
            if(r.game.pickups!=null)r.game.pickups.clear();
            var shot=shot(r);
            SmallGame.LOG.info("Settlement {} tick={} returnAt={}",r.key,now,r.returnAt);
            var receipts=new LinkedHashMap<UUID,MatchReport>();
            var results=new ArrayList<Career.Entry>();
            for(UUID id:r.members.keySet()){
                var report=MatchReport.create(r,id,now);
                receipts.put(id,report);
                results.add(new Career.Entry(id,r.members.get(id),report.result().label,
                    r.playTicks.getOrDefault(id,0L),report.place()+" · "+report.personal()));
            }
            saveResults(r,results);
            receipts.forEach((id,report)->{
                if(r.offline.containsKey(id))reports.save(id,report,now);
                else watch(r,id,shot,report);
            });
            return;
        }
        if(r.teams==null&&r.game.winner()!=null&&r.lockedWinnerName==null){
            UUID winner=r.game.winner();
            r.lockedWinnerName=r.members.get(winner);
            SmallGame.LOG.info("Solo challenge {} tick={}",r.key,now);
            for(UUID id:r.members.keySet()){
                var p=player(id);
                if(p!=null)tell(p,id.equals(winner)?"胜局已锁定 · 继续挑战生存时间":"对手已锁定胜局 · 挑战结束后统一结算");
            }
        }
        boolean granted=r.grantItems(now);
        if(r.game.retained!=null)granted|=r.game.retained.tick(r,now,feet);
        if(r.game.pickups!=null)granted|=r.game.pickups.tick(r,now,feet);
        r.items.tick(r,server,now);
        for(UUID id:r.members.keySet())if(r.out(id)&&!r.offline.containsKey(id)&&!r.spectators.containsKey(id))
            watch(r,id,shot(r),null);
        observe(r);
        if(roleChanged||granted||now%5==0)update(r);
    }

    private SpectatorView.Shot shot(Room r){
        if(r.copy!=null)return new SpectatorView.Shot(net.minecraft.world.phys.Vec3.atBottomCenterOf(
            r.mapOrigin().offset(r.copy.spectator()).above()).add(0,1.62,0),0,15);
        double height=161;
        for(UUID id:r.members.keySet()){
            if(!r.game.alive(id)||r.offline.containsKey(id))continue;
            var p=player(id);
            if(p!=null){height=p.getY();break;}
        }
        return SpectatorView.overview(r,height);
    }
    private void saveResults(Room r,List<Career.Entry> results){
        if(r.practice)return;
        career.record(new Career.Batch(r.match,System.currentTimeMillis(),r.pack.id(),r.pack.name(),r.modeLabel(),r.slot,results));
    }
    private void watch(Room r,UUID id,SpectatorView.Shot shot,MatchReport report){
        boolean terminal=report!=null;
        var p=player(id);
        if(p==null||p.hasDisconnected())return;
        cancelDig(id);
        r.items.remove(id);
        var previous=r.spectators.put(id,new SpectatorView(now,shot));
        if(previous!=null)previous.detach(p);
        Session s=session(p);
        s.pending="";
        if(p.containerMenu!=p.inventoryMenu)p.closeContainer();
        close(p);
        r.spectators.get(id).start(p,r);
        display(p);
        if(terminal){
            s.report=report;
            s.report.scene(p);
            open(p,"hud");
            tell(p,"赛后飞行 "+(r.returnAt-now)/20+" 秒 · 人数足够自动开局 · 1 面板 · 5 视角 · 9 退出");
            if(r.game.search!=null&&!r.game.search.reveal.isEmpty())tell(p,"幸存藏点（相对场心） "+r.game.search.reveal);
        }else{
            MatchReport.eliminated(p,r.game,id);
            open(p,"hud");
            tell(p,"1 指南针打开面板 · 5 中继器切换视角 · 9 退出房间");
        }
    }
    private void observe(Room r){
        for(var entry:r.spectators.entrySet()){
            var p=player(entry.getKey());
            if(p!=null&&entry.getValue().tick(p,r,now)){
                open(p,"hud");
                tell(p,"1 指南针打开面板 · 5 中继器切换视角 · 9 退出房间");
            }
        }
    }
    private final Set<String> clearing=new HashSet<>();
    private final Deque<Room> terrain=new ArrayDeque<>();
    // One shared budget for construction and teardown, rotating across active jobs.
    private int[] shares=new int[0];
    private void terrainStep(){
        int budget=Arenas.WRITE_LIMIT-harvestWrites;
        harvestWrites=0;
        int jobs=terrain.size();
        if(jobs==0||budget<3)return;
        if(jobs==1&&terrain.getFirst().copy!=null&&terrain.getFirst().copy.large())budget+=3072;
        if(shares.length<jobs)shares=new int[jobs];
        int i=0;
        boolean triple=true;
        for(Room r:terrain){
            int elapsed=(int)Math.min(Arenas.PREPARE,now-r.start);
            int demand=r.sceneReady&&!r.finished?0:arenas.demand(r.pack.id(),r.slot,elapsed,r.finished);
            if(demand>0&&(!arenas.tripleCost(r.pack.id(),r.slot)||demand%3!=0))triple=false;
            shares[i++]=demand;
        }
        int count=TerrainBudget.allocate(shares,jobs,budget,triple);
        for(i=0;i<count;i++){
            Room job=terrain.removeFirst();
            if(shares[i]==0&&!job.finished&&!job.sceneReady)terrain.addLast(job);
            else advanceTerrain(job,shares[i]);
        }
        if(count==jobs&&terrain.size()>1)terrain.addLast(terrain.removeFirst());
    }
    private void advanceTerrain(Room r,int budget){
        try{
            if(r.finished){
                if(r.restoreLayout?arenas.resetStep(r.pack.id(),r.slot,budget):arenas.clearStep(r.pack.id(),r.slot,budget))clearing.remove(r.key);
                else terrain.addLast(r);
                return;
            }
            if(!r.sceneReady&&arenas.buildStep(r.pack.id(),r.slot,r.game,budget,(int)Math.min(Arenas.PREPARE,now-r.start))){
                r.sceneReady=true;
                SmallGame.LOG.info("SceneReady {} tick={}",r.key,now);
            }
            if(!r.sceneReady||r.copy==null&&now<r.countdown){
                terrain.addLast(r);return;
            }
            var players=r.members.keySet().stream().map(this::player).map(Objects::requireNonNull).toList();
            if(r.copy!=null)arenas.stage(r.pack.id(),r.slot,players);
            var origin=arenas.origin(r.pack.id(),r.slot);
            r.shiftX=origin.getX()-512*r.slot;
            r.shiftZ=origin.getZ();
            r.matchLevel=players.getFirst().level();
            r.skyWait=true;
            r.countdown=now+(r.copy==null?0:Prebuilt.WAIT_TICKS);
            if(r.copy!=null){
                var card=r.copy.entry().card();
                for(var p:players)RoleRuntime.title(p,r.rolePlan.pursuit().title(card),"地图上方准备 · 5 秒后进入出生点");
            }
            SmallGame.LOG.info("SkyWait {} tick={} startAt={}",r.key,now,r.countdown);
        }catch(Exception e){
            if(r.finished){blocked.add(r.key);SmallGame.LOG.error("Quarantine "+r.key,e);}
            else{
                if(e instanceof IllegalArgumentException){
                    announce(r,"场地预检失败 "+e.getMessage());
                    SmallGame.LOG.warn("Build rejected {} {}",r.key,e.getMessage());
                }else SmallGame.LOG.error("Build aborted "+r.key,e);
                if(r.copy!=null&&r.building&&r.opening==null&&r.matchLevel==null
                        &&arenas.stillWaiting(r.pack.id(),r.slot,r.members.keySet())){
                    var cleanup=r.cancelMapBuild();
                    clearing.add(r.key);
                    terrain.addLast(cleanup);
                    announce(r,"地图加载失败，已保留席位。清场后可重新准备。",true);
                    return;
                }
                finish(r,false);
            }
        }
    }
    void finish(Room r,boolean success){
        if(r.finished)return;
        endAudience(r);
        for(UUID id:r.members.keySet())cancelDig(id);
        if(r.supplies!=null)r.supplies.close();
        r.supplies=null;
        r.contact.close();
        r.holders.clear();
        closeTargets(r);
        if(!r.finish())return;
        rooms.remove(r.key);
        Room next=success&&!stopped?r.nextRound(catalog.get(r.pack.id())):null;
        SmallGame.LOG.info("Finish {} {} {} tick={}",r.key,r.match,!success?"中止":r.game.winner()==null && r.game.champions.isEmpty()?"无人获胜":"有冠军",now);
        for(UUID id:r.members.keySet()){
            seats.remove(id);
            ServerPlayer p=player(id);
            if(p==null||r.offline.containsKey(id))continue;
            try{
                if(r.opening!=null)r.opening.detach(p);
                var view=r.spectators.remove(id);
                if(view!=null)view.detach(p);
                Session s=session(p);
                if(next!=null&&!p.hasDisconnected()&&arenas.transfer(p,r.pack.id(),r.slot,r.pack.id(),r.slot).isEmpty()){
                    close(p);
                    next.add(id,r.members.get(id),next.pack);
                    seats.put(id,next);
                    rooms.put(next.key,next);
                    display(p);
                }else returnFromRoom(p,r,success);
                if(success){
                    if(s.report==null)s.report=MatchReport.create(r,id,now);
                    s.report.sendChat(p);
                }else {s.report=null;tell(p,"本局中止，已退出房间");}
            }catch(Exception e){blocked.add(r.key);SmallGame.LOG.error("Player restore "+r.key,e);}
        }
        if(next!=null){
            next.evaluate(now);
            for(UUID id:next.members.keySet())open(player(id),"hud");
        }
        if(r.game!=null){
            r.restoreLayout=success&&!stopped&&r.copy==null;
            terrain.remove(r);clearing.add(r.key);terrain.addLast(r);
        }
    }
    void stop(){
        stopped=true;loader.shutdownNow();career.close();roleHistory.close();
        for(var r:List.copyOf(rooms.values()))finish(r,false);
        for(var r:terrain)try{arenas.clear(r.pack.id(),r.slot);}
        catch(Exception e){SmallGame.LOG.error("Shutdown cleanup "+r.key,e);}
        terrain.clear();
        for(var p:server.getPlayerList().getPlayers()){
            Arenas.clearLobbySpeed(p);
            timers.clear(p);close(p);
            try{arenas.restore(p);display(p);}catch(RuntimeException ex){SmallGame.LOG.error("Hall restore",ex);}
            Wire.disconnect(p);
        }
        try{arenas.releaseParked();}catch(RuntimeException ex){SmallGame.LOG.error("保留场地恢复记录",ex);}
        arenas.scenes.stop();
        gates.clear();
        arenas.hub.stop();
    }
}
