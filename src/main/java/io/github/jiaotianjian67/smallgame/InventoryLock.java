package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
    public static boolean platformMenu(ServerPlayer p){return p.containerMenu instanceof Vanilla.Menu;}
    private InventoryLock(){}
}
