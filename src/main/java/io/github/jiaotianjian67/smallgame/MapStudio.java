package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** One bounded writing job per server. Menu and marker packets go only to the editor. */
final class MapStudio {
    private final Path root;
    private final Executor executor;
    private final Arenas arenas;
    private final Scenes scenes;
    private UUID owner;
    private Api.Pack pack;
    private MapDraft draft;
    private Scenes.Model model;
    private ServerLevel level,home;
    private Vec3 back;
    private BlockPos zero,landing;
    private int dimension,plot,checked=-1,clock,lastUse=-10;
    private boolean entered,flushed;
    void checkpoint(){if(busy()&&phase==Phase.SAVE)flushed=true;}
    private MapLibrary.Copy verified;
    private CompletableFuture<Result> task;
    private StudioPlot writer,preview,cleanup;
    private final StudioDrafts drafts;
    private final Path journal;
    private CompletableFuture<SceneStore> recovery;
    private CompletableFuture<Void> saving=CompletableFuture.completedFuture(null);
    private String fingerprint;
    private boolean resumed,replaying;
    private String saveState(){
        return saving.isCompletedExceptionally()?"保存失败，请重试":saving.isDone()?"已自动保存":"保存中";
    }
    private void save(){
        if(preview==null)return;
        var copy=draft.snapshot(pack.id(),dimension,plot,fingerprint);
        UUID who=owner;String id=draft.id;
        saving=CompletableFuture.runAsync(()->{
            try{drafts.save(who,id,copy);}
            catch(Exception e){SmallGame.LOG.error("地图草稿保存失败",e);throw new CompletionException(e);}
        },executor);
    }
    private void ready(){
        check(saving.isDone(),"正在保存草稿，请稍后重试");
        check(cleanup==null&&recovery==null,"编辑区正在清理，请稍候");
    }
    private String status="空闲";
    private String text;
    private enum Phase { PREVIEW, CHECK, BUILD, SAVE, PUBLISH }
    private Phase phase;
    private record Result(int plot,SceneBlocks blocks,MapLibrary.Copy map,BlockPos landing,String digest){
        Result(int plot,SceneBlocks blocks,MapLibrary.Copy map,BlockPos landing){this(plot,blocks,map,landing,null);}
    }
    MapStudio(Path root,Executor executor,Arenas arenas,Scenes scenes){
        this.root=root;this.executor=executor;this.arenas=arenas;this.scenes=scenes;
        drafts=new StudioDrafts(root);journal=root.resolve("studio-cleanup.scene");
        recovery=CompletableFuture.supplyAsync(()->{
            try{return Files.notExists(journal,LinkOption.NOFOLLOW_LINKS)?null:SceneStore.load("preview",journal);}
            catch(Exception e){throw new CompletionException(e);}
        },executor);
    }
    boolean busy(){return owner!=null;}
    boolean editing(ServerPlayer p){return entered&&p!=null&&p.getUUID().equals(owner)&&p.level()==level;}
    private static final String[] labels={"木斧 · 选择两角","指南针 · 管理与传送","绿色 · 出生点","金锭 · 资源点","紫色 · 观战点","红色 · 禁区两角","铁门 · 设施和目标","末影之眼 · 点位开关","书 · 配置菜单"};
    static ItemStack tool(int slot){
        var stack=new ItemStack(switch(slot){
            case 0->Items.WOODEN_AXE;case 1->Items.COMPASS;case 2->Items.GREEN_DYE;case 3->Items.GOLD_INGOT;
            case 4->Items.PURPLE_DYE;case 5->Items.RED_DYE;case 6->Items.IRON_DOOR;case 7->Items.ENDER_EYE;default->Items.BOOK;
        });
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal("§b"+labels[slot]));
        return stack;
    }
    private static void tell(ServerPlayer p,String msg){if(p!=null)p.sendSystemMessage(Component.literal("§b地图 §f"+msg));}
    private static Component link(String title,String action,boolean edit){
        String cmd="/sg map "+action;
        return Component.literal("§b["+title+"] ").withStyle(s->s.withClickEvent(edit?
            new ClickEvent.SuggestCommand(cmd):new ClickEvent.RunCommand(cmd)));
    }
    private long points(String kind){
        return draft.data.stringPropertyNames().stream().filter(k->k.startsWith(kind+".")).count();
    }
    Api.View view(ServerPlayer p){
        if(!Routes.admin(p.createCommandSourceStack())||!Wire.enhanced(p))return null;
        var fields=new ArrayList<Api.Field>();
        var buttons=new ArrayList<Api.Button>();
        if(p.getUUID().equals(owner)){
            fields.add(new Api.Field("title","地图",draft.data.getProperty("title")+" · "+draft.id,"minecraft:map"));
            fields.add(new Api.Field("author","作者与人数",draft.data.getProperty("author")+" · "+draft.data.getProperty("min")+"–"+draft.data.getProperty("max")+" 人","minecraft:player_head"));
            fields.add(new Api.Field("state","进度",status+(writer==null?"":" "+writer.progress()),"minecraft:clock"));
            fields.add(new Api.Field("save","草稿",preview==null?"准备中":saveState(),"minecraft:book"));
            fields.add(new Api.Field("points","点位","出生 "+points("spawn")+" · 资源 "+points("pickup")+" · 观战 "+points("spectator"),"minecraft:gold_ingot"));
            fields.add(new Api.Field("area","区域",(draft.data.containsKey("bounds")?"已框选":"全图")+" · 禁区 "+points("exclude")+" · 设施 "+points("facility")+(draft.pending()?" · 待选第二点":""),"minecraft:wooden_axe"));
            buttons.add(new Api.Button("传送到地图","map go","minecraft:compass"));
            buttons.add(new Api.Button("撤销","map undo","minecraft:arrow"));
            buttons.add(new Api.Button(draft.visible?"隐藏点位":"显示点位","map markers","minecraft:ender_eye"));
            buttons.add(new Api.Button("配置与设施","map settings","minecraft:book"));
            buttons.add(new Api.Button("校验地图","map check","minecraft:emerald"));
            if(verified!=null&&checked==draft.revision&&!draft.pending()&&writer==null&&task==null)
                buttons.add(new Api.Button("预建并启用","map enable","minecraft:beacon"));
            buttons.add(new Api.Button("保存退出","map exit","minecraft:oak_door"));
        }else{
            fields.add(new Api.Field("state","编辑区",busy()?"使用中":status,"minecraft:clock"));
            fields.add(new Api.Field("models","投影",scenes.models().size()+" 个 · 点击导入查看可用投影","minecraft:map"));
            buttons.add(new Api.Button("导入投影","map list","minecraft:compass"));
            try{
                var ids=drafts.list(p.getUUID());
                fields.add(new Api.Field("drafts","我的草稿",ids.size()+" 份 · 点击继续编辑","minecraft:book"));
                for(String id:ids.stream().limit(24).toList())buttons.add(new Api.Button("继续 · "+id,"map resume "+id,"minecraft:filled_map"));
                if(ids.size()>24)buttons.add(new Api.Button("全部草稿","map drafts","minecraft:book"));
            }catch(Exception e){fields.add(new Api.Field("error","读取失败","请检查草稿目录","minecraft:barrier"));}
        }
        return new Api.View("","studio","地图工坊",fields,buttons,0,0,0);
    }
    private void menu(ServerPlayer p){
        if(Wire.enhanced(p)){SmallGame.live.open(p,"studio");return;}
        chatMenu(p);
    }
    private void chatMenu(ServerPlayer p){
        var row=Component.literal("§6地图工具  ").append(link("投影列表","list",false)).append(link("导入","new ",true)).append(link("我的草稿","drafts",false));
        if(p.getUUID().equals(owner)){
            tell(p,"投影原点 "+(zero==null?"准备中":zero.toShortString())+" · /sg map go X Y Z 可按投影局部地板坐标传送");
            row.append(link("传送","go",false)).append(link("撤销","undo",false)).append(link("退出","exit",false));
            tell(p,draft.id+" · "+saveState()+" · "+status+(writer==null?"":" "+writer.progress()));
            var fields=Component.literal("");
            for(var key:List.of("title","author","description","min","max"))
                fields.append(link(switch(key){case "title"->"名称";case "author"->"作者";case "description"->"介绍";case "min"->"最少人数";default->"最多人数";},"set "+key+" "+draft.data.getProperty(key),true));
            p.sendSystemMessage(fields);
            p.sendSystemMessage(Component.literal("").append(link("密道","device passage",false)).append(link("电梯","device lift",false))
                .append(link("饮料机","device drink",false)).append(link("校验","check",false)).append(link("保存并启用","enable",false)));
        }
        p.sendSystemMessage(row);
    }
    String command(ServerPlayer p,String input){
        try{
            String[] a=input.trim().split("\\s+",5);
            String op=a.length==1?"menu":a[1];
            if(op.equals("list")){
                var names=new StringJoiner("、");
                scenes.models().forEach((k,v)->names.add(k+(v.model()==null?"（"+v.error()+"）":"")));
                if(p!=null){
                    for(var target:SmallGame.live.catalog.values())if(target.mapped())
                        p.sendSystemMessage(link("导入到"+target.name(),"new "+target.id()+" ",true));
                }
                return "投影 "+names+"\n已加载 "+scenes.maps.copies().keySet()+"\n待处理 "+scenes.maps.errors()+"\n"+scenes.readiness()+"\n"+status+(writer==null?"":" "+writer.progress());
            }
            check(p!=null&&Routes.admin(p.createCommandSourceStack()),"需要游戏内管理员");
            if(op.equals("menu")){menu(p);return "导入用 /sg map new 游戏ID 地图ID 投影名（不带扩展名）";}
            if(op.equals("settings")){chatMenu(p);return "点击字段填写配置";}
            if(op.equals("drafts")){
                check(saving.isDone(),"正在自动保存");
                var ids=drafts.list(p.getUUID());
                for(String id:ids)p.sendSystemMessage(link("继续 "+id,"resume "+id,false));
                return "我的草稿 · "+ids.size();
            }
            if(op.equals("resume")){
                check(a.length==3,"用法 /sg map resume 地图ID");ready();
                var saved=drafts.load(p.getUUID(),a[2]);
                start(p,saved.getProperty("@game"),a[2],saved.getProperty("template"),saved);
                return status;
            }
            if(op.equals("new")){
                check(a.length==5,"用法 /sg map new 游戏ID 地图ID 投影名");
                start(p,a[2],a[3],a[4],null);return status;
            }
            check(p.getUUID().equals(owner),"请先导入地图");
            if(op.equals("exit")){
                check(phase!=Phase.PUBLISH||task==null,"正在发布，请稍候");
                if(saving.isCompletedExceptionally()){save();return "正在重试保存，请确认成功后退出";}
                check(saving.isDone(),"正在自动保存，请稍后退出");
                end(p);return "已退出编辑区";
            }
            check(task==null&&writer==null&&phase!=Phase.SAVE,status);
            if(op.equals("go")){
                check(a.length==2||a.length==5,"用法 /sg map go [投影局部X Y Z]");
                go(p,a.length==5?MapLibrary.pos(a,2):landing);
                return "已传送至编辑区，使用书查看配置";
            }
            if(op.equals("markers")){draft.visible=!draft.visible;save();return draft.visible?"已显示点位":"已隐藏点位";}
            if(op.equals("undo"))draft.undo();
            else if(op.equals("set")&&a.length>=4)draft.config(a[2],input.trim().split("\\s+",4)[3]);
            else if(op.equals("device")&&a.length==3){draft.device(a[2]);save();return "铁门工具 · "+draft.type;}
            else if(op.equals("check")||op.equals("enable")){
                check(scenes.models().get(draft.template)!=null&&scenes.models().get(draft.template).model()==model.model(),"投影已变化，请重新导入");
                check(SmallGame.live.catalog.get(pack.id())==pack,"游戏已刷新，请重新导入");
                check(!draft.pending(),"请先完成两角或设施目标选择");
                if(op.equals("check")){
                    int min=Integer.parseInt(draft.data.getProperty("min")),max=Integer.parseInt(draft.data.getProperty("max"));
                    check(min>=pack.min()&&max<=pack.max()&&min<=max,"人数需在 "+pack.min()+"–"+pack.max()+" 内");
                    text=draft.text();var source=model.model();String id=draft.id,content=text;
                    phase=Phase.CHECK;status="后台校验中";checked=-1;
                    task=async(()->new Result(0,null,MapLibrary.compile(id,content,source),null));
                }else{
                    check(checked==draft.revision&&verified!=null,"请先校验当前草稿");
                    check(verified.prebuilt(),"请重新创建预建草稿");
                    var blocks=verified.wet();
                    phase=Phase.BUILD;status="正在准备四个房间";
                    task=async(()->new Result(0,Prebuilt.withDeck(blocks),null,null));
                }
                return status;
            }else {menu(p);return "请点击菜单操作";}
            save();return status="已修改，等待校验";
        }catch(Exception e){return "地图操作失败 · "+message(e);}
    }
    private CompletableFuture<Result> async(Callable<Result> call){
        return CompletableFuture.supplyAsync(()->{
            try{return call.call();}catch(Exception e){throw new CompletionException(e);}
        },executor);
    }
    private static String message(Throwable e){
        while(e instanceof CompletionException&&e.getCause()!=null)e=e.getCause();
        return Objects.toString(e.getMessage(),"请检查文件及配置");
    }
    private void start(ServerPlayer p,String game,String id,String template,Properties saved)throws IOException{
        ready();
        check(!busy()&&!scenes.locked(),"正在处理其他地图或场景");
        check(!SmallGame.live.seats.containsKey(p.getUUID())&&p.containerMenu==p.inventoryMenu&&!p.isSpectator(),"请先关闭容器、退出房间和旁观");
        var target=SmallGame.live.catalog.get(game);
        check(target!=null&&target.mapped()&&arenas.available(game),"请选择已启用地图池的游戏");
        var item=scenes.models().get(template);
        check(item!=null&&item.model()!=null,"投影尚未就绪，请用 /sg map list 查看");
        var source=(SceneBlocks)item.model().blocks();
        var lo=source.bounds.low();var hi=source.bounds.high();
        var offset=new BlockPos(-Math.floorDiv(lo.getX()+hi.getX(),2),-Math.floorDiv(lo.getY()+hi.getY(),2)-18,-Math.floorDiv(lo.getZ()+hi.getZ(),2));
        boolean large=target.searchPool()||target.ruleHas("field");
        check(hi.getX()-lo.getX()<=768&&hi.getZ()-lo.getZ()<=768&&hi.getY()-lo.getY()<=344&&source.size()<=1800000,"投影超出编辑区限制");
        if(saved==null)check(Files.notExists(drafts.file(p.getUUID(),id),LinkOption.NOFOLLOW_LINKS),"已有同名草稿，请用 /sg map resume "+id);
        var buffer=new MapDraft(id,template,target.mapPool(),p.getGameProfile().name(),target.min(),target.max(),large,offset);
        if(target.searchPool()){buffer.data.remove("pickupFloor");buffer.data.setProperty("search","true");}
        level=arenas.level(game);dimension=arenas.binding(game);
        check(dimension>0,"游戏尚未绑定维度");
        if(saved!=null)buffer.restore(saved,dimension);
        resumed=saved!=null;draft=buffer;
        pack=target;model=item;owner=p.getUUID();home=p.level();back=p.position();checked=-1;
        phase=Phase.PREVIEW;status="正在准备独立编辑区";
        int binding=dimension;
        check(binding>0,"游戏尚未绑定维度");
        task=async(()->{
            check(Files.notExists(root.resolve("maps").resolve(id+".properties"),LinkOption.NOFOLLOW_LINKS),"地图 ID 已存在，请换名");
            BlockPos safe=null;
            for(int i=0;i<source.size();i++){
                var q=source.pos(i);
                if((safe==null||q.getY()>safe.getY())&&!source.containsKey(q.above())&&!source.containsKey(q.above(2))
                    &&source.state(i).isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,q))safe=q;
            }
            check(safe!=null,"缺少安全落脚点");
            String digest=StudioDrafts.digest(source);
            int index;
            if(saved!=null){
                check(digest.equals(saved.getProperty("@digest")),"投影内容已变化，请恢复原投影后继续");
                index=Integer.parseInt(saved.getProperty("@plot"));
                var lock=root.resolve("workshop").resolve(binding+"-"+index+".reserved");
                check(index>=64&&index<=1024&&Files.isRegularFile(lock,LinkOption.NOFOLLOW_LINKS)&&Files.readString(lock).equals(id),"草稿编辑区预留已失效");
            }else index=StudioPlot.reserve(root,binding,id);
            return new Result(index,source,null,safe,digest);
        });
    }
    private void go(ServerPlayer p,BlockPos floor){
        check(landing!=null&&zero!=null,"编辑区尚未就绪");
        check(!SmallGame.live.seats.containsKey(owner),"请先退出房间");
        check(model.model().blocks().containsKey(floor),"落脚点必须是本投影内的实心地板");
        var at=zero.offset(floor);
        check(Arenas.safe(level,at),"落脚点被占用");
        Arenas.teleport(p,level,at.getX()+.5,at.getY()+1,at.getZ()+.5,p.getYRot(),20);
        entered=true;
    }
    private void publish(){
        check(SmallGame.live.catalog.get(pack.id())==pack&&arenas.binding(pack.id())==dimension,"游戏或维度已变更");
        check(scenes.models().get(draft.template)!=null&&scenes.models().get(draft.template).model()==model.model(),"投影已改变，取消发布");
        var copy=verified;String game=pack.id(),id=draft.id,content=text;
        int dim=dimension,index=plot;
        phase=Phase.PUBLISH;status="正在保存地图";
        UUID who=owner;
        task=async(()->{StudioPlot.publish(root,game,id,dim,index,content,copy);
            try{Files.deleteIfExists(drafts.file(who,id));}catch(Exception e){SmallGame.LOG.warn("已发布，草稿清理失败",e);}
            return new Result(0,null,copy,null);});
    }
    void use(ServerPlayer p,BlockPos clicked){
        if(!editing(p)||!Routes.admin(p.createCommandSourceStack())||clock-lastUse<4)return;
        lastUse=clock;
        int slot=p.getInventory().getSelectedSlot();
        try{
            if(slot==1||slot==8){menu(p);return;}
            if(slot==7){draft.visible=!draft.visible;save();tell(p,draft.visible?"已显示点位":"已隐藏点位");return;}
            check(task==null&&writer==null&&phase!=Phase.SAVE,"正在处理，请稍候");
            var pos=p.blockPosition().below();
            if(slot==0||slot==5||slot==6){
                check(clicked!=null&&p.isWithinBlockInteractionRange(clicked,0),"请右键点击方块");pos=clicked;
            }
            var local=pos.subtract(zero);
            var bounds=((SceneBlocks)model.model().blocks()).bounds;
            check(new MapMarkers.Zone(MapMarkers.Area.PICKUP,bounds.low(),bounds.high()).contains(local),"位置不在原投影内");
            tell(p,draft.mark(slot,local));save();
            status="标点中，等待校验";
        }catch(Exception e){tell(p,message(e));}
    }
    private void markers(ServerPlayer p){
        int shown=0;
        for(var key:draft.data.stringPropertyNames()){
            if(!key.matches("bounds|(exclude|spawn|spectator|facility|pickup)[.].+"))continue;
            var v=draft.data.getProperty(key).split(" ");
            for(int i=0;i<v.length;i+=3){
                var at=zero.offset(MapLibrary.pos(v,i)).above();
                if(p.distanceToSqr(Vec3.atCenterOf(at))>1024)continue;
                var particle=key.startsWith("spawn")?net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER:
                    key.startsWith("pickup")?net.minecraft.core.particles.ParticleTypes.END_ROD:
                    net.minecraft.core.particles.ParticleTypes.WITCH;
                level.sendParticles(p,particle,false,false,at.getX()+.5,at.getY()+.25,at.getZ()+.5,3,.12,.18,.12,0);
                if(++shown>=64)return;
            }
        }
    }
    private void end(ServerPlayer p){
        boolean restore=editing(p)&&!p.hasDisconnected()&&!SmallGame.live.seats.containsKey(owner);
        if(preview!=null){
            cleanup=preview;preview=null;cleanup.clean();
        }
        entered=false;owner=null;writer=null;task=null;model=null;draft=null;verified=null;zero=null;landing=null;status=cleanup==null?"空闲":"正在清理编辑区";
        if(restore)Arenas.teleport(p,home,back.x,back.y,back.z,p.getYRot(),p.getXRot());
    }
    void stop(net.minecraft.server.MinecraftServer server){
        if(busy())end(server.getPlayerList().getPlayer(owner));
        try{
            saving.join();
        }catch(Exception e){SmallGame.LOG.error("停服时草稿未保存",e);}
        try{
            if(cleanup!=null&&!replaying)cleanup.persist(journal);
        }catch(Exception e){SmallGame.LOG.error("未能记录待清理编辑区",e);}
    }
    void disconnect(ServerPlayer p){
        if(p.getUUID().equals(owner)&&(phase!=Phase.PUBLISH||task==null))end(null);
    }
    private void sweep(net.minecraft.server.MinecraftServer server){
        if(recovery!=null){
            if(!recovery.isDone())return;
            var log=recovery.join();
            if(log!=null){
                check(log.source().equals("studio")&&log.dimension().matches("smallgame:arena_[0-9]+"),"无效编辑区记录");
                var world=server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.Identifier.parse(log.dimension())));
                check(world!=null,"编辑区维度不存在");
                cleanup=StudioPlot.recover(world,log);replaying=true;
            }
            recovery=null;
        }
        if(cleanup==null)return;
        if(cleanup.step(SmallGame.live.rooms.values().stream().anyMatch(r->r.game!=null&&!r.finished))){
            if(replaying){
                try{Files.deleteIfExists(journal);}catch(IOException e){throw new UncheckedIOException(e);}
                replaying=false;
            }
            cleanup=null;status="空闲";
        }else status="正在清理编辑区 "+cleanup.progress();
    }
    void tick(net.minecraft.server.MinecraftServer server){
        clock++;
        if(!busy()){
            if(!status.startsWith("清理失败"))try{sweep(server);}catch(Exception e){
                status="清理失败 · "+message(e);SmallGame.LOG.error(status,e);
            }
            return;
        }
        var p=server.getPlayerList().getPlayer(owner);
        try{
            if((phase!=Phase.PUBLISH||task==null)&&(p==null||p.hasDisconnected()||!Routes.admin(p.createCommandSourceStack())
                ||SmallGame.live.seats.containsKey(owner)||entered&&p.level()!=level)){end(p);return;}
            if(editing(p)&&p.getY()<level.getMinY()+4)go(p,landing);
            if(editing(p)&&draft.visible&&clock%15==0)markers(p);
            if(task!=null&&task.isDone()){
                var result=task.join();task=null;
                switch(phase){
                    case PREVIEW->{
                        plot=result.plot;landing=result.landing;
                        zero=StudioPlot.studio(plot).offset(MapLibrary.pos(draft.data.getProperty("offset").split(" "),0));
                        arenas.markStatic(level,StudioPlot.studio(plot));
                        fingerprint=result.digest;preview=writer=new StudioPlot(level,result.blocks,List.of(zero));save();
                    }
                    case CHECK->{
                        verified=result.map;checked=draft.revision;
                        tell(p,status="校验通过 · 出生 "+verified.starts().size()+" · 资源 "+verified.pickups().size()+" · 设施 "+verified.devices().size());
                        menu(p);
                    }
                    case BUILD->{
                        var origins=StudioPlot.rooms(plot);
                        for(var origin:origins)arenas.markStatic(level,origin);
                        writer=new StudioPlot(level,result.blocks,origins);
                    }
                    case PUBLISH->{
                        tell(p,"地图 "+draft.id+" 已保存，热加载后可在新一轮选图使用");
                        scenes.rescan();end(p);return;
                    }
                }
            }
            if(writer==null&&phase!=Phase.SAVE)return;
            boolean playing=SmallGame.live.rooms.values().stream().anyMatch(room->room.game!=null&&!room.finished);
            if(phase==Phase.SAVE){
                if(playing&&!flushed)return;
                phase=Phase.BUILD;
                if(!flushed)level.getChunkSource().save(true);
                publish();
                return;
            }
            if(writer!=null){
                if(!writer.step(playing)){
                    if(clock%40==0)tell(p,status+" "+writer.progress());
                    return;
                }
                writer=null;
                if(phase==Phase.PREVIEW){
                    status="独立编辑区就绪";
                    if(resumed){go(p,landing);tell(p,"已恢复草稿 · 请重新校验");}
                    else tell(p,status+" · 点击传送进入");
                    menu(p);
                }else{
                    phase=Phase.SAVE;flushed=false;
                    tell(p,status=playing?"四房预建完毕，等待安全存盘，暂不开放选图":"四房预建完毕，正在存盘");
                }
            }
        }catch(Exception e){
            task=null;writer=null;
            tell(p,status="地图操作失败 · "+message(e));
            if(phase==Phase.PREVIEW)end(p);
        }
    }
}
