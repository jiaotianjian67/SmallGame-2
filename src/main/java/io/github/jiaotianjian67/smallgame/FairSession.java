package io.github.jiaotianjian67.smallgame;

import java.util.StringJoiner;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Per connection. Only the narrow VoxelMap settings channel is implemented here. */
final class FairSession {
    private record Settings() implements CustomPacketPayload {
        static final Type<Settings> TYPE=new Type<>(Identifier.fromNamespaceAndPath("voxelmap","settings"));
        static final StreamCodec<RegistryFriendlyByteBuf,Settings> CODEC=StreamCodec.of(
            (buf,value)->buf.writeByte(0).writeUtf(FairPlay.VOXEL),
            buf->{buf.readByte();buf.readUtf(2048);return new Settings();});
        public Type<Settings> type(){return TYPE;}
    }
    private static boolean bridge;
    static void register(){
        var loader=FabricLoader.getInstance();
        if(loader.getEnvironmentType()!=EnvType.SERVER||loader.isModLoaded("voxelmap"))return;
        try{
            PayloadTypeRegistry.clientboundPlay().register(Settings.TYPE,Settings.CODEC);
            bridge=true;
        }catch(IllegalArgumentException duplicate){
            SmallGame.LOG.warn("VoxelMap settings channel unavailable. Check the server map policy provider.",duplicate);
        }
    }

    boolean maintenance;
    void maintain(ServerPlayer p,boolean enable){
        if(maintenance==enable)return;
        maintenance=enable;
        sent=false;next=0;
        if(!enable){
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSystemChatPacket(
                Component.literal("§6参赛限制已恢复"+FairPlay.XAERO),false));
            windows.clear();tracked=null;
        }
    }
    private final java.util.EnumMap<IncidentWindow.Kind,IncidentWindow> windows=new java.util.EnumMap<>(IncidentWindow.Kind.class);
    void incident(ServerPlayer p,Platform live,IncidentWindow.Kind kind){
        if(maintenance||p.hasDisconnected()||p.isSpectator())return;
        var decision=windows.computeIfAbsent(kind,k->new IncidentWindow()).sample(live.now,
            p.connection.latency()<180&&p.level().getServer().getAverageTickTimeNanos()<55_000_000L,
            kind==IncidentWindow.Kind.PROTOCOL);
        if(decision==IncidentWindow.Decision.IGNORE)return;
        String reason=switch(kind){
            case REACH->"超距攻击";case PLACING->"超距建造";case FLIGHT->"无权限飞行";
            case MOTION->"异常位移（需人工核实）";case PROTOCOL->"无效面板请求";
        };
        recent=reason;until=live.now+600;
        live.policy.record(live.now,p.getUUID(),reason+" "+decision);
        if(decision==IncidentWindow.Decision.RECORD)return;
        if(decision==IncidentWindow.Decision.WARN){Platform.tell(p,"公平游戏提醒 · "+reason+"，请检查操作或客户端");return;}
        for(var op:p.level().getServer().getPlayerList().getPlayers())
            if(Routes.permitted(op.createCommandSourceStack(),"audit"))
                Platform.tell(op,"公平提醒 · "+p.getGameProfile().name()+" · "+reason);
        if(decision==IncidentWindow.Decision.DISCONNECT)
            p.connection.disconnect(Component.literal("持续收到无效面板请求，请检查客户端版本后重连"));
    }
    private Room tracked;
    private double x,y,z;
    private long at;
    void movement(ServerPlayer p,Platform live,Room r){
        if(r==null||maintenance||!r.liveMatch()||r.contest!=null||r.matchLevel!=p.level()||p.isSpectator()
            ||p.getAbilities().mayfly||p.isCreative()||p.isPassenger()||p.isFallFlying()||!r.game.alive(p.getUUID())){
            tracked=null;return;
        }
        if(p.getAbilities().flying){
            p.getAbilities().flying=false;p.onUpdateAbilities();incident(p,live,IncidentWindow.Kind.FLIGHT);
        }
        // Observe only. Teleports and ability impulses never cause movement penalties.
        if(tracked==r&&at+2==live.now&&p.distanceToSqr(x,y,z)>144&&p.getDeltaMovement().lengthSqr()<4)
            incident(p,live,IncidentWindow.Kind.MOTION);
        tracked=r;at=live.now;x=p.getX();y=p.getY();z=p.getZ();
    }
    private long flags;
    private String recent,conflicts="";
    private long until;
    String summary(long now){
        if(maintenance)return "维护中";
        if(now<until)return "待核实 · "+recent;
        return flags==0?"暂无信号":"模组 · "+conflicts;
    }
    void report(ServerPlayer p,long bits,Platform live){
        long fresh=bits&FairPlay.VALID&~flags;
        if(fresh==0)return;
        flags|=fresh;
        conflicts=FairPlay.categories(flags);
        StringJoiner names=new StringJoiner("、");
        for(long left=fresh;left!=0;left&=left-1){
            String id=FairPlay.IDS.get(Long.numberOfTrailingZeros(left));
            if(live.policy.action("*",id)!=PlayPolicy.Action.ALLOW)names.add(id);
        }
        if(names.length()>0&&!maintenance){
            Platform.tell(p,FairPlay.warning(names.toString()));
            live.policy.record(live.now,p.getUUID(),"模组提示 "+names);
        }
    }
    String denied(PlayPolicy policy,String game){return policy.denied(game,flags,maintenance);}
    private Object connection,level;
    private long next;
    private boolean sent;
    void refresh(ServerPlayer p,long tick,Platform live){
        if(p.hasDisconnected())return;
        boolean join=p.connection!=connection;
        if(join||level!=p.level()){
            connection=p.connection;
            level=p.level();
            sent=false;
            next=tick;
            if(join){
                String message="§6公平游戏 §7· 禁用地图、雷达、自由视角、投影打印和实体描边";
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSystemChatPacket(
                    Component.literal(message+FairPlay.XAERO),false));
            }
        }
        if(maintenance||tick<next)return;
        next=tick+40;
        var channels=ServerPlayNetworking.getSendable(p);
        for(var id:channels){
            String ns=id.getNamespace();
            if(FairPlay.blockedChannel(ns)){
                report(p,FairPlay.mask(ns::equals),live);
            }
        }
        if(bridge&&channels.contains(Settings.TYPE.id())){
            if(!sent)ServerPlayNetworking.send(p,new Settings());
            sent=true;
        }else sent=false;
    }
}
