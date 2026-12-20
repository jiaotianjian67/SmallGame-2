package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.mixin.InteractionSize;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Hub projections never spawn or save world entities. Server thread only. */
final class HubGates {
    record Gate(String game,String kind,int x,int y,int z,float yaw,int slot){
        Gate(String game,String kind,int x,int y,int z,float yaw){this(game,kind,x,y,z,yaw,0);}
        Gate{
            Social.require(game.matches("[a-z0-9_-]{1,40}")&&Set.of("npc","villager","snow","item","block","rank").contains(kind)
                &&Float.isFinite(yaw)&&Math.abs((long)x)<30000000&&Math.abs((long)z)<30000000&&y>=-64&&y<320,"入口配置无效");
        }
        boolean direct(){return kind.equals("npc")||kind.equals("villager")||kind.equals("snow");}
        BlockPos pos(){return new BlockPos(x,y,z);}
        Vec3 at(){return new Vec3(x+.5,y+(kind.equals("block")?1:0),z+.5);}
        String line(){return game+" "+kind+" "+x+" "+y+" "+z+" "+yaw;}
        static Gate parse(String line){
            var a=line.split(" ");
            Social.require(a.length==6,"入口记录不完整");
            return new Gate(a[0],a[1],Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Float.parseFloat(a[5]));
        }
    }
    private final Path path;
    private final NpcSettings settings;
    private final Map<String,Gate> gates=new LinkedHashMap<>();
    private final Map<String,Projection> models=new HashMap<>();
    private final Set<UUID> nearby=new HashSet<>();
    private boolean invalid;
    HubGates(Path root){
        settings=new NpcSettings(root);
        path=root.resolve("hub-entrances.txt");
        if(!Files.exists(path))return;
        try{
            for(String line:Files.readAllLines(path)){
                var g=Gate.parse(line);
                Social.require(gates.size()<64&&gates.putIfAbsent(g.game,g)==null,"入口重复或过多");
            }
        }catch(IOException|RuntimeException problem){
            invalid=true;gates.clear();
            SmallGame.LOG.error("大厅入口配置异常，保留原文件，暂停入口展示");
        }
    }
    String configure(Platform app,ServerPlayer p,String[] args){
        Social.require(!invalid,"请检查入口配置");
        if(args.length==1)return "显示距离 "+settings.distance()+" 格 · 已设入口 "+gates.keySet();
        if(args[1].equals("distance")&&(args.length==2||args.length==3&&args[2].matches("-?[0-9]+"))){
            if(args.length==3){settings.change(null,"distance",args[2]);clear();}
            return "入口显示距离 "+settings.distance()+" 格";
        }
        if(args.length==2||args.length==4){
            var gate=gates.get(args[1]);
            Social.require(gate!=null&&gate.kind.equals("npc"),"请先设置对应游戏的 npc 入口");
            if(args.length==4){
                settings.change(gate.game,args[2],args[3]);
                var old=models.remove(gate.game);
                if(old!=null)for(var viewer:List.copyOf(old.shown.keySet()))old.detach(viewer);
            }
            return gate.game+" · 皮肤 姿势 手持 · "+settings.look(gate.game).line();
        }
        Social.require(p!=null&&app.arenas.hub.contains(p.level()),"请在雪城操作");
        Social.require(args.length==3,"使用 /sg gate 游戏ID npc|villager|snow|item|block|remove，积分榜用 /sg gate top rank");
        String id=args[1],kind=args[2];
        var copy=new LinkedHashMap<>(gates);
        if(kind.equals("remove"))Social.require(copy.remove(id)!=null,"入口不存在");
        else{
            Social.require(kind.equals("rank")?id.equals("top"):app.catalog.containsKey(id),"未找到对应游戏或榜单");
            BlockPos pos=p.blockPosition();
            if(kind.equals("block")){
                var hit=p.pick(5,1,false);
                Social.require(hit.getType()==HitResult.Type.BLOCK,"请瞄准要绑定的方块");
                pos=((BlockHitResult)hit).getBlockPos();
            }
            var gate=new Gate(id,kind,pos.getX(),pos.getY(),pos.getZ(),p.getYRot());
            copy.put(id,gate);
            Social.require(copy.size()<=64&&copy.values().stream().filter(g->g.at().distanceToSqr(gate.at())<1).count()==1,"入口重叠或超过 64 个");
        }
        try{
            Files.createDirectories(path.getParent());
            var temp=path.resolveSibling("hub-entrances.tmp");
            Files.write(temp,copy.values().stream().map(Gate::line).toList());
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException ex){throw new IllegalStateException("入口保存失败，已保留原配置",ex);}
        clear();gates.clear();gates.putAll(copy);
        return "已更新 "+id;
    }
    private static final class Projection {
        final Gate gate;
        final Display.TextDisplay label;
        final List<Entity> parts=new ArrayList<>();
        final Map<UUID,ServerPlayer> shown=new HashMap<>();
        String text="";
        long checked=-1;
        final ItemStack held;
        final boolean wave;
        Projection(Gate g,ServerLevel world,NpcSettings settings,String icon){
            gate=g;
            var point=g.at();
            Entity model=switch(g.kind){
                case "npc"->EntityType.MANNEQUIN.create(world,EntitySpawnReason.COMMAND);
                case "villager"->EntityType.VILLAGER.create(world,EntitySpawnReason.COMMAND);
                case "snow"->EntityType.SNOW_GOLEM.create(world,EntitySpawnReason.COMMAND);
                case "item"->{
                    var item=Objects.requireNonNull(EntityType.ITEM_DISPLAY.create(world,EntitySpawnReason.COMMAND));
                    item.setItemStack(new ItemStack(Items.NETHER_STAR));
                    item.setBillboardConstraints(Display.BillboardConstraints.CENTER);
                    yield item;
                }
                default->null;
            };
            var look=settings.look(g.game);
            held=g.kind.equals("npc")&&look.hand().equals("auto")?Vanilla.icon(icon):ItemStack.EMPTY;
            wave=g.kind.equals("npc")&&look.pose().equals("wave");
            if(model instanceof net.minecraft.world.entity.decoration.Mannequin npc){
                if(!look.skin().equals("-")){
                    var head=new ItemStack(Items.PLAYER_HEAD);
                    head.set(net.minecraft.core.component.DataComponents.PROFILE,look.profile());
                    npc.applyComponentsFromItemStack(head);
                }
                npc.setPose(look.stance());
            }
            if(model!=null){
                model.snapTo(point.x,point.y+(g.kind.equals("item")?1:0),point.z,g.yaw,0);
                model.setNoGravity(true);parts.add(model);
                var box=Objects.requireNonNull(EntityType.INTERACTION.create(world,EntitySpawnReason.COMMAND));
                ((InteractionSize)(Object)box).smallgameWidth(1);
                ((InteractionSize)(Object)box).smallgameHeight(2);
                box.setPos(point);parts.add(box);
            }
            label=Objects.requireNonNull(EntityType.TEXT_DISPLAY.create(world,EntitySpawnReason.COMMAND));
            label.setBillboardConstraints(Display.BillboardConstraints.CENTER);
            label.setViewRange(Math.max(1f,settings.distance()/64f));
            label.setPos(point.add(0,model==null?(g.kind.equals("rank")?1.65:.6):2.15,0));parts.add(label);
        }
        void detach(UUID id){
            var p=shown.remove(id);
            if(p!=null&&!p.hasDisconnected())p.connection.send(new ClientboundRemoveEntitiesPacket(parts.stream().mapToInt(Entity::getId).toArray()));
        }
        void show(ServerPlayer p,String title){
            if(!text.equals(title)){
                text=title;label.setText(Component.literal(title));
                var change=new ClientboundSetEntityDataPacket(label.getId(),Objects.requireNonNull(label.getEntityData().getNonDefaultValues()));
                for(var viewer:shown.values())if(!viewer.hasDisconnected()&&viewer.level()==p.level())viewer.connection.send(change);
            }
            if(shown.put(p.getUUID(),p)==p)return;
            var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
            for(var m:parts){
                packets.add(new ClientboundAddEntityPacket(m.getId(),m.getUUID(),m.getX(),m.getY(),m.getZ(),0,m.getYRot(),m.getType(),0,Vec3.ZERO,m.getYRot()));
                var data=m.getEntityData().getNonDefaultValues();
                if(data!=null)packets.add(new ClientboundSetEntityDataPacket(m.getId(),data));
            }
            if(!held.isEmpty())packets.add(new ClientboundSetEquipmentPacket(parts.getFirst().getId(),
                List.of(com.mojang.datafixers.util.Pair.of(EquipmentSlot.MAINHAND,held))));
            p.connection.send(new ClientboundBundlePacket(packets));
        }
    }
    void clear(){
        for(var m:models.values())for(var id:List.copyOf(m.shown.keySet()))m.detach(id);
        models.clear();nearby.clear();
    }
    void detach(UUID id){if(nearby.remove(id))for(var m:models.values())m.detach(id);}
    private static String title(Platform app,Gate g){
        if(g.kind.equals("rank")){
            var board=new StringBuilder("§6大厅积分榜");
            for(var id:app.career.ranking().stream().limit(5).toList()){
                var stats=app.career.stats(id);
                board.append("\n§f").append(app.career.rank(id)).append(" · ").append(stats.name).append("  §e").append(stats.total.wins);
            }
            return board.toString();
        }
        int online=0,matches=0;
        for(int i=1;i<=4;i++){
            var r=app.rooms.get(g.game+":"+i);
            if(r==null)continue;
            online+=r.members.size()-r.offline.size()+r.guests.size();
            if(r.game!=null)matches++;
        }
        return "§b"+app.catalog.get(g.game).name()+"\n§f在线 "+online+" 人 · "+matches+" 间比赛中\n§e"+(g.direct()?"右键进入大厅":"右键查看");
    }
    void tick(Platform app,ServerPlayer p,long now){
        String hall=app.arenas.hall(p.getUUID());
        boolean city=app.arenas.hub.contains(p.level());
        var layout=app.arenas.layout(hall);
        if(nearby.contains(p.getUUID())&&models.values().stream().anyMatch(m->
                m.shown.containsKey(p.getUUID())&&m.label.level()!=p.level()))detach(p.getUUID());
        if(!city&&layout!=null&&app.catalog.containsKey(hall)&&app.arenas.matches(hall,p.level().dimension().identifier().toString())
                &&!p.isChangingDimension()&&p.connection.hasClientLoaded()){
            if(now%10!=0)return;
            for(int i=0;i<=4;i++){
                String key=hall+":"+i;
                var pos=(i==0?layout.board():layout.pads().get(i-1)).above();
                var projection=models.get(key);
                if(pos.distToCenterSqr(p.position().x,p.position().y,p.position().z)>settings.distance()*settings.distance()){
                    if(projection!=null)projection.detach(p.getUUID());
                    continue;
                }
                var pack=app.catalog.get(hall);
                if(projection==null){
                    Gate gate=new Gate(hall,i==0?"rank":"npc",pos.getX(),pos.getY(),pos.getZ(),HallLayout.face(pos,layout.spawn()),i);
                    projection=new Projection(gate,p.level(),settings,pack.icon());
                    models.put(key,projection);
                }
                var r=app.rooms.get(key);
                String title=i==0?"§6"+pack.name()+" · 胜场榜\n"+app.career.hallBoard(hall):
                    "§b"+i+" 号房  §f"+(r==null?0:r.members.size())+"/"+(r==null?pack.max():r.maximum())+
                    "\n"+(r!=null&&r.restricted()?"§6私人房间":r!=null&&r.liveMatch()?"§e比赛中":"§a右键加入");
                nearby.add(p.getUUID());
                projection.show(p,title);
            }
            return;
        }
        if(!city||p.isChangingDimension()||!p.connection.hasClientLoaded()){
            detach(p.getUUID());return;
        }
        if(now%10!=0)return;
        for(var g:gates.values()){
            if(!g.kind.equals("rank")&&!app.catalog.containsKey(g.game))continue;
            double distance=g.at().distanceToSqr(p.position());
            if(distance>settings.distance()*settings.distance()){
                var old=models.get(g.game);if(old!=null)old.detach(p.getUUID());
                continue;
            }
            var model=models.computeIfAbsent(g.game,k->new Projection(g,p.level(),settings,g.direct()?app.catalog.get(g.game).icon():null));
            String title=model.checked==now?model.text:title(app,g);
            nearby.add(p.getUUID());model.checked=now;model.show(p,title);
            if(model.wave&&distance<=24*24&&now%60==0)
                p.connection.send(new ClientboundAnimatePacket(model.parts.getFirst(),ClientboundAnimatePacket.SWING_MAIN_HAND));
        }
    }
    Gate click(ServerPlayer p,int entity,BlockPos block){
        for(var model:models.values()){
            var g=model.gate;
            if(model.shown.get(p.getUUID())!=p||g.kind.equals("rank")||model.label.level()!=p.level())continue;
            if(block!=null){
                if(!g.kind.equals("block")||!g.pos().equals(block))continue;
                var hit=p.pick(4.5,1,false);
                if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK&&b.getBlockPos().equals(block))return g;
            }else if(model.parts.stream().anyMatch(e->e.getId()==entity)){
                var eye=p.getEyePosition();var end=eye.add(p.getLookAngle().scale(4.5));
                var box=new AABB(g.pos()).expandTowards(0,1,0);
                var hit=box.clip(eye,end);
                if(hit.isPresent()&&p.level().clip(new ClipContext(eye,hit.get(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS)return g;
            }
        }
        return null;
    }
}
