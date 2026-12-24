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
    record Gate(String game,String kind,int x,int y,int z,float yaw,int slot,String alias){
        Gate(String game,String kind,int x,int y,int z,float yaw,int slot){this(game,kind,x,y,z,yaw,slot,"-");}
        Gate(String game,String kind,int x,int y,int z,float yaw){this(game,kind,x,y,z,yaw,0);}
        Gate{
            Social.require(slot>=0&&slot<=4&&alias.matches("[\\p{L}\\p{N}_·-]{1,20}"),"房号 0–4，名称限 1–20 字，- 恢复默认");
            Social.require(game.matches("[a-z0-9_-]{1,40}")&&Set.of("npc","villager","snow","item","block","rank","board","cat","fox","rabbit","chicken").contains(kind)
                &&Float.isFinite(yaw)&&Math.abs((long)x)<30000000&&Math.abs((long)z)<30000000&&y>=-64&&y<320,"入口配置无效");
        }
        boolean direct(){return !kind.equals("item")&&!kind.equals("rank")&&!kind.equals("block")&&!kind.equals("board");}
        BlockPos pos(){return new BlockPos(x,y,z);}
        Vec3 at(){return new Vec3(x+.5,y+(kind.equals("block")?1:0),z+.5);}
        String line(){return game+" "+kind+" "+x+" "+y+" "+z+" "+yaw+(slot==0&&alias.equals("-")?"":" "+slot+" "+alias);}
        static Gate parse(String line){
            var a=line.split(" ");
            Social.require(a.length==6||a.length==8,"入口记录不完整");
            return new Gate(a[0],a[1],Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Float.parseFloat(a[5]),a.length==8?Integer.parseInt(a[6]):0,a.length==8?a[7]:"-");
        }
    }
    private final Path path;
    private final NpcSettings settings;
    private final Map<String,Gate> gates=new LinkedHashMap<>();
    private final Map<String,Projection> models=new HashMap<>();
    private final Map<UUID,ServerLevel> nearby=new HashMap<>();
    private boolean invalid;
    private Runnable undo;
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
    String panel(Platform app,Platform.Session session,List<Api.Field> rows,List<Api.Button> buttons){
        record Tile(String name,String info,String cmd,String icon){}
        var tiles=new ArrayList<Tile>();
        var id=session.editingGate;
        if(id.isEmpty()){
            var packs=List.copyOf(app.catalog.values());
            int page=session.gatePage=Math.clamp(session.gatePage,0,Math.max(0,(packs.size()-1)/12));
            for(var pack:packs.subList(page*12,Math.min(packs.size(),page*12+12))){
                var g=gates.get(pack.id());
                tiles.add(new Tile(pack.name(),g==null?"未设置 · 点击编辑":g.kind+" · "+g.x+" "+g.y+" "+g.z,"select "+pack.id(),pack.icon()));
            }
            if(page>0)tiles.add(new Tile("上一页","游戏入口","page "+(page-1),"arrow"));
            if((page+1)*12<packs.size())tiles.add(new Tile("下一页","游戏入口","page "+(page+1),"arrow"));
            tiles.add(new Tile("节日与时间","切换主题、预演、特效","select *","clock"));
            tiles.add(new Tile("放置胜场榜","当前位置 · 移动已有榜单","top rank","gold_ingot"));
            tiles.add(new Tile("撤销入口修改","仅上一步","undo","barrier"));
        }else{
            tiles.add(new Tile("返回","入口管理","select","compass"));
            if(id.equals("*")){
                for(String choice:List.of("theme auto","theme christmas","theme newyear","theme off","time 6000","time 18000","time real","time cycle",
                    "effects 0","effects 1","effects 2","preview christmas","preview newyear","reload")){
                    String[] pair=choice.split(" ");
                    String label=switch(pair[0]){case "theme"->"主题";case "time"->"时间";case "preview"->"仅本人预演";case "effects"->"特效强度";default->"重载配置";};
                    String value=pair.length==1?"":switch(pair[1]){case "auto"->"自动";case "christmas"->"圣诞";case "newyear"->"元旦";case "off"->"关闭";case "real"->"现实时间";case "cycle"->"昼夜循环";case "6000"->"正午";case "18000"->"午夜";default->pair[1];};
                    tiles.add(new Tile(label+" "+value,choice.startsWith("preview")?"10 秒后庆典":"应用到主城","festival "+choice,"clock"));
                }
            }else{
                for(String kind:List.of("npc","villager","snow","cat","fox","rabbit","chicken","item","block","board","remove")){
                    String label=switch(kind){case "npc"->"人形";case "villager"->"村民";case "snow"->"雪人";case "cat"->"猫";case "fox"->"狐狸";case "rabbit"->"兔";case "chicken"->"鸡";case "item"->"物品";case "block"->"绑定方块";case "board"->"文字牌";default->"移除入口";};
                    tiles.add(new Tile(label,kind.equals("block")?"使用准星指向的方块":kind.equals("remove")?"可撤销":"在脚下放置或移动",id+" "+kind,kind.equals("remove")?"barrier":"armor_stand"));
                }
                for(int slot=0;slot<=4;slot++)tiles.add(new Tile(slot==0?"游戏详情":slot+" 号房","设置右键目标",id+" slot "+slot,"oak_door"));
                tiles.add(new Tile("撤销","上一步入口修改","undo","arrow"));
            }
        }
        for(var t:tiles){
            String key="ui gate "+t.cmd,icon=t.icon.contains(":")?t.icon:"minecraft:"+t.icon;
            rows.add(new Api.Field("do:"+key,t.name,t.info,icon));
            buttons.add(new Api.Button(t.name,key,icon));
        }
        return id.isEmpty()?"主城入口管理":id.equals("*")?"主城节日与时间":"编辑入口 · "+id;
    }
    String configure(Platform app,ServerPlayer p,String[] args){
        if(args.length>=2&&args[1].equals("festival")){
            if(args.length>=3&&args[2].equals("preview"))Social.require(p!=null&&app.inHub(p),"请先回主城");
            return app.festival.configure(p,args);
        }
        Social.require(!invalid,"请检查入口配置");
        if(args.length==2&&args[1].equals("undo")){
            Social.require(undo!=null,"没有可撤销的入口修改");undo.run();undo=null;clear();return "已撤销上次入口修改";
        }
        if(args.length==4&&Set.of("name","slot","yaw").contains(args[2])){
            var g=gates.get(args[1]);Social.require(g!=null&&!g.kind.equals("rank"),"请先放置游戏入口");
            var next=new Gate(g.game,g.kind,g.x,g.y,g.z,args[2].equals("yaw")?Float.parseFloat(args[3]):g.yaw,
                args[2].equals("slot")?Integer.parseInt(args[3]):g.slot,args[2].equals("name")?args[3]:g.alias);
            var copy=new LinkedHashMap<>(gates);copy.put(g.game,next);save(copy);return "已更新 "+next.line();
        }
        if(args.length==1)return "显示距离 "+settings.distance()+" 格 · 已设入口 "+gates.keySet();
        if(args[1].equals("distance")&&(args.length==2||args.length==3&&args[2].matches("-?[0-9]+"))){
            if(args.length==3){int old=settings.distance();settings.change(null,"distance",args[2]);undo=()->settings.change(null,"distance",""+old);clear();}
            return "入口显示距离 "+settings.distance()+" 格";
        }
        if(args.length==2||args.length==4){
            var gate=gates.get(args[1]);
            Social.require(gate!=null&&gate.kind.equals("npc"),"请先设置对应游戏的 npc 入口");
            if(args.length==4){
                var look=settings.look(gate.game);String field=args[2];
                settings.change(gate.game,field,args[3]);
                undo=()->settings.change(gate.game,field,switch(field){case "skin"->look.skin();case "pose"->look.pose();default->look.hand();});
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
            var prior=copy.get(id);
            var gate=new Gate(id,kind,pos.getX(),pos.getY(),pos.getZ(),p.getYRot(),prior==null?0:prior.slot,prior==null?"-":prior.alias);
            copy.put(id,gate);
            Social.require(copy.size()<=64&&copy.values().stream().filter(g->g.at().distanceToSqr(gate.at())<1).count()==1,"入口重叠或超过 64 个");
        }
        save(copy);return "已更新 "+id;
    }
    private void save(Map<String,Gate> copy){
        var before=new LinkedHashMap<>(gates);
        try{
            Files.createDirectories(path.getParent());
            var temp=path.resolveSibling("hub-entrances.tmp");
            Files.write(temp,copy.values().stream().map(Gate::line).toList());
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException ex){throw new IllegalStateException("入口保存失败，已保留原配置",ex);}
        clear();gates.clear();gates.putAll(copy);
        undo=()->save(before);
    }
    private static final class Projection {
        final Gate gate;
        final Display.TextDisplay label;
        final List<Entity> parts=new ArrayList<>();
        final Map<UUID,ServerPlayer> shown=new HashMap<>();
        String text="",detail="";
        final Map<UUID,String> labels=new HashMap<>();
        final Map<UUID,Byte> yaw=new HashMap<>();
        final HubSeason season=HubSeason.current();
        long checked=-1;
        final ItemStack held;
        final boolean wave;
        Projection(Gate g,ServerLevel world,NpcSettings settings,String icon){
            gate=g;
            var point=g.at();
            Entity model=switch(g.kind){
                case "npc"->EntityType.MANNEQUIN.create(world,EntitySpawnReason.COMMAND);
                case "cat"->EntityType.CAT.create(world,EntitySpawnReason.COMMAND);
                case "fox"->EntityType.FOX.create(world,EntitySpawnReason.COMMAND);
                case "chicken"->EntityType.CHICKEN.create(world,EntitySpawnReason.COMMAND);
                case "rabbit"->EntityType.RABBIT.create(world,EntitySpawnReason.COMMAND);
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
            labels.remove(id);yaw.remove(id);
            var p=shown.remove(id);
            if(p!=null&&!p.hasDisconnected())p.connection.send(new ClientboundRemoveEntitiesPacket(parts.stream().mapToInt(Entity::getId).toArray()));
        }
        void face(ServerPlayer p,double distance,long tick){
            if(!gate.direct()||parts.isEmpty())return;
            var model=parts.getFirst();
            float angle=gate.yaw;
            if(distance<=49){
                double heading=Math.toDegrees(Math.atan2(model.getX()-p.getX(),p.getZ()-model.getZ()));
                angle+=Math.clamp((float)Math.IEEEremainder(heading-angle,360),-65f,65f);
            }
            byte turn=(byte)Math.round(angle*256/360);
            var prior=yaw.put(p.getUUID(),turn);
            if(prior==null||prior!=turn)p.connection.send(new ClientboundRotateHeadPacket(model,turn));
            if(distance<=36&&tick%(wave?60:120)==0)
                p.connection.send(new ClientboundAnimatePacket(model,ClientboundAnimatePacket.SWING_MAIN_HAND));
        }
        void show(ServerPlayer p,String title){
            boolean joined=shown.put(p.getUUID(),p)!=p;
            if(!joined&&title.equals(labels.get(p.getUUID())))return;
            labels.put(p.getUUID(),title);
            label.setText(Component.literal(title));
            label.getEntityData().packDirty();
            if(!joined){
                var data=label.getEntityData().getNonDefaultValues();
                if(data!=null)p.connection.send(new ClientboundSetEntityDataPacket(label.getId(),data));
                return;
            }
            var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
            for(var m:parts){
                packets.add(new ClientboundAddEntityPacket(m.getId(),m.getUUID(),m.getX(),m.getY(),m.getZ(),0,m.getYRot(),m.getType(),0,Vec3.ZERO,m.getYRot()));
                var data=m.getEntityData().getNonDefaultValues();
                if(data!=null)packets.add(new ClientboundSetEntityDataPacket(m.getId(),data));
            }
            if(!held.isEmpty())packets.add(new ClientboundSetEquipmentPacket(parts.getFirst().getId(),
                List.of(com.mojang.datafixers.util.Pair.of(EquipmentSlot.MAINHAND,held))));
            if(gate.kind.equals("npc")&&season!=HubSeason.REGULAR)
                packets.add(new ClientboundSetEquipmentPacket(parts.getFirst().getId(),List.of(com.mojang.datafixers.util.Pair.of(
                    EquipmentSlot.OFFHAND,new ItemStack(season==HubSeason.NEW_YEAR?Items.LANTERN:Items.SPRUCE_SAPLING)))));
            p.connection.send(new ClientboundBundlePacket(packets));
        }
    }
    void clear(){
        for(var m:models.values())for(var id:List.copyOf(m.shown.keySet()))m.detach(id);
        models.clear();nearby.clear();
    }
    void detach(UUID id){if(nearby.remove(id)!=null)for(var m:models.values())m.detach(id);}
    private static String title(Platform app,Gate g){
        if(g.kind.equals("rank")){
            var board=new StringBuilder("§6大厅积分榜");
            for(var id:app.career.ranking().stream().limit(5).toList()){
                var stats=app.career.stats(id);
                board.append("\n§f").append(app.career.rank(id)).append(" · ").append(stats.name).append("  §e").append(stats.total.wins);
            }
            return board.toString();
        }
        int online=0,matches=0,waiting=0,need=Integer.MAX_VALUE;
        long next=Long.MAX_VALUE;
        for(int i=1;i<=4;i++){
            if(g.slot>0&&i!=g.slot)continue;
            var r=app.rooms.get(g.game+":"+i);
            if(r==null||r.restricted())continue;
            int count=r.members.size()-r.offline.size();
            online+=count+r.guests.size();
            if(r.game!=null||r.contest!=null)matches++;
            else if(count>0){
                waiting+=count;
                need=Math.min(need,Math.max(0,r.minimum()-count));
                if(r.countdown>app.now)next=Math.min(next,Math.ceilDiv(r.countdown-app.now,20));
            }
        }
        var pack=app.catalog.get(g.game);
        String tip=next<Long.MAX_VALUE?"倒计时 "+next+" 秒":waiting==0?"等你加入":need==0?"等待准备":"还差 "+need+" 人";
        return (g.alias.equals("-")?pack.name():g.alias)+(g.slot>0?" · "+g.slot+" 号房":"")+"\n§f在线 "+online+" 人 · "+matches+" 间比赛中"
            +"\n§a等候 "+waiting+" 人 · "+tip;
    }
    private HubSeason lastSeason;
    void tick(Platform app,ServerPlayer p,long now){
        if(lastSeason!=HubSeason.current()){clear();lastSeason=HubSeason.current();}
        String hall=app.arenas.hall(p.getUUID());
        boolean city=app.arenas.hub.contains(p.level());
        var layout=app.arenas.layout(hall);
        var previous=nearby.get(p.getUUID());
        if(previous!=null&&previous!=p.level())detach(p.getUUID());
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
                nearby.put(p.getUUID(),p.level());
                projection.face(p,pos.distToCenterSqr(p.getX(),p.getY(),p.getZ()),now);
                if(projection.checked==now){projection.show(p,projection.text);continue;}
                projection.checked=now;
                var r=app.rooms.get(key);
                String title=i==0?"§6"+pack.name()+" · 胜场榜\n"+app.career.hallBoard(hall):
                    "§b"+i+" 号房  §f"+(r==null?0:r.members.size())+"/"+(r==null?pack.max():r.maximum())+
                    "\n"+(r!=null&&r.restricted()?"§6私人房间":r!=null&&r.watchable()?"§e比赛中":"§a右键加入");
                projection.text=title;projection.show(p,title);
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
            if(model.checked!=now){
                model.checked=now;
                String prefix=switch(HubSeason.current()){case NEW_YEAR->"§6✦ ";case CHRISTMAS->"§b❄ ";default->"§b";};
                model.text=prefix+title(app,g);
                model.detail=g.kind.equals("rank")?model.text:model.text+"\n§7"+Pages.goal(app.catalog.get(g.game))+"\n§e右键"+(g.slot==0?"查看详情":"加入房间");
            }
            nearby.put(p.getUUID(),p.level());
            model.show(p,distance<=36?model.detail:model.text);
            model.face(p,distance,now);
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
