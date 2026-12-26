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
        boolean dedicated=net.fabricmc.loader.api.FabricLoader.getInstance().getEnvironmentType()==net.fabricmc.api.EnvType.SERVER;
        Wire.register(dedicated);
        InventoryLock.register(dedicated);
        if(!dedicated)return; // Integrated worlds (including Open to LAN) never own a platform.
        FairSession.register();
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
            input(sender);
            var r=live==null?null:live.seats.get(sender.getUUID());
            if(r!=null&&r.contest!=null){if(!r.guests.contains(sender.getUUID()))r.contest.chat(sender,message.signedContent());return false;}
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
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{if(live!=null)live.stop();MusicFiles.clear();live=null;});
        ServerTickEvents.END_SERVER_TICK.register(s->{if(live!=null){live.tick();MusicFiles.tick();}});
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.LEAVE.register(p->{
            if(live!=null)live.disconnect(p);
            Wire.disconnect(p);
        });
        ServerPlayConnectionEvents.JOIN.register((h,sender,s)->{
            if(live!=null){
                live.roster.join(h.getPlayer().getGameProfile().name());
                live.arrivals.add(h.getPlayer());
            }
        });
    }
    static void command(CommandSourceStack src,String input){
        if(src.getPlayer()!=null)SmallGame.input(src.getPlayer());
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
    static ContestHost contest(ServerPlayer p){
        var r=live==null?null:live.seats.get(p.getUUID());return r==null?null:r.contest;
    }
    public static boolean plotCreative(ServerPlayer p){
        var host=contest(p);
        return host!=null&&host.nativeBuild(p);
    }
    public static boolean plotInside(ServerPlayer p,BlockPos pos){
        var host=contest(p);return host!=null&&host.editable(p,pos);
    }
    public static boolean plotEntity(ServerPlayer p,int target){
        var host=contest(p);return host!=null&&host.createdEntity(p,target);
    }
    public static boolean plotVendor(ServerPlayer p,int target){
        var host=contest(p);
        return host!=null&&host.merchant(p,target);
    }
    public static boolean fireProtected(ServerLevel level,BlockPos pos){
        return ContestHost.fireProtected(level,pos);
    }
    public static boolean contestSlot(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket packet){
        var host=contest(p);if(host==null)return false;host.slot(p,packet);return true;
    }
    public static void manualMode(ServerPlayer p,net.minecraft.world.level.GameType mode){
        if(live!=null)live.session(p).access.remember(p,mode);
    }
    static boolean pinned(ServerPlayer p){
        var s=live==null?null:live.sessions.get(p.getUUID());
        return s!=null&&s.access.pinned(p);
    }
    public static void input(ServerPlayer p){
        if(live!=null&&p.level().getServer().isSameThread()&&live.seats.containsKey(p.getUUID()))live.session(p).activity.input();
    }
    public static boolean concealed(ServerPlayer subject,ServerPlayer viewer){
        if(live==null||subject==viewer)return false;
        Room r=live.seats.get(subject.getUUID());
        if(r!=null&&r.observing(subject.getUUID()))
            return r!=live.seats.get(viewer.getUUID())||!r.observing(viewer.getUUID());
        if(r!=null&&r.contest!=null&&r.awards==null&&r==live.seats.get(viewer.getUUID())&&r.members.containsKey(subject.getUUID()))return false;
        if(r!=null&&(r.contest!=null||r.returnAt!=0||r.guests.contains(subject.getUUID())))return true;
        if(r==null||r.game==null||r.game.search==null)return false;
        if(r.game.done())return r.search!=null&&r.search.revealUntil!=0;
        var m=r.game.search;
        if(m.round.infection&&m.round.seeking(m.index(subject.getUUID()))&&m.round.seeking(m.index(viewer.getUUID())))return true;
        return m.round.hiding(m.index(subject.getUUID()))||r!=live.seats.get(viewer.getUUID())||
            r.search!=null&&r.search.roles.get(viewer.getUUID())==SearchRound.Role.WAIT;
    }
    public static boolean pickShape(ServerPlayer p,BlockPos pos){
        if(contest(p)!=null){contest(p).pick(p,pos);return true;}
        Room r=live==null?null:live.seats.get(p.getUUID());
        return r!=null&&r.search!=null&&r.search.pick(p,pos);
    }
    public static void inspect(ServerPlayer p){
        if(contest(p)!=null){contest(p).swing(p);return;}
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.spectators.get(p.getUUID()) instanceof SpectatorView view&&live.now>view.suppressAimThrough)view.aim(p,r);
        if(r!=null&&r.search!=null)r.search.input(p,true);
        if(assisting(r)&&MatchItems.present(r,p.getUUID()))r.contact.swing(p.getUUID(),live.now+1);
    }
    private static boolean assisting(Room r){
        return r!=null&&r.game!=null&&r.opening==null&&r.game.ownership()!=null&&r.game.ownership().assist!=null;
    }
    public static void suppressSwing(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.spectators.get(p.getUUID()) instanceof SpectatorView view)view.suppressAimThrough=live.now+1;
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
    public static boolean holdMovement(ServerPlayer p){
        if(live!=null){
            var session=live.sessions.get(p.getUUID());
            if(session!=null&&session.intro.active())return true;
        }
        if(watching(p,true))return true;
        Room room=live==null?null:live.seats.get(p.getUUID());
        var view=room==null?null:room.spectators.get(p.getUUID());
        return view!=null&&view.tracking();
    }
    public static boolean watching(ServerPlayer p,boolean lockedOnly){
        if(live==null)return false;
        Room r=live.seats.get(p.getUUID());
        if(r==null)return false;
        if(r.search!=null&&r.search.revealUntil!=0)return !lockedOnly;
        if(r.observerBar(p.getUUID()))return !lockedOnly;
        if(r.contest!=null&&r.guests.contains(p.getUUID()))return !lockedOnly;
        if(r.search!=null&&(r.search.locked(p.getUUID())||!lockedOnly&&r.search.flying(p.getUUID())))return true;
        if(r.opening!=null)return true;
        var view=r.spectators.get(p.getUUID());
        return view!=null&&!lockedOnly;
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
        var cell=r.game.territory.localHit(pos,r.centerX(),r.shiftZ);
        if(cell!=null&&live.aimed(p,pos))
            r.game.territory.offer(id,cell,p.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)));
        return true;
    }
    public static boolean build(ServerPlayer p,net.minecraft.network.protocol.game.ServerboundUseItemOnPacket packet){
        if(contest(p)!=null){
            if(packet.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND){
                if(contest(p).building(p))contest(p).edit(p,packet.getHitResult().getBlockPos(),packet.getHitResult());
                else contest(p).shortcut(p);
            }
            return true;
        }
        var run=SupplyRuntime.active(p);
        if(run==null||run.build==null||p.getInventory().getSelectedSlot()==8)return false;
        var session=live.sessions.get(p.getUUID());
        if(session==null||p.containerMenu!=p.inventoryMenu||p.isSpectator()||p.level()!=run.room.matchLevel
                ||packet.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||!session.acceptUse(packet.getSequence())
                ||!session.supplyUse(live.now,p.getInventory().getSelectedSlot()))return true;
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
        return room!=null&&room.game!=null&&room.game.supply!=null&&!SupplyRuntime.nativePlay(p);
    }
    public static boolean pillarUse(ServerPlayer p,net.minecraft.world.InteractionHand hand){
        if(!SupplyRuntime.nativePlay(p))return false;
        var s=SupplyRuntime.active(p);
        if(live.now-s.room.start<PillarPlay.COUNT)return true;
        if(!PillarPlay.special(PillarPlay.key(p.getItemInHand(hand))))return false;
        if(hand==net.minecraft.world.InteractionHand.MAIN_HAND&&s.rewards!=null)s.rewards.use(p,live.now);
        return true;
    }
    public static boolean pillarFrozen(ServerPlayer p){
        return SupplyRuntime.nativePlay(p)&&live.now-SupplyRuntime.active(p).room.start<PillarPlay.COUNT;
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
        if(room!=null&&room.roleRuntime!=null&&p.containerMenu==p.inventoryMenu&&p.getInventory().getSelectedSlot()==4
            &&(action==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.DROP_ITEM
            ||action==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS)){
            // Gold is a room balance. Reject both drop actions and resync the predicted slot.
            live.display(p);live.session(p).bar.resendSelected(p);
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
        if(!attack&&mainHand&&r==null&&player.containerMenu==player.inventoryMenu
                &&(live.arenas.hub.contains(player.level())||!live.arenas.hall(player.getUUID()).isEmpty())
                &&player.level().getEntity(entityId) instanceof ServerPlayer other&&other!=player
                &&!live.seats.containsKey(other.getUUID())&&!other.isSpectator()&&!other.isInvisibleTo(player)
                &&player.distanceToSqr(other)<=9&&player.hasLineOfSight(other)){
            var session=live.session(player);
            session.contact=other.getUUID();session.socialList="online";session.socialPage=0;
            session.lastCompass=live.now;session.lastShortcut=0;live.open(player,"contact");return true;
        }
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
        if(SupplyRuntime.nativePlay(victim)){
            var run=room.supplies;
            if(run.protectedAt(victim.getUUID(),live.now))return false;
            if(source.getEntity() instanceof ServerPlayer attacker&&attacker!=victim)
                return room.pvp()&&SupplyRuntime.active(attacker)==run&&!friendly(room,attacker,victim)
                    &&!run.protectedAt(attacker.getUUID(),live.now);
            return true;
        }
        // Also check secondary sweep victims. Environmental damage remains managed by the game.
        return source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
            &&source.getDirectEntity() instanceof ServerPlayer attacker
            &&vanillaAttack(attacker,victim.getId())
            &&(room.supplies==null||!room.supplies.actions.blocks(victim.getUUID(),live.now+1));
    }
    static boolean friendly(Room r,ServerPlayer p,ServerPlayer other){
        if(p==other||!r.allied(p.getUUID(),other.getUUID()))return false;
        p.sendOverlayMessage(Component.literal("§e这是你的队友，无法攻击"));
        return true;
    }
    public static boolean vanillaAttack(ServerPlayer p,int targetEntityId){
        if(live==null||p.isSpectator()||p.containerMenu!=p.inventoryMenu)return false;
        var r=live.seats.get(p.getUUID());
        if(r!=null&&p.level().getEntity(targetEntityId) instanceof ServerPlayer other&&friendly(r,p,other))return false;
        if(r==null||r.safeUntil!=0||p.level()!=r.matchLevel||!r.pvp()
                ||!(p.level().getEntity(targetEntityId) instanceof ServerPlayer victim)
                ||victim.isSpectator()||live.seats.get(victim.getUUID())!=r
                ||!r.canFight(p.getUUID(),victim.getUUID()))return false;
        if(p.distanceToSqr(victim)>144){
            live.session(p).fair.incident(p,live,IncidentWindow.Kind.REACH);
            return false;
        }
        var s=r.supplies;
        return s==null||(!s.protectedAt(p.getUUID(),live.now+1)
            &&!s.protectedAt(victim.getUUID(),live.now+1));
    }
    public static void cancelBlade(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.roleRuntime!=null)r.roleRuntime.cancelBlade(p);
    }
    public static void releaseRoleItem(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        if(r!=null&&r.roleRuntime!=null)r.roleRuntime.release(p);
    }
    public static boolean gate(ServerPlayer p,int entity,BlockPos pos){
        if(contest(p)!=null)return entity>=0&&contest(p).merchant(p,entity);
        return live!=null&&live.gate(p,entity,pos);
    }
    public static boolean blockLocked(ServerPlayer p){
        Room r=live==null?null:live.seats.get(p.getUUID());
        return r!=null&&r.rolePlan!=null&&!r.rolePlan.blockUse()&&r.game!=null;
    }
    public static boolean studioTool(ServerPlayer p,BlockPos pos,net.minecraft.world.InteractionHand hand){
        if(live==null||!live.arenas.scenes.studio.editing(p))return false;
        if(hand==net.minecraft.world.InteractionHand.MAIN_HAND)live.arenas.scenes.studio.use(p,pos);
        return true;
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
        if(live==null)return;
        var room=live.seats.get(p.getUUID());
        if(room!=null&&room.spectators.containsKey(p.getUUID())){room.spectators.get(p.getUUID()).aim(p,room);return;}
        live.attack(p,targetEntityId);
    }
    public static void dig(ServerPlayer p,BlockPos pos,int sequence,boolean start){
        if(contest(p)!=null){if(start)contest(p).edit(p,pos,null);return;}
        if(live!=null)live.dig(p,pos,sequence,start);
    }
    public static boolean denyPlot(ServerLevel level,BlockPos pos){return PillarPlay.guard(level,pos)||ContestHost.denied(level,pos);}
    public static void plotChange(ServerLevel level,BlockPos pos,net.minecraft.world.level.block.state.BlockState state){ContestHost.changed(level,pos,state);}
    public static boolean frozenPlot(ServerLevel level,BlockPos pos){
        return live!=null&&live.arenas.frozenPlot(level,pos.getX(),pos.getZ());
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
    final Path root;
    final PlayPolicy policy;
    private AssetIndex assets=AssetIndex.EMPTY;
    private boolean indexing;
    private void scanAssets(CommandSourceStack src){
        if(indexing){if(src!=null)answer(src,"正在扫描资源");return;}
        indexing=true;
        CompletableFuture.supplyAsync(()->{
            try{return AssetIndex.scan(root.resolve("resources"));}
            catch(Exception ex){throw new CompletionException(ex);}
        },loader).whenComplete((result,error)->server.execute(()->{
            indexing=false;
            if(stopped)return;
            if(error==null)assets=result;
            String msg=error==null?assets.summary():"保留原资源索引 · "+error.getCause().getMessage();
            if(src!=null)answer(src,msg);
            if(error!=null)SmallGame.LOG.warn("{}",msg);
        }));
    }
    private final Map<String,GuessCycle> guessCycles=new HashMap<>();
    GuessCycle cycle(String pack,int mode){
        String key=pack+"-"+mode;
        return guessCycles.computeIfAbsent(key,k->new GuessCycle(root.resolve("guess-history").resolve(k+".txt")));
    }
    final Map<UUID,Long> guessHistory=new HashMap<>();
    final Map<String,UUID> guessFirst=new HashMap<>();
    final Map<String,Set<String>> recentTopics=new HashMap<>();
    final Map<String,List<String>> winningTopics=new HashMap<>();
    private final Map<String,ContestHost> plotCleanup=new LinkedHashMap<>();
    private ExhibitStore exhibits;
    ExhibitStore gallery()throws java.io.IOException{
        if(exhibits==null)exhibits=new ExhibitStore(root.resolve("exhibits"),id->{
            var p=player(id);return p!=null&&Routes.admin(p.createCommandSourceStack());
        },java.time.Clock.systemUTC(),1L<<30);
        return exhibits;
    }
    void archive(BuildRound round){
        try{
            var store=gallery();
            loader.execute(()->{try{store.save(round);}catch(Exception ex){SmallGame.LOG.error("作品归档失败",ex);}});
        }catch(Exception ex){SmallGame.LOG.error("作品目录不可用",ex);}
    }
    private void restorePlots(int budget){
        var it=plotCleanup.entrySet().iterator();
        if(it.hasNext()){
            var e=it.next();
            try{if(!e.getValue().clean(budget))return;clearing.remove(e.getKey());}
            catch(Exception ex){e.getValue().releaseTickets();blocked.add(e.getKey());SmallGame.LOG.error("建筑场地隔离 "+e.getKey(),ex);}
            it.remove();
        }
    }
    private final Packs packs;
    final Arenas arenas;
    private final Timers timers=new Timers();
    private final boolean serverLobby;
    private final ExecutorService loader=Executors.newSingleThreadExecutor();
    private boolean busy,stopped;
    private String directoryStatus="";
    private long maxNanos, samples,totalNanos;
    private final long[] recentTicks=new long[1200];
    private int cursor;
    private String tailLatency(){
        int size=(int)Math.min(samples,recentTicks.length);
        if(size==0)return "";
        // Sort only on explicit admin query, never on the hot path.
        var sorted=Arrays.copyOf(recentTicks,size);
        Arrays.sort(sorted);
        return " 核心最近 "+size+" 刻 P95/P99 μs "+sorted[(size*95-1)/100]/1000+"/"+sorted[(size*99-1)/100]/1000;
    }
    long now;
    Map<String,Pack> catalog=Map.of();
    final Map<String,Room> rooms=new HashMap<>();
    private final SeriesHost series=new SeriesHost(this);
    private final Map<String,String> previousFootprints=new HashMap<>();
    private final Map<String,String> previousMaps=new HashMap<>();
    final Set<String> blocked=new HashSet<>();
    final Map<UUID,Session> sessions=new HashMap<>();
    final Career career;
    final PlayerRoster roster;
    final Social social;
    final HubGates gates;
    final HubShow festival;
    final RoleHistory roleHistory;
    private final MatchReport.Inbox reports=new MatchReport.Inbox();
    // Location index includes guests for inventory locking, commands and recovery.
    final Map<UUID,Room> seats=new HashMap<>();
    private final Map<UUID,Room> reconnectViews=new HashMap<>();
    int seatCount(){return seats.size()-rooms.values().stream().mapToInt(r->r.guests.size()).sum();}
    static final class AirJump {
        private Arenas.Travel zone=Arenas.Travel.NORMAL;
        private long first=-100;
        private boolean held,armed,grounded;
        boolean step(Arenas.Travel travel,boolean ground,boolean down,long tick){
            boolean press=down&&!held;
            held=down;
            if(zone!=travel){zone=travel;armed=false;grounded=false;}
            boolean permitted=travel==Arenas.Travel.HUB||travel==Arenas.Travel.HALL;
            if(!permitted||ground||tick-first>7)armed=false;
            boolean fire=armed&&!ground&&press;
            if(fire)armed=false;
            else if(permitted&&press&&(ground||grounded)){first=tick;armed=true;}
            grounded=ground;
            return fire;
        }
        static double height(double speed){
            double height=0;
            for(;speed>0;speed=(speed-.08)*.98)height+=speed;
            return height;
        }
        static double impulse(double speed){
            double target=2.5*height(speed),lo=speed,hi=3*speed;
            for(int i=0;i<20;i++){double mid=(lo+hi)/2;if(height(mid)<target)lo=mid;else hi=mid;}
            return hi;
        }
    }
    static final class Session {
        final AirJump airJump=new AirJump();
        final FairSession fair=new FairSession();
        boolean hideGuessHand;
        final Vanilla vanilla=new Vanilla();
        final Hotbar bar=new Hotbar();
        final Feel feel=new Feel();
        final Arenas.JumpSample jump=Boolean.getBoolean("smallgame.trial.jumpTrace")?new Arenas.JumpSample():null;
        long lastCompass=-10;
        int lastShortcut=-1;
        int lastUse=-1;
        DigProgress dig;
        long nextDig,lastCorrection=-1,lastCrack=-1;
        // Vanilla prediction sequences belong to the client level, not the connection.
        private long supplyTick=Long.MIN_VALUE;
        private int supplySlots;
        // A block use can be followed by an air-use packet with a different prediction sequence.
        boolean supplyUse(long tick,int slot){
            if(slot<0||slot>=MatchStorage.MENU)return false;
            if(tick!=supplyTick){supplyTick=tick;supplySlots=0;}
            int bit=1<<slot;
            if((supplySlots&bit)!=0)return false;
            supplySlots|=bit;
            return true;
        }
        void resetUse(){supplySlots=0;lastUse=-1;lastCompass=-10;nextDig=0;lastCorrection=-1;}
        boolean acceptUse(int sequence){
            if(sequence<=lastUse)return false;
            lastUse=sequence;
            return true;
        }
        String page="",detail="",pending="",key="";
        List<UUID> previewTeam=List.of();
        String previewMode="",previewHash="";
        int eventPage;
        String roomParent="detail",confirmParent="lobby";
        MatchReport report;
        int offset,occupiedOffset;
        boolean pendingView,quiet,welcome,arrivalPanel,hubVisit;
        void visit(boolean hub){
            if(hub==hubVisit)return;
            hubVisit=welcome=hub;
            arrivalPanel=hub&&(page.isEmpty()||page.equals("hud"));
        }
        final Set<String> stars=new LinkedHashSet<>();
        String filter="all",queueLabel="",lastTab="";
        TabSummary.Row tabRow;
        boolean tabFull=true,tabInitialized;
        Map<String,Integer> tabSides=Map.of();
        Room tabRoom;
        final SuperAccess access=new SuperAccess();
        final RoomActivity activity=new RoomActivity();
        Room tabScope,rankRoom;
        List<Field> ranks=List.of();
        Set<String> observerNames=Set.of();
        String negotiation="";
        final IntroShot intro=new IntroShot();
        final SceneMusic music=new SceneMusic();
        final WinterHub.Weather weather=new WinterHub.Weather();
        // Vanilla's login/respawn timer does not restart on ordinary dimension transfers.
        long loadDeadline;
        void waitForLevel(long tick){loadDeadline=tick+40;}
        boolean canOpen(ServerPlayer p,long tick){
            return tick>=loadDeadline&&p.connection.hasClientLoaded()&&!p.isChangingDimension();
        }
        int historyPage,pointsPage,profilePage,playtimePage,socialPage;
        String editingGate="";int gatePage;
        String socialList="friends";
        UUID contact;
        long last=-100,expires;
        View sent,contestView;
        void invalidate(){key="";sent=null;}
    }
    Platform(MinecraftServer s){
        server=s;root=s.getWorldPath(LevelResource.ROOT).resolve("smallgame");
        policy=new PlayPolicy(root);
        try{policy.reload();}catch(java.io.IOException ex){SmallGame.LOG.warn("公平规则不可用，采用默认警告 "+ex.getMessage());}
        gates=new HubGates(root);
        festival=new HubShow(root);
        social=new Social(root);
        career=new Career(root);roleHistory=new RoleHistory(root);
        roster=new PlayerRoster(root,s.getServerDirectory().resolve("usercache.json"),career.recordedNames());
        packs=new Packs(root,true,true);arenas=new Arenas(s,root);
        serverLobby=Boolean.parseBoolean(System.getProperty("smallgame.serverLobby",Boolean.toString(s.isDedicatedServer())));
    }
    boolean locked(ServerPlayer p){
        if(stopped||SupplyRuntime.nativePlay(p))return false;
        if(arenas.scenes.studio.editing(p))return true;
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
        if(r!=null&&p.level().getEntity(targetEntityId) instanceof ServerPlayer target&&SmallGame.friendly(r,p,target))return;
        if(r!=null&&r.roleRuntime!=null){r.roleRuntime.attack(p,targetEntityId);return;}
        if(r==null||r.game==null||(!r.pvp()&&r.supplies==null&&r.game.ownership()==null))return;
        try{
            if(targetEntityId==-1){r.contact.block(p.getUUID(),now+1);return;}
            if(!r.contact.attack(r,p,targetEntityId,now+1)){
                if(!r.contact.notice(p.getUUID(),now+1).isEmpty())Feel.personal(p,Feel.Event.MISS);
                return;
            }
            tell(p,"已传出标记");
            r.holders.sync(r,now+1,(ServerPlayer)p.level().getEntity(targetEntityId));
            update(r);
        }catch(RuntimeException e){
            SmallGame.LOG.error("Contact aborted "+r.key,e);
            finish(r,false);
        }
    }
    void use(ServerPlayer p,net.minecraft.world.InteractionHand hand,int sequence){
        var warmup=seats.get(p.getUUID());if(warmup!=null&&warmup.safeUntil!=0)return;
        if(SmallGame.contest(p)!=null){
            if(hand==net.minecraft.world.InteractionHand.MAIN_HAND)SmallGame.contest(p).shortcut(p);
            return;
        }
        if(SmallGame.studioTool(p,null,hand))return;
        if(SmallGame.observerBar(p)){
            if(hand==net.minecraft.world.InteractionHand.MAIN_HAND&&p.containerMenu==p.inventoryMenu
                    &&(sequence<0||session(p).acceptUse(sequence)))clickShortcut(p,p.getInventory().getSelectedSlot());
            return;
        }
        if(SmallGame.watching(p,false)){
            Room cameraRoom=seats.get(p.getUUID());
            if(cameraRoom!=null&&cameraRoom.search!=null&&cameraRoom.search.flying(p.getUUID())
                &&hand==net.minecraft.world.InteractionHand.MAIN_HAND&&sequence>=0&&session(p).acceptUse(sequence))
                cameraRoom.search.input(p,false);
            return;
        }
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
                if(p.containerMenu!=p.inventoryMenu||p.level()!=r.matchLevel||p.isSpectator()
                        ||!s.supplyUse(now,p.getInventory().getSelectedSlot()))return;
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
            if(r.game!=null&&r.game.pickups!=null&&sequence>=0&&p.containerMenu==p.inventoryMenu
                    &&(hand==net.minecraft.world.InteractionHand.OFF_HAND||p.getInventory().getSelectedSlot()==7)
                    &&r.items.swap(r,p,now)){display(p);return;}
            if(r.hasLoadout()||r.game!=null&&r.game.retained!=null){
                if(sequence<0 || hand!=net.minecraft.world.InteractionHand.MAIN_HAND ||
                    p.containerMenu!=p.inventoryMenu || (!s.page.isEmpty()&&!s.page.equals("hud")) ||
                    !r.items.use(r,p,now)){
                    s.bar.resendSelected(p);
                    var belt=r.belt(p.getUUID());
                    int slot=p.getInventory().getSelectedSlot();
                    if(sequence>=0&&hand==net.minecraft.world.InteractionHand.MAIN_HAND&&belt!=null
                            &&p.containerMenu==p.inventoryMenu&&!r.isTool(p.getUUID(),slot)){
                        if(belt.count(slot)==0)Feel.personal(p,Feel.Event.UNAVAILABLE,"§7此格没有雪球");
                        else if(belt.cooldown(now)>0)Feel.personal(p,Feel.Event.COOLDOWN,"§7投掷冷却中");
                        else Feel.personal(p,Feel.Event.WAIT,"§7暂时无法投掷");
                    }
                }
                else display(p);
                return;
            }
            if(sequence>=0 && hand==net.minecraft.world.InteractionHand.MAIN_HAND && p.containerMenu==p.inventoryMenu && r.hasItem(p.getUUID())){
                r.items.use(r,p,now);
                display(p);
            }
            return;
        }
        if(hand==net.minecraft.world.InteractionHand.MAIN_HAND&&p.containerMenu==p.inventoryMenu)
            clickShortcut(p,p.getInventory().getSelectedSlot());
    }
    void clickShortcut(ServerPlayer p,int slot){
        if(SmallGame.contest(p)!=null)return;
        Session s=session(p);
        boolean settlement=SmallGame.observerBar(p);
        if((!settlement&&SmallGame.watching(p,false))||!s.bar.projected(p,slot))return;
        if(s.lastCompass==now||(s.lastShortcut==slot&&now-s.lastCompass<5))return;
        Room r=seats.get(p.getUUID());
        boolean playing=r!=null&&r.game!=null&&!r.building;
        String action=settlement&&slot==6&&r.liveMatch()&&r.freeCamera()?"view toggle":settlement?Pages.settlementShortcut(slot):r!=null&&!playing?(slot==2&&r.mapMenu()?"maps":Pages.shortcut(slot,r.ready.contains(p.getUUID()),r.building))
            :slot==(playing?8:0)?"open":"";
        if(action.isEmpty())return;
        s.lastCompass=now;s.lastShortcut=slot;
        try{panelAction(p,action);}catch(IllegalStateException ex){tell(p,ex.getMessage());}
    }
    void display(ServerPlayer p){
        Room r=seats.get(p.getUUID());
        if(r!=null&&r.contest!=null){InventoryLock.sync(p,!r.contest.building(p));return;}
        session(p).bar.update(p,locked(p),r);
        timers.update(p,r,now);
    }
    void start(){SmallGame.LOG.info("SmallGame {} | {}",root,packs.reload());publish();scanAssets(null);}
    private void publish(){
        gates.clear();
        catalog=packs.all();
        arenas.catalog(catalog.values());
        String info=arenas.bind(catalog.keySet());
        arenas.scenes.rescan();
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
            case "toggle"->List.of("on","off","auto");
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
        if(a[0].equals("events")){
            var p=src.getPlayer();if(p==null)return;
            try{
                if(series.eventMenu(p,a))return;
                var r=seats.get(p.getUUID());
                Social.require(r!=null,"请先加入房间或连续派对");
                boolean edit=SpecialEvents.editable(r,p.getUUID());
                r.events.settings.menu(p,a,SpecialEvents.applicable(r.pack),edit);
                if(a.length>1)update(r);
            }catch(IllegalArgumentException|IllegalStateException ex){tell(p,ex.getMessage());}
            return;
        }
        if(a[0].equals("series")){
            var p=src.getPlayer();if(p==null)return;
            try{series.command(p,input);}
            catch(NumberFormatException ex){tell(p,"局数或房号须为整数");}
            catch(IllegalArgumentException|IllegalStateException ex){tell(p,ex.getMessage());}
            return;
        }
        if(a[0].equals("skill")){
            var p=src.getPlayer();if(p==null)return;
            var r=seats.get(p.getUUID());
            tell(p,r==null?"请先参加游戏":r.skill(p.getUUID(),a.length==2?a[1]:"",now));
            return;
        }
        if(a[0].equals("arrows")){
            var p=src.getPlayer();
            if(p==null){answer(src,RoleRound.ARROW_HELP);return;}
            var r=seats.get(p.getUUID());
            tell(p,r!=null&&r.liveMatch()&&r.game!=null&&r.game.roles!=null
                ?r.game.roles.arrowStatus(p.getUUID()):RoleRound.ARROW_HELP);
            return;
        }
        if(a[0].equals("ranks")){
            var player=src.getPlayer();if(player==null)return;
            RoomHud.showRanks(this,player);return;
        }
        if(a[0].equals("help")){
            CommandGuide.show(src,catalog.values(),input.substring(4).trim());
            return;
        }
        if(Routes.permitted(src,a[0])){
            switch(a[0]){
                case "gm"->{
                    var p=src.getPlayer();
                    if(p!=null&&a.length==2)session(p).access.command(p,a[1]);
                    return;
                }
                case "assets"->{scanAssets(src);return;}
                case "fairreload"->{
                    try{
                        policy.reload();
                        for(var online:server.getPlayerList().getPlayers()){
                            if(!Routes.permitted(online.createCommandSourceStack(),"maintenance"))session(online).fair.maintain(online,false);
                            server.getCommands().sendCommands(online);
                        }
                        answer(src,"已更新准入与授权 · "+policy.revision);
                    }catch(java.io.IOException ex){src.sendFailure(Component.literal("保留原规则 · "+ex.getMessage()));}
                    return;
                }
                case "audit"->{answer(src,policy.recent());return;}
                case "maintenance"->{
                    var p=src.getPlayer();
                    if(p==null||a.length!=2||!Set.of("on","off").contains(a[1]))throw new IllegalArgumentException("玩家使用 /sg maintenance on|off");
                    boolean enable=a[1].equals("on");
                    if(enable&&seats.containsKey(p.getUUID()))throw new IllegalStateException("请先离开房间");
                    if(enable)queue.remove(p.getUUID());
                    session(p).fair.maintain(p,enable);
                    policy.record(now,p.getUUID(),"维护 "+a[1]);
                    answer(src,enable?"维护模式，禁止参赛":"已退出维护模式，恢复准入检查");return;
                }
                case "gate"->{
                    if(a.length==2&&a[1].equals("panel")){
                        var admin=src.getPlayer();
                        Social.require(admin!=null&&inHub(admin),"请在主城打开");
                        session(admin).editingGate="";open(admin,"gates");
                    }else answer(src,gates.configure(this,src.getPlayer(),a));
                    return;
                }
                case "map"->{answer(src,arenas.scenes.studio.command(src.getPlayer(),input));return;}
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
                        +(arenas.scenes.studio.busy()?" 地图编辑中":"")+" 平均/峰值 μs "+totalNanos/Math.max(1,samples)/1000+"/"+maxNanos/1000+tailLatency()
                        +" 服务器平均 MSPT "+String.format(Locale.ROOT,"%.2f",server.getAverageTickTimeNanos()/1_000_000d)
                        +" "+assets.summary()+" 待处理 "+(terrain.size()+plotCleanup.size()+(indexing?1:0)+(busy?1:0)+(packs.editing()?1:0))
                        +" "+Wire.stats());return;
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
            if(!inHub(p)&&(!hall.equals(gate.game())||!arenas.matches(hall,p.level().dimension().identifier().toString())))return false;
            try{act(p,"join "+gate.game()+":"+gate.slot());}
            catch(IllegalStateException|IllegalArgumentException ex){tell(p,ex.getMessage());}
            var s=session(p);s.lastCompass=now;s.lastShortcut=0;
            return true;
        }
        if(!arenas.hub.contains(p.level()))return false;
        if(gate.direct()){
            try{
                session(p).detail=gate.game();open(p,"detail");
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
                +" · 中途进入 "+(r.late?"开":"关")+" · 准备 "+r.preparation()/20+" 秒 · "+r.modeLabel());return;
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
            case "floor"->{
                Social.require(r.pack.arenaHas("pillars")&&r.game==null&&!r.building&&r.countdown==0,"仅在柱体准备阶段设置底部");
                r.floor=Arrays.stream(Room.Floor.values()).filter(x->x.name().equalsIgnoreCase(value)).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("底部可选 none/glass/bedrock/stone/trapdoor/vines"));
                announce(r,"底部 · "+r.floor.label);
            }
            case "interval"->{
                Social.require(r.pack.arenaHas("pillars")&&r.game==null&&!r.building&&r.countdown==0,"仅限独立柱体准备阶段");
                int seconds=Integer.parseInt(value);
                Social.require(seconds>=1&&seconds<=60,"刷新间隔限 1–60 秒");
                r.supplySeconds=seconds;
                announce(r,"物品刷新 "+r.supplySeconds+" 秒");
            }
            case "countdown"->{
                int seconds=Integer.parseInt(value);
                Social.require(r.rolePlan==null&&seconds>=5&&seconds<=60,"普通准备房间可设置 5 到 60 秒");
                r.prepareTicks=seconds*20;r.hostClock=true;
            }
            case "invite"->{
                var other=lookup(value);
                Social.require(!seats.containsKey(other),"对方不在大厅");
                social.checkRoom(other);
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
        if(!Set.of("start","invite","kick","transfer").contains(a[1]))r.resetBuffer(now);
        update(r);
        r.automatic=false;
        tell(p,a[1].equals("private")?"本房口令 "+r.code(id)+" · 仅用于本房，请勿使用账号密码":"房间设置已更新");
    }
    private String onlineName(UUID id){
        var p=player(id);
        return p==null?"离线":p.getScoreboardName();
    }
    String socialState(UUID id){
        if(player(id)==null)return "离线";
        if(!social.allows(id,Social.Option.STATUS))return "在线";
        var room=seats.get(id);
        if(room==null)return !arenas.hall(id).isEmpty()?"游戏大厅":arenas.hub.contains(player(id).level())?"主城":"在线";
        if(room.spectators.containsKey(id)||room.guests.contains(id))return "观战中";
        return room.game==null?"准备中":"游戏中";
    }
    private UUID lookup(String name){
        var other=server.getPlayerList().getPlayerByName(name);
        if(other==null)throw new IllegalArgumentException("未找到在线玩家");
        return other.getUUID();
    }
    private void notifyTeam(List<UUID> members,UUID except,String text){
        for(var id:members){
            var member=player(id);
            if(member!=null&&!id.equals(except)&&social.allows(id,Social.Option.ALERT)&&!seats.containsKey(id))tell(member,text);
        }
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
            var members=social.roster(id);
            social.leave(id);
            notifyTeam(members,id,onlineName(id)+" 已离队");
            tell(p,"已离队");return;
        }
        // Do not use team chat, invites or presence actions to bypass hidden-role isolation.
        Social.require(r==null||r.game==null&&!r.building,"比赛期间暂停社交操作");
        if(cmd.equals("party")){
            switch(verb){
                case "create"->{social.create(id);tell(p,"队伍已创建 · /sg party invite 玩家名");return;}
                case "disband"->{var members=social.roster(id);social.manage(id,verb,id);
                    notifyTeam(members,id,"队长已解散队伍");tell(p,"已解散队伍");return;}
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
            Social.require(social.allows(other,Social.Option.WATCH)&&social.has(id,other)&&seat!=null&&seat.liveMatch()&&seat.members.containsKey(other),"好友当前未在比赛");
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
                if(social.allows(other,Social.Option.ALERT)){
                    String name=onlineName(id);
                    var note=Component.literal(name+(cmd.equals("party")?" 邀请你组队":" 申请成为好友")+" · 60 秒内 ");
                    if(name.matches("[A-Za-z0-9_]{1,16}"))for(String action:List.of("accept","reject")){
                        boolean accept=action.equals("accept");
                        note.append(Component.literal(accept?" [接受]":" [拒绝]").withColor(accept?0x74edd1:0xff9898)
                            .withStyle(style->style.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/sg "+cmd+" "+action+" "+name))));
                    }else note.append("请到社交页处理");
                    target.sendSystemMessage(note);
                }
                tell(p,"已发送");return;
            }
            case "friend invite"->{
                Social.require(r!=null&&social.has(id,other),"请在准备房间邀请好友");
                social.checkRoom(other);
                if(r.restricted())r.invite(id,other,now);
                tell(target,onlineName(id)+" 邀请你加入 "+r.pack.name()+" · /sg join "+r.key);
                tell(p,"已发送");return;
            }
            default->throw new IllegalArgumentException("未知操作，使用 /sg help");
        }
        String result=switch(verb){
            case "kick"->"移出队伍";case "transfer"->"转让队长";
            case "accept"->cmd.equals("party")?"加入队伍":"成为好友";
            default->"拒绝邀请";
        };
        tell(p,onlineName(other)+" · "+result);
        if(social.allows(other,Social.Option.ALERT))tell(target,onlineName(id)+" · "+result);
    }
    private record Ticket(List<UUID> team,boolean random,String filter,String mode,long expires){}
    private final Map<UUID,Ticket> queue=new LinkedHashMap<>();
    private void quick(ServerPlayer captain,boolean random,String filter){match(captain,random,filter,"");}
    private void match(ServerPlayer captain,boolean random,String filter,String mode){
        var id=captain.getUUID();
        Social.require(!social.grouped(id)||social.leader(id),"请由队长匹配");
        var team=List.copyOf(social.roster(id));
        Social.require(team.stream().noneMatch(series::contains),"请先 /sg series leave 退出连续派对");
        Social.require(team.stream().noneMatch(seats::containsKey),"请全队先返回大厅");
        queue.remove(id);
        var ticket=new Ticket(team,random,filter,mode,now+1200);
        if(assign(ticket))return;
        var s=session(captain);
        var pack=catalog.get(filter);
        s.queueLabel=(pack==null?"自动选择":pack.name())+" · "+team.size()+" 人";
        queue.put(id,ticket);
        open(captain,"queued");
        tell(captain,"暂无空位，最多等待 60 秒 · 关闭排队页可取消");
    }
    private void retryMatches(){
        for(var id:List.copyOf(queue.keySet())){
            var ticket=queue.get(id);
            var p=player(id);
            if(ticket==null)continue;
            if(p==null||p.hasDisconnected()){queue.remove(id);continue;}
            try{
                Social.require(now<ticket.expires,"匹配超时，请重新选择");
                Social.require(session(p).page.equals("queued")&&social.roster(id).equals(ticket.team)
                    &&(!social.grouped(id)||social.leader(id))&&ticket.team.stream().noneMatch(seats::containsKey),
                    "队伍或位置变化，已取消匹配");
                if(assign(ticket))queue.remove(id);
            }catch(IllegalArgumentException|IllegalStateException error){
                queue.remove(id);tell(p,error.getMessage());
                if(session(p).page.equals("queued"))open(p,"lobby");
            }
        }
    }
    private boolean assign(Ticket ticket){
        String key=pickRoom(ticket);
        if(key==null)return false;
        partyJoin(ticket.team,key,ticket.mode,!ticket.random&&ticket.filter.isEmpty()&&ticket.mode.isEmpty());
        return true;
    }
    private void previewMatch(ServerPlayer p){
        var id=p.getUUID();
        Social.require(!social.grouped(id)||social.leader(id),"请由队长匹配");
        var team=List.copyOf(social.roster(id));
        Social.require(team.stream().noneMatch(seats::containsKey),"请全队先返回大厅");
        String key=pickRoom(new Ticket(team,false,"","",now+200));
        Social.require(key!=null,"暂无空位，请稍后重试");
        var pack=catalog.get(key.split(":")[0]);
        var room=rooms.get(key);
        if(room==null)room=Room.publicRoom(pack,Lobby.targetSlot(key),"",now);
        var s=session(p);
        s.previewTeam=team;s.previewMode=room.modeLabel();s.previewHash=pack.hash();
        confirm(p,"fast "+key);
    }
    private String pickRoom(Ticket ticket){
        int size=ticket.team.size();
        boolean suitable=false;
        boolean openMatch=!ticket.random&&ticket.filter.isEmpty()&&ticket.mode.isEmpty();
        var options=new ArrayList<Social.Choice>();
        for(var pack:catalog.values()){
            if(!ticket.filter.isEmpty()&&!ticket.filter.equals(pack.id())&&!ticket.filter.equals(pack.alias()))continue;
            var desired=Room.publicRoom(pack,1,ticket.mode,now);
            if(desired.maximum()<size&&!openMatch)continue;
            if(desired.maximum()>=size)suitable=true;
            for(int i=1;i<=4;i++){
                var key=pack.id()+":"+i;
                var room=rooms.get(key);
                if(room==null&&desired.maximum()<size)continue;
                if(room!=null&&(!room.accepts(desired,size,openMatch)||ticket.team.stream().anyMatch(u->!room.permits(u,now,false))))continue;
                if(!reason(pack,i).isEmpty())continue;
                suitable=true;
                Room limits=room==null?desired:room;
                options.add(new Social.Choice(key,room==null?0:room.members.size(),limits.maximum(),
                    limits.minimum(),room==null?now:room.waitingSince));
            }
        }
        Social.require(suitable,"没有符合模式和队伍人数的游戏");
        return options.isEmpty()?null:Social.pick(options,size,ticket.random,java.util.concurrent.ThreadLocalRandom.current()).room();
    }
    private void partyJoin(List<UUID> group,String key){partyJoin(group,key,null,false);}
    void cancelQueue(UUID id){queue.values().removeIf(ticket->ticket.team.contains(id));}
    boolean admitted(UUID id,String game){
        var p=player(id);
        return p!=null&&!p.hasDisconnected()&&!seats.containsKey(id)&&!arenas.hub.editing(p)&&session(p).fair.denied(policy,game).isEmpty();
    }
    void leaveSeriesRoom(ServerPlayer p,Room r){remove(r,p.getUUID(),p,false);}
    Room enterSeries(List<UUID> group,String key){return seatGroup(group,key,"",false,true);}
    private void partyJoin(List<UUID> group,String key,String mode,boolean openMatch){
        seatGroup(group,key,mode,openMatch,false);
    }
    private Room seatGroup(List<UUID> group,String key,String mode,boolean openMatch,boolean rotation){
        Social.require(rotation||group.stream().noneMatch(series::contains),"请先 /sg series leave 退出连续派对");
        int slot=Lobby.targetSlot(key);
        var pack=catalog.get(key.substring(0,key.indexOf(':')));
        Social.require(pack!=null&&reason(pack,slot).isEmpty(),"该房间不可加入");
        var existing=rooms.get(key);
        var room=existing!=null?existing:mode==null?new Room(pack,slot):Room.publicRoom(pack,slot,mode,now);
        if(rotation)Social.require(existing==null&&!room.fixedSeats()&&group.size()>=room.minimum(),"派对房间或人数变化");
        Social.require(room.game==null&&room.countdown==0&&room.members.size()+group.size()<=room.maximum(),"队伍无法完整加入");
        if(mode!=null&&existing!=null)Social.require(room.accepts(Room.publicRoom(pack,slot,mode,now),group.size(),openMatch),"匹配条件变化");
        var members=new ArrayList<ServerPlayer>();
        for(var id:group){
            var p=player(id);
            if(p!=null)checkAdmission(p,pack.id());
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
                room.members.remove(p.getUUID());room.ready.remove(p.getUUID());
                try{arenas.restore(p);}catch(RuntimeException rollback){blocked.add(key);failure.addSuppressed(rollback);}
            }
            throw failure;
        }
        room.series=rotation;
        rooms.put(key,room);
        for(var p:members)seats.put(p.getUUID(),room);
        for(var p:members){
            var s=session(p);s.report=null;s.pending="";s.detail="";
            Feel.personal(p,Feel.Event.JOIN);
            display(p);tell(p,room.automatic?"快速匹配 · "+pack.name()+" · "+slot+" 号房 · 已准备":"已加入 "+key);
            if(!openMapMenu(p,room))open(p,Wire.enhanced(p)||p.containerMenu instanceof Vanilla.Menu?"room":"hud");
        }
        update(room);
        return room;
    }
    int online(){return server.getPlayerCount();}
    int capacity(){return server.getMaxPlayers();}
    Session session(ServerPlayer p){return sessions.computeIfAbsent(p.getUUID(),id->new Session());}
    List<UUID> onlineIds(){return server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList();}
    ServerPlayer player(UUID id){return server.getPlayerList().getPlayer(id);}
    static void tell(ServerPlayer p,String text){p.sendSystemMessage(Component.literal("§b[SG] §f"+text));}
    boolean inHub(ServerPlayer p){
        return arenas.hub.contains(p.level())&&!arenas.hub.editing(p)&&!arenas.scenes.studio.editing(p)
            &&!seats.containsKey(p.getUUID())&&arenas.hall(p.getUUID()).isEmpty();
    }
    private void welcome(ServerPlayer p,Session s){
        if(!s.welcome||p.hasDisconnected()||!inHub(p))return;
        s.welcome=s.arrivalPanel=false;
        var title=Component.literal("欢迎来到 ").withColor(0xfff4cd)
            .append(Component.literal("PWT").withColor(0xffcf55).withStyle(net.minecraft.ChatFormatting.BOLD))
            .append(Component.literal(" 小游戏服").withColor(0x76ebcd));
        var season=HubSeason.current();
        var subtitle=Component.literal("✦  ").withColor(0xffdf80)
            .append(Component.literal(season.title).withColor(season==HubSeason.NEW_YEAR?0xffbe57:0xff626c))
            .append(Component.literal(" · "+season.greeting).withColor(0x65e9a4))
            .append(Component.literal("  ✦").withColor(0xffdf80));
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10,55,15));
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(title));
        if(season!=HubSeason.REGULAR){
            var front=p.getLookAngle().scale(2);
            p.level().sendParticles(p,season==HubSeason.NEW_YEAR?net.minecraft.core.particles.ParticleTypes.FIREWORK:
                net.minecraft.core.particles.ParticleTypes.SNOWFLAKE,false,false,
                p.getX()+front.x,p.getEyeY()+front.y+.45,p.getZ()+front.z,12,1.1,.6,1.1,.03);
        }
    }
    void closed(ServerPlayer p,String key){
        Session s=sessions.get(p.getUUID());
        if(s!=null&&s.key.equals(key)&&!s.page.equals("hud")){
            Room r=seats.get(p.getUUID());
            if(s.page.equals("contest")){
                s.contestView=null;s.page="";s.invalidate();return;
            }
            if(s.page.equals("queued"))queue.remove(p.getUUID());
            s.pending="";
            boolean hall=r==null&&!arenas.hall(p.getUUID()).isEmpty();
            boolean hub=inHub(p);
            s.visit(hub);
            if(hub)welcome(p,s);
            s.page=hall||hub||r!=null?"hud":"";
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
            InventoryLock.sync(p,locked(p)&&SupplyRuntime.active(p)==null&&(SmallGame.contest(p)==null||!SmallGame.contest(p).building(p)));
        }
        render(p);
    }
    void intent(ServerPlayer p,String key,String action){
        Session s=session(p);
        if(!s.key.equals(key)||s.sent==null||!Frames.permits(s.sent,action)){
            Feel.personal(p,Feel.Event.UNAVAILABLE);
            tell(p,"操作已失效，已刷新");render(p);return;
        }
        // A new view key acknowledges processing even when the same page remains open.
        if(Wire.enhanced(p))s.invalidate();
        if(s.page.equals("occupied")&&action.startsWith("join ")){
            Room target=rooms.get(action.substring(5));
            if(target==null||target.members.size()<=target.offline.size()){
                tell(p,"该房间已无人在线");render(p);return;
            }
        }
        if(now==s.last){
            Feel.personal(p,Feel.Event.WAIT);
            render(p);return;
        }
        s.last=now;
        if(!action.equals("settings"))s.access.resetClicks();
        try{
            panelAction(p,action);
            if(!Wire.integrated(p))Feel.personal(p,Feel.Event.CLICK);
        }catch(RuntimeException e){Feel.personal(p,Feel.Event.FAILED);tell(p,e.getMessage());render(p);}
    }
    private void panelAction(ServerPlayer p,String action){
        if(session(p).page.equals("contest")){
            if(action.equals("dismiss")){close(p);return;}
            if(action.startsWith("contest ")){
                ContestHost.handle(p.createCommandSourceStack(),action.substring(8));
                return;
            }
            close(p);return;
        }
        if(session(p).page.equals("gates")&&action.startsWith("ui gate ")){
            if(!inHub(p)||!Routes.permitted(p.createCommandSourceStack(),"gate")){close(p);return;}
            var a=action.substring(3).split(" ");
            if(a[1].equals("select"))session(p).editingGate=a.length==3?a[2]:"";
            else if(a[1].equals("page"))session(p).gatePage=Integer.parseInt(a[2]);
            else tell(p,gates.configure(this,p,a));
            render(p);return;
        }
        if(session(p).page.equals("studio")&&action.startsWith("map ")){
            if(!Routes.admin(p.createCommandSourceStack())){close(p);return;}
            var result=arenas.scenes.studio.command(p,action);
            tell(p,result);
            if(Set.of("map exit","map list","map drafts","map settings","map go").contains(action)||action.startsWith("map resume "))close(p);
            else render(p);
            return;
        }
        if(action.startsWith("ui ")){
            var s=session(p);
            Social.require(Lobby.socialPage(s.page),"请重新打开社交面板");
            var seat=seats.get(p.getUUID());
            Social.require(seat==null||seat.game==null&&!seat.building,"比赛期间暂停社交操作");
            String op=action.substring(3);
            if(op.startsWith("privacy ")){
                Social.require(s.page.equals("people")&&s.socialList.equals("privacy"),"请打开隐私设置");
                social.toggle(p.getUUID(),Social.Option.valueOf(op.substring(8)));
                open(p,"people");return;
            }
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
        if(action.matches("host (teams (2|3|4|off)|practice (on|off)|floor (none|glass|bedrock|stone|trapdoor|vines)|interval ([1-9]|[1-5][0-9]|60))")){
            Social.require(session(p).page.equals("room"),"请重新打开房间面板");
            hostCommand(p,action.split(" "));
            return;
        }
        if(action.equals("refresh")){session(p).invalidate();render(p);return;}
        act(p,action);
    }
    void open(ServerPlayer p,String page){
        if(!page.equals("hud"))SmallGame.cancelBlade(p);
        if(!page.equals("queued"))queue.remove(p.getUUID());
        Session s=session(p);
        if(!page.equals("settings"))s.access.resetClicks();
        if(!s.page.equals(page)){
            var ready=seats.get(p.getUUID());
            if(!Wire.enhanced(p)&&page.equals("room")&&ready!=null&&ready.game==null&&p.getUUID().equals(ready.leader())&&!ready.series)SpecialEvents.link(p);
            if(!Wire.enhanced(p)&&page.equals("room")&&ready!=null&&ready.pack.arenaHas("pillars")&&ready.game==null&&p.getUUID().equals(ready.leader())&&!ready.series){
                var message=Component.literal("§e点击设置底部 ");
                for(var floor:Room.Floor.values())message.append(Component.literal("§b["+floor.label+"] ").withStyle(style->
                    style.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/sg host floor "+floor.name().toLowerCase(Locale.ROOT)))));
                p.sendSystemMessage(message);
            }
            if(s.page.equals("confirm"))s.pending="";
            if((page.equals("room")||page.equals("controls"))&&!s.page.equals("confirm")&&!s.page.equals("events"))
                s.roomParent=Lobby.roomParent(s.page);
            if(page.equals("confirm"))s.confirmParent=s.page;
            s.invalidate();
        }
        s.page=page;
        render(p);
    }
    void close(ServerPlayer p){
        Session s=session(p);s.access.resetClicks();s.page="";s.pending="";s.pendingView=false;s.invalidate();
        s.vanilla.clear(p);Wire.clear(p);
    }
    void act(ServerPlayer p,String action){
        SmallGame.input(p);
        if(SmallGame.contest(p)!=null&&!Set.of("leave","exit","lobby").contains(action)){
            if(seats.get(p.getUUID()).guests.contains(p.getUUID())){tell(p,"正在自由观战 · /sg leave 退出");return;}
            tell(p,"请用 /sgbuild 打开建筑赛选项");return;
        }
        if(SmallGame.watching(p,true)&&!Set.of("leave","exit","lobby").contains(action))return;
        Session s=session(p);UUID id=p.getUUID();Room r=seats.get(id);
        String[] a=action.split(" ",2);
        if(r!=null&&r.series&&Set.of("mode","limits","ready","unready","pvp","species","host","practice").contains(a[0])){
            tell(p,"派对自动准备 · /sg series 查看总分 · /sg series leave 退出");return;
        }
        switch(a[0]){
            case "open"->open(p,r!=null&&r.ballot!=null&&r.game==null&&r.countdown>now?"vote":r!=null&&r.returnAt!=0?(r.guests.contains(id)?"hud":"result"):Pages.panel(Wire.enhanced(p),r!=null&&r.game!=null&&!r.building,r!=null,catalog.containsKey(s.detail)));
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
            case "directory"->{s.filter="all";s.offset=0;open(p,"lobby");}
            case "fast"->previewMatch(p);
            case "settings"->{s.access.settings(p);open(p,"settings");}
            case "intro"->{
                Social.require(s.page.equals("settings"),"请先打开设置");
                social.toggle(id,Social.Option.INTRO);
                s.intro.enabled(p,social.allows(id,Social.Option.INTRO));open(p,"settings");
            }
            case "sound"->{s.quiet=!s.quiet;open(p,"settings");}
            case "star"->{
                Social.require(a.length==2&&catalog.containsKey(a[1])&&s.page.equals("lobby"),"请重新选择游戏");
                if(!s.stars.remove(a[1]))s.stars.add(a[1]);
                s.invalidate();
                s.offset=0;open(p,"lobby");
            }
            case "filter"->{
                Social.require(a.length==2&&Set.of("all","recent","popular").contains(a[1]),"无效分类");
                s.filter=a[1];s.offset=0;open(p,"lobby");
            }
            case "modes"->{
                Social.require(r==null&&a.length==2&&catalog.containsKey(a[1]),"请先选择游戏");
                s.detail=a[1];open(p,"modes");
            }
            case "match"->{
                Social.require(a.length==2&&r==null&&catalog.containsKey(s.detail),"请先选择游戏");
                match(p,false,s.detail,a[1]);
            }
            case "dequeue"->{queue.remove(id);open(p,"lobby");}
            case "social"->{
                Social.require(r==null||r.game==null&&!r.building,"比赛期间暂停社交操作");
                open(p,"social");
            }
            case "view"->{
                if(r!=null&&r.observerBar(id)&&action.equals("view toggle")){
                    r.spectators.get(id).toggle(p,r);open(p,"hud");return;
                }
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
            case "inline"->{
                Social.require(s.page.equals("profile")&&Wire.integrated(p),"请重新打开个人中心");
                var part=a[1].split(" ");
                int page=Integer.parseInt(part[1]);
                switch(part[0]){
                    case "points"->s.pointsPage=page;
                    case "history"->s.historyPage=page;
                    case "playtime"->s.playtimePage=page;
                    case "profile"->s.profilePage=page;
                }
                open(p,"profile");
            }
            case "profile","points","history","playtime"->{
                int page=a.length==1?0:Integer.parseInt(a[1]);
                switch(a[0]){
                    case "profile"->s.profilePage=page;
                    case "playtime"->s.playtimePage=page;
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
                // Browsing must leave location and room membership intact.
                s.detail=a[1];open(p,"detail");
            }
            case "hall"->{
                visitHall(p,a[1],r);
            }
            case "eventmenu"->{
                Social.require(SpecialEvents.editable(r,id),"仅房主能在准备阶段修改");
                var words=action.split(" ");
                Social.require(words.length==3,"无效操作");
                var pool=SpecialEvents.applicable(r.pack);
                int page=Integer.parseInt(words[2]);
                Social.require(page>=0&&page<SpecialEvents.pages(pool),"事件页码无效");
                if(!words[1].equals("page"))r.events.settings.change(words[1],pool,true);
                s.eventPage=page;
                if(!s.page.equals("events"))open(p,"events");
                else update(r);
            }
            case "room","cancel"->{
                if(r==null&&s.page.equals("confirm")&&a[0].equals("cancel")){open(p,"lobby");return;}
                s.pending="";
                if(r==null)throw new IllegalStateException("尚未加入");
                open(p,r.game==null||r.building?"room":"hud");
            }
            case "limits"->{
                if(r==null||a.length!=2||!a[1].matches("[0-9]{1,3} +[0-9]{1,3}"))
                    throw new IllegalArgumentException("入房后使用 /sg limits 最低人数 上限");
                var bounds=a[1].split(" +");
                r.limits(id,Integer.parseInt(bounds[0]),Integer.parseInt(bounds[1]),now);r.resetBuffer(now);r.automatic=false;
                open(p,"room");update(r);
            }
            case "pvp"->{
                if(r==null||a.length!=2||!(Set.of("on","off").contains(a[1])||a[1].equals("auto")&&r.suddenRound()>0))
                    throw new IllegalArgumentException("使用 /sg pvp on 或 off，绝杀玩法可选 auto");
                String before=r.pvpLabel();
                r.pvp(id,a[1].equals("on"));r.timedCombat=a[1].equals("auto");r.resetBuffer(now);r.automatic=false;
                if(!before.equals(r.pvpLabel()))announce(r,"本局 PvP · "+r.pvpLabel());
                open(p,"room");update(r);
            }
            case "species"->{
                if(r==null||a.length!=2)throw new IllegalArgumentException("请先入房并指定目标");
                r.selectProfile(id,a[1],now);r.resetBuffer(now);r.automatic=false;
                announce(r,"目标已切换为 "+r.profile().label());
                open(p,"room");update(r);
            }
            case "mode"->{
                if(r==null||a.length!=2)throw new IllegalArgumentException("请先入房并指定模式");
                var previous=r.selectedMode();
                r.selectMode(id,a[1]);r.resetBuffer(now);r.automatic=false;
                r.evaluate(now);
                if(previous!=r.selectedMode())announce(r,"模式已切换为 "+r.modeLabel());
                open(p,"room");update(r);
            }
            case "maps"->{
                Social.require(r!=null&&r.mapMenu()&&r.members.containsKey(id),"请在准备房间选择地图");
                if(r.ballot==null&&r.selection(arenas.scenes.playable(r.pack.id())).isEmpty()){
                    tell(p,"暂时没有可用地图，请检查地图池与预建索引");open(p,"room");return;
                }
                open(p,"vote");
            }
            case "vote"->{
                if(r!=null&&r.game==null&&r.ballot==null&&a.length==2&&r.members.containsKey(id)){
                    Social.require(r.selection(arenas.scenes.playable(r.pack.id())).stream().anyMatch(e->
                        e.card().id().equals(a[1])&&e.accepts(Math.max(r.minimum(),r.members.size()))),"当前地图不可用");
                    r.preferences.put(id,a[1]);tell(p,"已预选地图，准备后仍可改票");render(p);return;
                }
                if(r==null||r.game!=null||r.ballot==null||a.length!=2||!r.ballot.cast(id,a[1],now))
                    throw new IllegalStateException("投票已结束或地图无效");
                r.preferences.put(id,a[1]);tell(p,"选票已记录，截止前可修改");
                render(p);
            }
            case "ready","unready"->{
                if(r==null)throw new IllegalStateException("尚未加入");
                boolean before=r.ready.contains(id);
                r.ready(id,action.equals("ready"),now);
                Feel.personal(p,before==r.ready.contains(id)?Feel.Event.ALREADY:Feel.Event.READY);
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
                if(r==null&&s.page.equals("confirm")&&s.pending.startsWith("fast ")&&now<=s.expires){
                    String key=s.pending.substring(5);s.pending="";
                    try{
                        var pack=catalog.get(key.split(":")[0]);
                        Social.require(pack!=null&&s.previewHash.equals(pack.hash())&&(!social.grouped(id)||social.leader(id))
                            &&s.previewTeam.equals(List.copyOf(social.roster(id))),"队伍或玩法变化，请重新匹配");
                        var target=rooms.get(key);
                        if(target==null)target=Room.publicRoom(pack,Lobby.targetSlot(key),"",now);
                        Social.require(target.modeLabel().equals(s.previewMode),"模式变化，请重新匹配");
                        partyJoin(s.previewTeam,key,"",true);
                    }catch(RuntimeException failure){open(p,"lobby");throw failure;}
                    return;
                }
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
        if(r!=null&&!r.members.containsKey(visitor)&&!r.guests.contains(visitor)&&!r.permits(visitor,now,r.watchable()))
            return r.watchable()&&(!r.audience||!r.late)?"不开放观战":"限受邀玩家";
        return reason(pack,slot);
    }
    String reason(Pack pack,int slot){
        if(pack.mapped()&&!arenas.scenes.playable(pack.id()).available(pack.mapPool()))return "尚无通过预检的地图副本";
        String key=pack.id()+":"+slot;
        if(!arenas.available(pack.id()))return "未初始化或维度不足";
        if(blocked.contains(key))return "场地隔离";
        if(clearing.contains(key))return "清场中";
        Room r=rooms.get(key);
        if(r!=null&&r.watchable()&&r.pack.hash().equals(pack.hash()))return "";
        return r==null?"":r.unavailable(pack);
    }
    private void checkAdmission(ServerPlayer p,String game){
        String issue=session(p).fair.denied(policy,game);
        if(!issue.isEmpty())throw new IllegalStateException(issue);
    }
    private void join(ServerPlayer p,String target,Room from){
        Social.require(!series.contains(p.getUUID()),"请先 /sg series leave 退出连续派对");
        int slot=Lobby.targetSlot(target);
        Pack pack=catalog.get(target.substring(0,target.indexOf(':')));
        if(pack==null)throw new IllegalStateException("玩法已停用");
        String msg=reason(pack,slot);
        if(!msg.isEmpty())throw new IllegalStateException(msg);
        checkAdmission(p,pack.id());
        UUID id=p.getUUID();Room r=rooms.get(target);
        Social.require(r==null||r.permits(id,now,r.watchable()),"房间受限，请检查邀请、口令或观战设置");
        if(from==null&&social.leader(id)&&social.roster(id).size()>1&&(r==null||!r.watchable())){
            partyJoin(social.roster(id),target);return;
        }
        if(r==null)r=new Room(pack,slot);
        if(from!=null&&from==r)throw new IllegalStateException("已在该房间");
        boolean shield=r.roleRuntime!=null;
        if(shield)RoleRuntime.locator(p,true);
        try{
            String error=from==null?arenas.enter(p,pack.id(),slot)
                :arenas.transfer(p,from.pack.id(),from.slot,pack.id(),slot);
            if(!error.isEmpty())throw new IllegalStateException(error);
        }catch(RuntimeException failure){
            RoleRuntime.locator(p,from!=null&&from.roleRuntime!=null);
            throw failure;
        }
        if(!shield)RoleRuntime.locator(p,false);
        if(from!=null)remove(from,id,p,false,true);
        if(r.watchable()){
            enterAudience(p,r);
            return;
        }
        r.add(id,p.getName().getString(),pack);
        r.evaluate(now);
        rooms.put(target,r);seats.put(id,r);
        display(p);
        Session s=session(p);s.report=null;s.pending="";s.detail="";
        tell(p,"已加入 "+target+" · "+(Wire.enhanced(p)||pack.arenaHas("plots")?Pages.wording(pack.description()):Pages.goal(pack)+" · "+Pages.victory(pack)));
        Feel.personal(p,Feel.Event.JOIN);
        onPreparationEntry(p,r);
    }

    private void enterAudience(ServerPlayer p,Room r){
        UUID id=p.getUUID();
        try{
            if(r.contest!=null){
                r.admitGuest(id);seats.put(id,r);
                var s=session(p);s.report=null;s.detail="";
                r.contest.admitObserver(p);
                tell(p,"自由观战 · /sg leave 退出");
                return;
            }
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
            else {RoleRuntime.locator(p,false);arenas.restore(p);}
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
    private boolean openMapMenu(ServerPlayer p,Room r){
        if(!r.mapMenu())return false;
        if(r.ballot==null&&r.selection(arenas.scenes.playable(r.pack.id())).size()<(r.rolePlan==null?1:2))return false;
        open(p,"vote");
        return true;
    }
    private void onPreparationEntry(ServerPlayer p,Room r){
        if(!openMapMenu(p,r)){
            if(Wire.enhanced(p)||p.containerMenu instanceof Vanilla.Menu)open(p,"room");
            else close(p);
        }
        update(r);
    }

    void render(ServerPlayer p){
        if(SmallGame.contest(p)!=null&&!session(p).page.equals("contest"))return;
        Session s=session(p);
        if(SmallGame.watching(p,true)){
            var room=seats.get(p.getUUID());
            // A waiting seeker has a locked camera but still needs the round clock and role.
            if(!s.page.equals("hud")||room==null||room.search==null||!room.search.waiting(p.getUUID()))return;
        }
        s.pendingView=false;
        if(s.page.isEmpty())return;
        // Respawn replaces the vanilla LocalPlayer and its menu. Wait for the new level.
        if(!Wire.enhanced(p)&&!s.canOpen(p,now)){
            s.invalidate();s.pendingView=true;
            return;
        }
        View v=s.page.equals("contest")?s.contestView:s.page.equals("studio")?arenas.scenes.studio.view(p):Pages.build(this,p,s);
        if(v==null){close(p);return;}
        if(s.sent==null||!s.sent.buttons().equals(v.buttons())||!s.sent.title().equals(v.title())||!s.sent.page().equals(v.page()))
            s.key=Long.toString(++serial,36);
        if(v.page().equals("hud"))v=RoomHud.decorate(this,p,seats.get(p.getUUID()),v);
        View sent=new View(s.key,v.page(),v.title(),v.fields(),v.buttons(),now,v.deadline(),v.started());
        if(s.sent==null||!sent.page().equals(s.sent.page()))
            SmallGame.LOG.info("View {} {} {} fields={} actions={}",Wire.enhanced(p)?"enhanced":"vanilla",sent.page(),sent.title(),Lobby.socialPage(sent.page())?sent.fields().size():sent.fields().stream().map(Field::id).toList(),sent.buttons().size());
        s.sent=sent;
        String negotiation=Wire.negotiation(p);
        if(!negotiation.equals(s.negotiation)){
            s.negotiation=negotiation;
            SmallGame.LOG.info("SmallGame handshake: {}",negotiation);
        }
        if(Wire.enhanced(p)){
            Wire.show(p,sent);
            if(sent.page().equals("lobby"))Wire.gallery(p,this,sent);
            if(sent.page().equals("vote"))Wire.previews(p,sent,arenas.scenes.previews);
        }else s.vanilla.show(p,sent);
    }
    private long serial;
    private void update(Room r){
        for(UUID id:r.viewers()){
            var p=player(id);
            if(p==null||r.offline.containsKey(id))continue;
            if(r.game==null&&r.ballot==null&&session(p).page.equals("vote")&&session(p).sent!=null&&session(p).sent.deadline()!=0){
                open(p,"hud");
                continue;
            }
            if(!Wire.enhanced(p)){
                if(r.game==null||r.building)session(p).vanilla.preparation(p,r);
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
        r.events.release(id);
        if(p!=null)session(p).intro.stop(p);
        if(r.contest!=null&&p!=null){
            if(r.guests.contains(id))r.contest.leaveObserver(p);else r.contest.detach(p,true);
        }
        var departure=r.departure(id);
        if(departure!=null)saveResults(r,List.of(departure));
        if(r.rolePlan!=null&&r.game==null&&p!=null)p.sendOverlayMessage(Component.empty());
        if(r.rolePlan!=null&&!transferring)RoleRuntime.locator(p,false);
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
        if(p!=null){RoomHud.clear(session(p));session(p).activity.clear();}
        boolean observer=r.guests.remove(id);
        if(!observer&&r.series&&(p!=null||!r.retainSeriesSeat(id)))series.depart(id);
        if(!observer)r.remove(id,r.game!=null&&r.game.ownership()!=null?now+1:now);
        try{
            if(p!=null&&!transferring){
                returnFromRoom(p,r,toHall);
                Feel.personal(p,Feel.Event.LEAVE);
            }
        }catch(RuntimeException failure){
            blocked.add(r.key);SmallGame.LOG.error("Player restore "+r.key,failure);
            throw new IllegalStateException("恢复失败，已隔离房间，请重连恢复",failure);
        }finally{
            if(r.contest!=null){if(!observer&&r.members.isEmpty())finish(r,false);}
            else if(r.building&&!r.members.isEmpty()&&!stopped)restartPreparation(r);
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
        social.load(p.getUUID());
        session(p).intro.enabled(p,social.allows(p.getUUID(),Social.Option.INTRO));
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
                if(previous.roleRuntime!=null)RoleRuntime.locator(p,true);
                String reason=arenas.enter(p,previous.pack.id(),previous.slot);
                if(!reason.isEmpty())throw new IllegalStateException(reason);
                enterAudience(p,previous);
                return;
            }
            if(r==null||!r.offline.containsKey(id)){
                if(r==null&&inHub(p)){
                    var joined=session(p);
                    joined.visit(true);
                }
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
            if(r.roleRuntime!=null)RoleRuntime.locator(p,true);
            String reason=arenas.enter(p,r.pack.id(),r.slot);
            if(!reason.isEmpty())throw new IllegalStateException(reason);
            if(r.contest!=null){
                r.offline.remove(id);
                if(!r.contest.resume(p))remove(r,id,p);
                return;
            }
            if(r.supplies!=null&&r.game.alive(id)&&!arenas.supplyBackup(id))throw new IllegalStateException("重连背包备份失败");
            if(r.game!=null&&!r.out(id)){
                try{arenas.resume(p,r.pack.id(),r.slot,r.suspended.get(id),r.game);}
                catch(IllegalArgumentException invalidPosition){
                    remove(r,id,null);
                    if(!r.resumeWatch(id)){RoleRuntime.locator(p,false);arenas.restore(p);return;}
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
            RoleRuntime.locator(p,false);
            tell(p,"重连恢复失败 "+ex.getMessage());SmallGame.LOG.error("Reconnect",ex);
        }
    }
    void disconnect(ServerPlayer p){
        session(p).access.release(p);
        Arenas.clearLobbySpeed(p);
        queue.remove(p.getUUID());
        gates.detach(p.getUUID());
        social.disconnect(p.getUUID());
        arenas.scenes.studio.disconnect(p);
        arenas.scenes.drop(p.getUUID());
        arrivals.remove(p);
        var receipt=sessions.get(p.getUUID());
        if(receipt!=null)reports.save(p.getUUID(),receipt.report,now);
        cancelDig(p.getUUID());
        UUID id=p.getUUID();Room r=seats.get(id);
        try{
            if(r!=null&&r.contest!=null&&r.guests.contains(id)){
                r.contest.leaveObserver(p);remove(r,id,null);arenas.disconnect(p);return;
            }
            if(r!=null&&r.contest!=null){
                r.contest.detach(p,false);r.offline.put(id,r.retainSeriesSeat(id)?Long.MAX_VALUE:now+20L*r.pack.grace());arenas.disconnect(p);return;
            }
            if(r!=null&&r.liveMatch())reconnectViews.put(id,r);
            if(r!=null&&r.guests.contains(id)){
                if(r.search!=null)r.search.detach(p);
                if(r.roleRuntime!=null)r.roleRuntime.detach(p);
                remove(r,id,null);
                arenas.disconnect(p);
                return;
            }
            if(r!=null && r.wolves!=null)r.wolves.reset(p);
            if(r!=null)r.events.release(id);
            if(r!=null&&r.roleRuntime!=null)r.roleRuntime.disconnect(p);
            if(r!=null&&r.supplies!=null){r.supplies.disconnect(p);}
            var anchor=r!=null&&r.search!=null?r.search.anchor(id):null;
            if(r!=null&&r.search!=null)r.search.detach(p);
            if(r!=null&&r.projection!=null)r.projection.disconnect(id);
            if(r!=null){r.items.remove(id);r.offlineItems(id);}
            boolean standing=r!=null&&r.roleRuntime!=null&&r.liveMatch()&&r.game.alive(id);
            if(r!=null&&r.retainSeriesSeat(id)){
                r.offline.put(id,Long.MAX_VALUE);
            }else if(r!=null&&r.returnAt==0&&!r.building&&(r.pack.grace()>0||standing&&r.rolePlan.retainFigure())&&(r.game==null||r.game.alive(id)||r.roleRuntime!=null)){
                if(r.game!=null)r.suspended.put(id,anchor!=null?anchor:arenas.foot(p,r.pack.id(),r.slot));
                r.offline.put(id,standing?r.rolePlan.disconnectUntil(now,r.pack.grace(),true):now+20L*r.pack.grace());
                r.ready.remove(id);r.countdown=0;r.ballot=null;r.votingMaps=null;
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
        series.tick();
        if(now%20==0&&!queue.isEmpty())retryMatches();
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
        long roomsDone=System.nanoTime();
        restorePlots(1024);
        terrainStep();
        long terrainDone=System.nanoTime();
        if(now%5==0)festival.tick(this,server.getPlayerList().getPlayers());
        if(now%5==0)TabSummary.refresh(this,server.getPlayerList().getPlayers());
        for(var p:server.getPlayerList().getPlayers()){
            Session s=session(p);
            s.access.tick(p);
            s.fair.refresh(p,now,this);
            if((now&1)==0)s.fair.movement(p,this,seats.get(p.getUUID()));
            if(p.hasDisconnected())continue;
            if(s.activity.tick(p,seats.get(p.getUUID()),now)){
                var idleRoom=seats.get(p.getUUID());
                s.activity.clear();
                try{
                    remove(idleRoom,p.getUUID(),p,false);
                    arenas.hub.home(p);
                    tell(p,"连续 5 分钟未操作，已退出房间并返回主城");
                }catch(RuntimeException ex){SmallGame.LOG.error("Idle room exit "+idleRoom.key,ex);}
                continue;
            }
            arenas.hub.tick(p,now,s.weather);
            var travel=arenas.updateLobbySpeed(p);
            boolean allowJump=!seats.containsKey(p.getUUID())&&!p.isPassenger()&&!p.isInWater()&&!p.onClimbable()
                &&!p.getAbilities().flying&&(travel==Arenas.Travel.HALL||travel==Arenas.Travel.HUB&&inHub(p));
            if(s.airJump.step(allowJump?travel:Arenas.Travel.NORMAL,p.onGround(),p.getLastClientInput().jump(),now)){
                var v=p.getKnownMovement();
                double speed=Math.min(1,p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH));
                double factor=Math.min(1.12,1.45/Math.max(.01,v.horizontalDistance()));
                p.setDeltaMovement(v.x*factor,AirJump.impulse(speed)+Math.clamp(v.y*.2,-.075,.1),v.z*factor);p.hurtMarked=true;p.resetFallDistance();
            }
            gates.tick(this,p,now);
            Room audioRoom=seats.get(p.getUUID());
            try{s.intro.tick(p,audioRoom,now);}
            catch(RuntimeException failed){
                s.intro.enabled(p,false);
                SmallGame.LOG.warn("Intro disabled for this session",failed);
            }
            if(now%4==0)Wire.syncRoster(p,roster);
            Wire.audioContext(p,audioRoom);
            boolean inMainHub=inHub(p);
            s.music.tick(p,audioRoom,now,inMainHub,s.canOpen(p,now));
            s.feel.readyPrompt(p,audioRoom,now,audioRoom!=null&&!s.activity.warning(now)&&s.canOpen(p,now));
            s.feel.flush(p,audioRoom,now);
            display(p);
            if(s.jump!=null){
                double height=s.jump.sample(travel,p.onGround(),p.getY());
                if(height>0)SmallGame.LOG.info("Jump trial {} peak_mm={}",travel,Math.round(height*1000));
            }
            s.visit(inMainHub);
            if(s.arrivalPanel&&s.canOpen(p,now)){
                if(!s.page.isEmpty()&&!s.page.equals("hud"))s.arrivalPanel=false;
                else if(p.containerMenu==p.inventoryMenu){
                    s.arrivalPanel=false;
                    open(p,"lobby");
                }
            }
            if(s.pendingView&&s.canOpen(p,now))render(p);
            if(s.report!=null){
                if(now>=s.report.expires()){
                    s.report=null;
                    if(s.page.equals("result"))close(p);
                }
            }
            if(now%20!=0)continue;
            TabSummary.send(this,p,s,now);
            if(s.page.isEmpty()&&!s.arrivalPanel&&inHub(p)&&p.containerMenu==p.inventoryMenu)open(p,"hud");
            else if(s.page.equals("hud")&&audioRoom==null)render(p);
            if(Lobby.directory(s.page)||s.page.equals("detail")||s.page.equals("server")||s.page.equals("studio")&&arenas.scenes.studio.busy())render(p);
            if(s.page.equals("confirm")&&now>s.expires&&(seats.containsKey(p.getUUID())||s.pending.startsWith("fast ")))act(p,"cancel");
        }
        long took=System.nanoTime()-t;maxNanos=Math.max(maxNanos,took);totalNanos+=took;samples++;
        if(took>=40_000_000L&&now-lastSlowLog>=20){
            lastSlowLog=now;
            SmallGame.LOG.info("Slow tick={} rooms_us={} field_us={} sessions_us={}",now,(roomsDone-t)/1000,(terrainDone-roomsDone)/1000,(took-terrainDone+t)/1000);
        }
        recentTicks[cursor]=took;cursor=(cursor+1)%recentTicks.length;
    }
    private long lastSlowLog;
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
    private void closeTargets(Room r){
        if(r.rolePlan!=null)for(var id:r.viewers())RoleRuntime.locator(player(id),false);
        if(r.roleRuntime!=null){r.roleRuntime.close();r.roleRuntime=null;}
        if(r.search!=null){r.search.close();r.search=null;r.game.search.input=null;}
        if(r.wolves!=null){r.wolves.close();r.wolves=null;}
    }
    private void settleMatch(Room r){
        r.events.clear();
        if(r.roleRuntime!=null)r.roleRuntime.reveal();
        closeTargets(r);
        r.returnAt=now+Math.max(SpectatorView.SETTLEMENT,r.rolePlan==null?0:r.rolePlan.clock().result());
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
        if(r.series)series.capture(r,receipts);
        saveResults(r,results);
        r.awards=new AwardShow(r,Honors.match(r,receipts),now);
        for(var id:r.guests)watch(r,id,shot,null);
        receipts.forEach((id,report)->{
            if(r.offline.containsKey(id))reports.save(id,report,now);
            else watch(r,id,shot,report);
        });
    }
    private void advance(Room r){
        if(r.search!=null&&r.search.revealUntil!=0){
            if(now>=r.search.revealUntil)settleMatch(r);
            return;
        }
        if(r.returnAt!=0){
            if(now>=r.returnAt||r.members.isEmpty())finish(r,true);
            else{
                observe(r);
                if(r.awards!=null){
                    r.awards.tick(this,r,now);
                }
                if((r.returnAt-now)%20==0)for(UUID id:r.spectators.keySet()){
                    var p=player(id);
                    if(p!=null&&(session(p).page.equals("hud")||session(p).page.equals("result")))render(p);
                }
            }
            return;
        }
        for(var e:Map.copyOf(r.offline).entrySet())if(now>=e.getValue())remove(r,e.getKey(),null);
        if(r.finished)return;
        if(r.members.isEmpty()){finish(r,false);return;}
        if(r.contest!=null){
            if(r.contest.tick())finish(r,r.contest.completed());
            else if(r.awards==null)r.contest.observeGuests();
            return;
        }
        if(r.game==null){
            if(r.bufferUntil!=0&&now>=r.bufferUntil){r.bufferUntil=0;r.evaluate(now);update(r);}
            if(now%20==0||r.countdown!=0&&now>=r.countdown){
                for(var id:List.copyOf(r.members.keySet())){
                    var online=player(id);
                    if(online==null)continue;
                    String issue=session(online).fair.denied(policy,r.pack.id());
                    if(!issue.isEmpty()){
                        tell(online,issue);remove(r,id,online);
                        if(r.finished||r.members.isEmpty())return;
                    }
                }
            }
            if(r.rolePlan!=null&&now%4==0)for(var id:r.members.keySet()){
                var p=player(id);
                if(p==null||r.offline.containsKey(id))continue;
                long age=now-r.probabilitySince.computeIfAbsent(id,k->now);
                if(age<=20||age%20==0)p.sendOverlayMessage(Component.literal(roleHistory.estimate(r,id,(int)Math.min(age,20))));
            }
            if(r.countdown!=0&&!clearing.contains(r.key)&&!blocked.contains(r.key)){
                if(r.pack.arenaHas("plots")){
                    if(now<r.countdown)return;
                    for(var id:r.members.keySet()){var member=player(id);if(member!=null)session(member).intro.stop(member);}
                    r.contest=new ContestHost(this,r);r.countdown=0;
                    for(var id:r.members.keySet())timers.clear(player(id));
                    r.contest.start();return;
                }
                if(r.mapPolicy!=null){
                    var before=r.ballot;
                    try{
                        if(before==null&&r.rolePlan!=null)r.weights=roleHistory.seats(r.pack.id(),r.members.keySet());
                        if(!r.poll(arenas.scenes.playable(r.pack.id()),previousMaps.get(r.key),now)){
                            r.countdown=r.ballot.deadline;
                            for(var id:r.members.keySet()){
                                var voter=player(id);
                                if(voter==null)continue;
                                if(before!=r.ballot)open(voter,"vote");
                                else if(now%20==0&&!Wire.enhanced(voter)&&session(voter).page.equals("vote"))render(voter);
                            }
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
                r.countdown=now+r.preparation();
                for(UUID id:r.members.keySet()){
                    var p=Objects.requireNonNull(player(id));
                    session(p).report=null;
                    open(p,"hud");
                    if(r.copy!=null){
                        p.sendOverlayMessage(Component.empty());
                        if(r.copy.large()||r.copy.prebuilt())continue;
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
                for(var p:players)session(p).intro.stop(p);
                if(r.copy!=null)previousMaps.put(r.key,r.copy.entry().card().id());
                if(r.game.cover()!=null)previousFootprints.put(r.key,r.game.board().footprint());
                if(r.game.roles!=null)for(var p:players)RoleRuntime.locator(p,true);
                if(r.skyWait){
                    arenas.start(r.pack.id(),r.slot,r.game.board(),players);
                    r.skyWait=false;
                }else r.opening.release();
                arenas.retireWaiting(r.pack.id(),r.slot);
                r.opening=null;
                r.countdown=0;
                r.safeUntil=r.game.graceTicks==0?0:now+r.game.graceTicks;
                r.game.rebase(now+r.game.graceTicks);r.start=now;r.building=false;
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
                    r.wolves.audience=r;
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
                if(r.safeUntil==0){r.grantItems(now);r.holders.sync(r,now);}
                if(r.profile()!=null)SmallGame.LOG.info("Target profile {} {}",r.key,r.profile().id());
                SmallGame.LOG.info("Started {} {} revision {} layers {} tick={}",r.key,r.match,r.pack.hash(),r.game.board().layers(),now);
                Map<Integer,StringJoiner> names=new HashMap<>();
                if(r.teams!=null)r.members.forEach((id,name)->names.computeIfAbsent(r.teams.index(id),k->new StringJoiner("、")).add(name));
                for(var p:players){
                    if(r.teams!=null){
                        String team=r.teams.name(p.getUUID());
                        tell(p,team+" · "+names.get(r.teams.index(p.getUUID())));
                    }
                    if(r.safeUntil==0)Feel.personal(p,Feel.Event.START);
                    if(r.safeUntil!=0)RoleRuntime.title(p,"§e5","自由移动 · 地板暂不掉落");
                    else if(r.game.roles==null&&r.search==null&&!r.game.board().pillars())RoleRuntime.title(p,"§aGO! §f"+Pages.headline(r),Pages.victory(r));
                    tell(p,"§e玩法目标 §f"+r.pack.name()+" · "+r.modeLabel()+" · "+Pages.objective(r));
                    tell(p,"§a获胜条件 §f"+Pages.victory(r));
                    if(r.practice)tell(p,"练习局 · 不记录战绩与大厅积分");
                    session(p).pending="";open(p,"hud");
                }
            }
            return;
        }
        if(r.building)return;
        if(r.safeUntil!=0){
            long left=r.safeUntil-now;
            if(left>0){
                if(left%20==0)for(var id:r.members.keySet()){
                    var p=player(id);
                    if(p!=null)RoleRuntime.title(p,(left<=40?"§c":"§e")+left/20,"自由移动 · 地板暂不掉落");
                }
                return;
            }
            r.safeUntil=0;r.start=now;r.grantItems(now);r.holders.sync(r,now);
            for(var id:r.members.keySet()){
                var p=player(id);
                if(p!=null){Feel.personal(p,Feel.Event.START);RoleRuntime.title(p,"§aGO!","脚下方块开始掉落");}
            }
            update(r);
        }
        r.events.tick(r,now);
        if(r.finaleThreshold<0){
            int threshold=switch(IntroShot.Cut.of(r.pack)){case RUN->2;case RISE->3;default->0;};
            r.finaleThreshold=r.members.size()>threshold?threshold:0;
        }
        int remaining=0;
        Map<UUID,Foot> feet=HashMap.newHashMap(r.members.size());
        for(UUID id:r.members.keySet()){
            if(!r.game.alive(id))continue;
            remaining++;
            if(r.offline.containsKey(id))continue;
            var p=player(id);
            var anchor=r.search==null?null:r.search.anchor(id);
            if(p!=null){
                if(anchor==null&&p.level()==r.matchLevel)r.sounds.movement(p,now,r.game.waterHazard||r.game.landing!=null);
                feet.put(id,anchor!=null?anchor:arenas.foot(p,r.pack.id(),r.slot));
            }
        }
        if(r.finaleThreshold>0&&remaining<=r.finaleThreshold){
            r.finaleThreshold=0;
            if(remaining>1)announce(r,remaining==2?"最后两人 · 决战开始":"场上仅剩三人",true);
        }
        if((now-r.start)%5==0&&r.game.search==null)
            feet.forEach((id,foot)->r.motion.computeIfAbsent(id,k->new Honors.Motion()).step(foot,now));
        for(UUID id:feet.keySet())r.playTicks.merge(id,1L,Long::sum);
        if(r.wolves!=null)advanceTargets(r);
        if(r.supplies!=null)r.supplies.before(now,feet);
        if(r.game.ownership()!=null&&r.game.ownership().assist!=null){
            for(var id:r.contact.drain(now)){
                var sender=player(id);
                if(sender!=null&&r.contact.attack(r,sender,-1,now)){
                    tell(sender,"已传出标记");
                    r.holders.sync(r,now,(ServerPlayer)r.matchLevel.getEntity(r.contact.recipient()));
                    update(r);
                }else if(sender!=null&&!r.contact.notice(id,now).isEmpty())Feel.personal(sender,Feel.Event.MISS);
            }
        }
        if(r.roleRuntime!=null)r.roleRuntime.before(now-r.start);
        int previousRound=r.game.round();
        r.game.tick(now,feet,arenas.effects(r.pack.id(),r.slot));
        if(previousRound!=r.game.round()&&r.game.round()==r.suddenRound())
            announce(r,"绝杀时间 · 每 1.5 秒换色 · PvP "+(r.pvp()?"开启":"关闭"));
        if(r.roleRuntime!=null)r.roleRuntime.after();
        if(r.game.territory!=null&&r.game.territory.tools!=null){
            for(UUID id:feet.keySet()){
                var viewer=player(id);
                if(viewer==null||viewer.level()!=r.matchLevel)continue;
                display(viewer);
                AreaDisplay.show(r,viewer,feet.get(id));
            }
        }
        if(r.game.landing!=null){
            for(var id:r.game.landing.splashes){
                var diver=player(id);
                if(diver!=null&&diver.level()==r.matchLevel)r.sounds.splash(diver,now);
            }
            if(!r.game.done())resetLanding(r);
        }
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
            if(r.search!=null)r.search.overview(now);
            else settleMatch(r);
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
        String condition=" · 获胜条件："+Pages.victory(r);
        var recorded=results.stream().map(e->new Career.Entry(e.player(),e.name(),e.result(),e.ticks(),e.detail()+condition)).toList();
        career.record(new Career.Batch(r.match,System.currentTimeMillis(),r.pack.id(),r.pack.name(),r.modeLabel(),r.slot,recorded));
    }
    private void watch(Room r,UUID id,SpectatorView.Shot shot,MatchReport report){
        boolean terminal=r.returnAt!=0;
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
            if(report!=null)report.scene(p);
            else RoleRuntime.title(p,"本局结束","观战结算");
            open(p,"hud");
            tell(p,r.awards!=null?r.awards.summary:"本局结束");
            if(r.game.search!=null&&!r.game.search.reveal.isEmpty())tell(p,"幸存藏点（相对场心） "+r.game.search.reveal);
        }else{
            MatchReport.eliminated(p,r.game,id);
            open(p,"hud");
            tell(p,r.freeCamera()?"1 指南针打开面板 · 5 切换玩家 · 7 自由视角 · 9 退出房间":"1 指南针打开面板 · 5 中继器切换视角 · 9 退出房间");
        }
    }
    private void observe(Room r){
        for(var entry:r.spectators.entrySet()){
            var p=player(entry.getKey());
            if(p!=null)entry.getValue().tick(p,r,now);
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
            long buildAt=System.nanoTime();
            if(!r.sceneReady&&arenas.buildStep(r.pack.id(),r.slot,r.game,budget,(int)Math.min(Arenas.PREPARE,now-r.start))){
                long oldEnd=r.countdown;
                r.fieldReady(now);
                if(r.copy==null&&oldEnd!=r.countdown)update(r);
                SmallGame.LOG.info("SceneReady {} tick={}",r.key,now);
            }
            long checkedAt=System.nanoTime();
            if(checkedAt-buildAt>10_000_000L&&r.copy!=null)SmallGame.LOG.info("Preload {} tick={} us={}",r.key,now,(checkedAt-buildAt)/1000);
            if(!r.sceneReady||r.copy==null&&now<r.countdown){
                terrain.addLast(r);return;
            }
            var players=r.members.keySet().stream().map(this::player).map(Objects::requireNonNull).toList();
            if(r.copy!=null){
                arenas.stage(r.pack.id(),r.slot,players);
                SmallGame.LOG.info("Deck {} seats={} transfer_us={}",r.key,players.size(),(System.nanoTime()-checkedAt)/1000);
            }
            var origin=arenas.origin(r.pack.id(),r.slot);
            r.shiftX=origin.getX()-512*r.slot;
            r.shiftZ=origin.getZ();
            r.matchLevel=players.getFirst().level();
            r.skyWait=true;
            r.countdown=now+(r.copy==null?0:Prebuilt.WAIT_TICKS);
            if(r.copy!=null){
                update(r);
                var card=r.copy.entry().card();
                for(var p:players)RoleRuntime.title(p,r.rolePlan==null?card.title():r.rolePlan.pursuit().title(card),"地图上方准备 · 5 秒后进入出生点");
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
        r.events.clear();
        if(r.finished)return;
        boolean contest=r.contest!=null;
        if(r.series)series.roundEnd(r,success);
        if(contest){
            var host=r.contest;
            endAudience(r);
            try{host.close();}finally{r.contest=null;clearing.add(r.key);plotCleanup.put(r.key,host);}
        }
        endAudience(r);
        for(UUID id:r.members.keySet())cancelDig(id);
        if(r.supplies!=null)r.supplies.close();
        r.supplies=null;
        // Abort rollback must finish before restoring the deck inside the survival edit area.
        arenas.restoreWaiting(r.pack.id(),r.slot);
        r.contact.close();
        r.holders.clear(r);
        closeTargets(r);
        if(!r.finish())return;
        rooms.remove(r.key);
        Room next=success&&!stopped&&!r.series?r.nextRound(catalog.get(r.pack.id())):null;
        SmallGame.LOG.info("Finish {} {} {} tick={}",r.key,r.match,!success?"中止":contest?"建筑赛完成":r.game.winner()==null && r.game.champions.isEmpty()?"无人获胜":"有冠军",now);
        for(UUID id:r.members.keySet()){
            seats.remove(id);
            ServerPlayer p=player(id);
            if(p==null||r.offline.containsKey(id))continue;
            try{
                if(r.opening!=null)r.opening.detach(p);
                var view=r.spectators.remove(id);
                if(view!=null)view.detach(p);
                Session s=session(p);
                if(next!=null&&!p.hasDisconnected()&&s.fair.denied(policy,next.pack.id()).isEmpty()&&arenas.transfer(p,r.pack.id(),r.slot,r.pack.id(),r.slot).isEmpty()){
                    close(p);
                    next.add(id,r.members.get(id),next.pack);
                    seats.put(id,next);
                    rooms.put(next.key,next);
                    display(p);
                }else returnFromRoom(p,r,success&&!r.series);
                if(success&&contest){s.report=null;tell(p,"建筑赛结束 · 战绩已结算");}
                else if(success){
                    if(s.report==null)s.report=MatchReport.create(r,id,now);
                    s.report.sendChat(p);
                }else {s.report=null;tell(p,"本局中止，已退出房间");}
            }catch(Exception e){blocked.add(r.key);SmallGame.LOG.error("Player restore "+r.key,e);}
        }
        if(next!=null){
            next.resetBuffer(now);
            for(UUID id:next.members.keySet())open(player(id),"hud");
        }
        if(r.game!=null){
            r.restoreLayout=success&&!stopped&&r.copy==null;
            terrain.remove(r);clearing.add(r.key);terrain.addLast(r);
        }
    }
    void stop(){
        stopped=true;roster.flush();loader.shutdown();career.close();roleHistory.close();
        for(var r:List.copyOf(rooms.values()))finish(r,false);
        while(!plotCleanup.isEmpty())restorePlots(8192);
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
