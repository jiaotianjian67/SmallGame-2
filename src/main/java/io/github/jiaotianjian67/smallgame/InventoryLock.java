package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Server enforcement never depends on the optional client-side screen guard. */
public final class InventoryLock {
    record State(boolean locked) implements CustomPacketPayload {
        static final Type<State> TYPE=new Type<>(Identifier.parse("smallgame:inventory_lock_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC=StreamCodec.of(
            (buf,p)->buf.writeBoolean(p.locked),buf->new State(buf.readBoolean()));
        public Type<State> type(){return TYPE;}
    }
    private static final Set<ServerGamePacketListenerImpl> notified=Collections.newSetFromMap(new IdentityHashMap<>());
    static void register(){
        PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->notified.remove(handler));
    }
    static void sync(ServerPlayer p,boolean locked){
        if(notified.contains(p.connection)==locked || !ServerPlayNetworking.canSend(p,State.TYPE))return;
        ServerPlayNetworking.send(p,new State(locked));
        if(locked)notified.add(p.connection);else notified.remove(p.connection);
    }
    // Never apply client-proposed slot changes. Only the current server overlay can be used.
    public static boolean intercept(ServerPlayer p,ServerboundContainerClickPacket packet){
        var menu=p.containerMenu;
        if(menu instanceof RoleMarket.Menu shop){shop.buy(p,packet);return true;}
        boolean platform=menu instanceof Vanilla.Menu;
        int base=platform?menu.slots.size()-9:36;
        if(!platform&&!SmallGame.locked(p))return false;
        var storage=SupplyRuntime.active(p);
        if(storage!=null&&menu==p.inventoryMenu){
            try{storage.click(p,packet,SmallGame.live.now);}
            finally{
                int before=menu.getStateId();
                SmallGame.live.display(p);
                if(menu.getStateId()==before&&!storage.dragging(p.getUUID()))menu.sendAllDataToRemote();
            }
            return true;
        }
        boolean valid=(platform||menu==p.inventoryMenu)&&packet.containerId()==menu.containerId
            &&packet.stateId()==menu.getStateId()&&menu.getCarried().isEmpty();
        int slot=clickSlot(packet.slotNum(),base,packet.buttonNum(),packet.containerInput());
        try{
            if(valid&&menu instanceof Vanilla.Menu panel&&panel.stillValid(p)
                    &&(menuClick(packet.slotNum(),packet.buttonNum(),packet.containerInput())
                        ||panel.choices.containsKey((int)packet.slotNum())&&packet.buttonNum()==0
                        &&packet.containerInput()==ContainerInput.PICKUP))
                panel.clicked(packet.slotNum(),packet.buttonNum(),packet.containerInput(),p);
            else if(valid&&slot>=0&&(menu==p.inventoryMenu||!Wire.enhanced(p))&&!(menu instanceof Vanilla.Menu m&&!m.choices.isEmpty()))SmallGame.live.clickShortcut(p,slot);
        }finally{
            // Cancel vanilla prediction handling. Send only the post-action menu, including its cursor.
            if(p.containerMenu==menu)menu.sendAllDataToRemote();
        }
        return true;
    }
    static boolean menuClick(int index,int button,ContainerInput type){
        return index>=0&&index<54&&button==0&&type==ContainerInput.PICKUP;
    }
    static int clickSlot(int index,int base,int button,ContainerInput type){
        int slot=index-base;
        if(type!=ContainerInput.PICKUP||(button!=0&&button!=1))return -1;
        return slot==0||slot==4||slot==8?slot:-1;
    }
    private InventoryLock(){}
}
