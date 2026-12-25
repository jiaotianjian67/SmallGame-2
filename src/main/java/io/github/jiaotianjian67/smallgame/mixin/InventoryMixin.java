package io.github.jiaotianjian67.smallgame.mixin;

import io.github.jiaotianjian67.smallgame.InventoryLock;
import io.github.jiaotianjian67.smallgame.SmallGame;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Intercept after vanilla dispatch to the server thread, before any inventory mutation. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class InventoryMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    // Locked cameras discard movement, so vanilla cannot refresh the last airborne sample.
    // Clear only that stale sample. Vanilla resets its own counter on the same tick.
    @Inject(method="tickPlayer",at=@At("HEAD"))
    private void smallgame$lockedCamera(CallbackInfoReturnable<Boolean> ci){
        if(clientIsFloating&&SmallGame.holdMovement(player))clientIsFloating=false;
    }

    @Inject(method="handleSetCarriedItem",at=@At("TAIL"))
    private void smallgame$bladeSlot(ServerboundSetCarriedItemPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(player.getInventory().getSelectedSlot()!=0)SmallGame.cancelBlade(player);
    }
    private static final String THREAD="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Inject(method="handleAcceptPlayerLoad",at=@At("RETURN"))
    private void smallgame$levelLoaded(CallbackInfo ci){
        SmallGame.levelLoaded(player);
    }

    @Inject(method="handlePlayerAbilities",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$holdFlight(CallbackInfo ci){
        if(SmallGame.hovering(player)||SmallGame.settling(player)){
            player.onUpdateAbilities();
            ci.cancel();
        }
    }

    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$scene(ServerboundMovePlayerPacket packet,CallbackInfo ci){
        if(packet.hasRotation()&&(packet.getYRot(player.getYRot())!=player.getYRot()||packet.getXRot(player.getXRot())!=player.getXRot()))SmallGame.input(player);
        if(SmallGame.holdMovement(player)||SmallGame.outsideCamera(player,packet))ci.cancel();
    }

    @Inject(method="handleTeleportToEntityPacket",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$restrictSpectate(CallbackInfo ci){
        if(SmallGame.watching(player,false))ci.cancel();
    }

    @Inject(method="handleContainerClick",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$click(ServerboundContainerClickPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(InventoryLock.intercept(player,packet))ci.cancel();
    }

    @Inject(method="handlePickItemFromBlock",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$pick(ServerboundPickItemFromBlockPacket packet,CallbackInfo ci){
        if(SmallGame.plotCreative(player))return;
        if(!SmallGame.locked(player))return;
        if(!SmallGame.pickShape(player,packet.pos()))player.containerMenu.sendAllDataToRemote();
        ci.cancel();
    }

    @Inject(method="handleSetCreativeModeSlot",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$contestSlot(ServerboundSetCreativeModeSlotPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(SmallGame.plotCreative(player))return;
        if(SmallGame.contestSlot(player,packet)){ci.cancel();return;}
        if(SmallGame.locked(player)){
            player.containerMenu.sendAllDataToRemote();ci.cancel();
        }
    }

    @Inject(method={"handlePlaceRecipe","handleContainerButtonClick",
        "handleBundleItemSelectedPacket","handlePickItemFromEntity",
        "handleContainerSlotStateChanged"},require=5,
        at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$edit(CallbackInfo ci){
        if(SmallGame.plotCreative(player))return;
        if(SmallGame.locked(player)){
            player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method="handlePlayerAction",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$action(ServerboundPlayerActionPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(SmallGame.pillarFrozen(player)){player.connection.ackBlockChangesUpTo(packet.getSequence());ci.cancel();return;}
        if(SmallGame.plotCreative(player)){
            switch(packet.getAction()){
                case START_DESTROY_BLOCK,STOP_DESTROY_BLOCK,ABORT_DESTROY_BLOCK -> {
                    if(!SmallGame.plotInside(player,packet.getPos())){
                        player.connection.ackBlockChangesUpTo(packet.getSequence());
                        if(player.isWithinBlockInteractionRange(packet.getPos(),1))
                            player.connection.send(new ClientboundBlockUpdatePacket(player.level(),packet.getPos()));
                        ci.cancel();
                    }
                }
                default -> {}
            }
            return;
        }
        if(!SmallGame.locked(player))return;
        SmallGame.suppressSwing(player);
        player.connection.ackBlockChangesUpTo(packet.getSequence());
        switch(packet.getAction()){
            case START_DESTROY_BLOCK,STOP_DESTROY_BLOCK,ABORT_DESTROY_BLOCK ->
                {if(!SmallGame.denyBlock(player,packet.getPos(),packet.getDirection())&&(packet.getAction()!=ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK||!SmallGame.buildingBag(player)))
                    SmallGame.dig(player,packet.getPos(),packet.getSequence(),
                    packet.getAction()==ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);}
            case RELEASE_USE_ITEM -> SmallGame.releaseRoleItem(player);
            case DROP_ITEM,DROP_ALL_ITEMS,SWAP_ITEM_WITH_OFFHAND -> {
                if(!SmallGame.storageAction(player,packet.getAction()))player.containerMenu.sendAllDataToRemote();
            }
            default -> {}
        }
        ci.cancel();
    }

    @Inject(method="handleUseItem",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$use(ServerboundUseItemPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(SmallGame.pillarUse(player,packet.getHand())){player.connection.ackBlockChangesUpTo(packet.getSequence());ci.cancel();return;}
        if(SmallGame.plotCreative(player))return;
        if(!SmallGame.locked(player))return;
        SmallGame.suppressSwing(player);
        player.connection.ackBlockChangesUpTo(packet.getSequence());
        SmallGame.use(player,packet.getHand(),packet.getSequence());
        ci.cancel();
    }

    @Inject(method="handleUseItemOn",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$useOn(ServerboundUseItemOnPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(SmallGame.pillarUse(player,packet.getHand())){player.connection.ackBlockChangesUpTo(packet.getSequence());ci.cancel();return;}
        if(SmallGame.plotCreative(player)){
            var hit=packet.getHitResult();
            var pos=hit.getBlockPos();
            if(!SmallGame.plotInside(player,pos)&&!SmallGame.plotInside(player,pos.relative(hit.getDirection()))){
                player.connection.ackBlockChangesUpTo(packet.getSequence());
                ci.cancel();
            }
            return;
        }
        if(!SmallGame.locked(player))return;
        SmallGame.suppressSwing(player);
        player.connection.ackBlockChangesUpTo(packet.getSequence());
        if(SmallGame.studioTool(player,packet.getHitResult().getBlockPos(),packet.getHand())){ci.cancel();return;}
        if(SmallGame.observerBar(player)){
            SmallGame.use(player,packet.getHand(),packet.getSequence());
            ci.cancel();return;
        }
        if(SmallGame.facility(player,packet.getHitResult().getBlockPos())){ci.cancel();return;}
        if(SmallGame.denyBlock(player,packet.getHitResult().getBlockPos(),packet.getHitResult().getDirection())){ci.cancel();return;}
        if(SmallGame.gate(player,-1,packet.getHitResult().getBlockPos())){ci.cancel();return;}
        if(!SmallGame.floorTool(player,packet)&&!SmallGame.build(player,packet))SmallGame.use(player,packet.getHand(),packet.getSequence());
        ci.cancel();
    }

    @Inject(method="handleInteract",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$interact(ServerboundInteractPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(!SmallGame.locked(player))return;
        SmallGame.suppressSwing(player);
        if(SmallGame.plotCreative(player)){
            if(SmallGame.plotVendor(player,packet.entityId())||!SmallGame.plotEntity(player,packet.entityId()))ci.cancel();
            return;
        }
        if(SmallGame.gate(player,packet.entityId(),null)){ci.cancel();return;}
        if(!SmallGame.capture(player,packet.entityId(),false,packet.hand()==net.minecraft.world.InteractionHand.MAIN_HAND))
            SmallGame.use(player,packet.hand(),-1);
        ci.cancel();
    }

    @Inject(method="handleAnimate",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER))
    private void smallgame$inspect(ServerboundSwingPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(packet.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)SmallGame.inspect(player);
    }

    @Inject(method="handleAttack",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void smallgame$attack(ServerboundAttackPacket packet,CallbackInfo ci){
        SmallGame.input(player);
        if(!SmallGame.locked(player)||SmallGame.plotEntity(player,packet.entityId())||SmallGame.vanillaAttack(player,packet.entityId()))return;
        ci.cancel();
        if(!SmallGame.capture(player,packet.entityId(),true,true))SmallGame.attack(player,packet.entityId());
    }

    // Edit requests are filtered asynchronously. Check at commit time on the server thread.
    @Inject(method={"updateBookContents","signBook"},require=2,at=@At("HEAD"),cancellable=true)
    private void smallgame$book(CallbackInfo ci){
        SmallGame.input(player);
        if(SmallGame.plotCreative(player))return;
        if(SmallGame.locked(player))ci.cancel();
    }
}
