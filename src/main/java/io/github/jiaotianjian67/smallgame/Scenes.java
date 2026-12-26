package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

final class Scenes {
    record Model(long time,long size,Projection model,String error){}
    private final Path templates,dir;
    private final MapLibrary library;
    final MapStudio studio;
    Map<String,Model> models(){return Collections.unmodifiableMap(models);}
    void rescan(){if(scan==null)refresh(false);else rescan=true;}
    MapLibrary.Catalog maps=new MapLibrary.Catalog(Map.of(),Map.of());
    final ArenaJournal journal;
    final CopyJournal copies;
    final SceneRules rules;
    private final Map<UUID,SceneDraft> drafts=new HashMap<>();
    private static final UUID CONSOLE=new UUID(0,0);
    void drop(UUID id){
        var d=drafts.remove(id);
        if(d!=null)d.clear(server.getPlayerList().getPlayer(id));
    }
    private final MinecraftServer server;
    private final Arenas arenas;
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("sg-scenes").factory());
    private Map<String,Model> models=Map.of();
    private final Map<String,SceneStore> scenes=new TreeMap<>();
    private final Set<String> removing=new HashSet<>();
    private final Deque<SceneStore> replay=new ArrayDeque<>();
    AwardLayout awards=AwardLayout.DEFAULT;
    private record Catalog(AwardLayout awards,Map<String,Model> models,Properties borders,MapLibrary.Catalog maps,Map<String,MapLibrary.Catalog> pools,Map<String,MapPreview.Image> previews){}
    Map<String,MapPreview.Image> previews=Map.of();
    private Map<String,MapLibrary.Catalog> pools=Map.of();
    private static final MapLibrary.Catalog EMPTY=new MapLibrary.Catalog(Map.of(),Map.of());
    MapLibrary.Catalog playable(String game){return pools.getOrDefault(game,EMPTY);}
    String readiness(){
        var out=new StringJoiner("\n");
        pools.forEach((game,ready)->out.add(game+" 可开局 "+ready.copies().keySet()+" "+ready.errors()));
        return out+scanError;
    }
    private Properties borders=new Properties();
    private boolean catalogReady,rescan,forceScan;
    private CompletableFuture<Catalog> scan;
    Map<BlockPos,BlockState> border(String game,Api.Board board){
        String profile=borders.getProperty("game."+game,"").trim();
        if(profile.isEmpty())return Map.of();
        if(!scanError.isEmpty())throw new IllegalArgumentException("包边配置读取失败");
        return ArenaBorder.plan(ArenaBorder.Shape.of(board),profile,borders,models);
    }
    private final CompletableFuture<List<SceneStore>> startup;
    private Iterator<Map.Entry<ArenaJournal.Cell,ArenaJournal.Entry>> recovery;
    private Job job;
    private boolean started;
    private int clock,conflicts,recovered;
    private String fault="",last="就绪",scanError="";
    Scenes(MinecraftServer server,Arenas arenas,Path root){
        this.server=server;this.arenas=arenas;
        library=new MapLibrary(root);
        studio=new MapStudio(root,io,arenas,this);
        templates=root.resolve("templates");dir=root.resolve("scenes");
        journal=new ArenaJournal(root.resolve("arena.wal"));
        copies=new CopyJournal(root.resolve("copies.wal"));
        rules=new SceneRules(root);
        startup=CompletableFuture.supplyAsync(()->{
            try{
                Files.createDirectories(dir);Files.createDirectories(templates);
                if(Files.isSymbolicLink(dir)||Files.isSymbolicLink(templates))throw new IOException("目录链接");
                journal.read();copies.open();rules.read();
                var result=new ArrayList<SceneStore>();
                try(var files=Files.list(dir)){
                    int total=0;
                    for(var path:files.filter(p->p.toString().endsWith(".scene")||p.toString().endsWith(".remove")).limit(65).toList()){
                        String name=path.getFileName().toString().split("\\.")[0];
                        var s=SceneStore.load(name,path);
                        total+=s.blocks().size();
                        if(result.size()>=64||total>Projection.MAX)throw new IOException("场景总量超限");
                        result.add(s);
                    }
                }
                return result;
            }catch(IOException e){throw new UncheckedIOException(e);}
        },io);
        refresh(false);
    }
    private void refresh(boolean force){
        if(scan!=null){rescan|=force;forceScan|=force;return;}
        var cache=models;
        var targets=new ArrayList<MapLibrary.Target>();
        if(SmallGame.live!=null)for(var pack:SmallGame.live.catalog.values())if(pack.mapped()&&arenas.binding(pack.id())>0)
            targets.add(new MapLibrary.Target(pack.id(),pack.mapPool(),arenas.binding(pack.id()),pack.searchPool()||pack.ruleHas("field"),
                !pack.searchPool()&&!RolePlan.read(pack).waterDeath().isEmpty(),pack.searchPool(),pack.max()));
        var previous=pools;
        var lastStage=awards;
        var oldImages=force?Map.<String,MapPreview.Image>of():previews;
        scan=CompletableFuture.supplyAsync(()->{
            var result=new TreeMap<String,Model>();
            try(var files=Files.list(templates)){
                int total=0;
                for(var path:files.filter(p->p.getFileName().toString().endsWith(".litematic")).limit(33).toList()){
                    if(result.size()>=32)throw new IOException("最多 32 个投影");
                    String name=path.getFileName().toString().replaceFirst("\\.litematic$","");
                    name=name.replaceAll("[^\\p{L}0-9_-]","_");
                    if(result.containsKey(name))throw new IOException("投影名称冲突");
                    long time=-1,size=-1;
                    try{
                        if(!name.matches("[\\p{L}0-9_-]{1,48}"))throw new IOException("文件名请用中英文、数字、短横线或下划线");
                        time=Files.getLastModifiedTime(path).toMillis();size=Files.size(path);
                        Model item=cache.get(name);
                        if(force||item==null||item.time!=time||item.size!=size){
                            var projection=Projection.read(path);
                            if(time!=Files.getLastModifiedTime(path).toMillis()||size!=Files.size(path)){
                                time=-1;size=-1;
                                throw new IOException("投影正在写入，等待下一次扫描");
                            }
                            item=new Model(time,size,projection,"");
                        }
                        if(item.model==null){result.put(name,item);continue;}
                        if(total+item.model.blocks().size()>Projection.MAX)throw new IOException("模板总量超限");
                        total+=item.model.blocks().size();
                        result.put(name,item);
                    }catch(Exception ex){
                        result.put(name.replaceAll("[\\p{Cntrl}§]","_"),new Model(time,size,null,ex instanceof IOException?ex.getMessage():"格式或方块不兼容"));
                    }
                }
                var profiles=ArenaBorder.read(templates.resolveSibling("borders.properties"));
                var next=library.scan(result);
                var available=new HashMap<String,MapLibrary.Catalog>();
                for(var target:targets)available.put(target.game(),MapLibrary.playable(dir.getParent().getParent(),target,next,previous.getOrDefault(target.game(),EMPTY)));
                AwardLayout stage;
                try{stage=AwardLayout.read(templates,result);}
                catch(IOException|IllegalArgumentException ex){
                    SmallGame.LOG.warn("颁奖舞台无效，保留原舞台 {}",ex.getMessage());stage=lastStage;
                }
                return new Catalog(stage,result,profiles,next,Map.copyOf(available),MapPreview.fixed(templates.resolveSibling("maps"),next,oldImages));
            }catch(IOException e){throw new UncheckedIOException(e);}
        },io);
    }
    boolean locked(){return !started||!catalogReady||!fault.isEmpty()||recovery!=null||!replay.isEmpty()||job!=null;}
    private Path path(String name,boolean remove){return dir.resolve(name+(remove?".remove":".scene"));}
    private ServerLevel world(String key){
        return Objects.requireNonNull(server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(key))),"维度未加载");
    }
    static String progress(String phase,int count,int total){
        return phase+" "+count+"/"+total+" "+(total==0?100:100L*count/total)+"%";
    }
    private String activity(){
        if(!started)return "读取场景存档";
        if(recovery!=null)return progress("恢复场地",recovered,journal.entries.size());
        if(job==null)return replay.isEmpty()?"扫描模板":"等待回放 "+replay.size();
        String phase=job.phase==0?"预检":job.remove?"移除":"写入";
        if(job.restore)phase="恢复"+phase;
        return job.s.name()+" "+(job.save!=null?"保存场景记录":progress(phase,job.count,job.s.blocks().size()))
            +(job.retry?" 等待玩家离开":"")+" 已用 "+(clock-job.start)+" tick 待回放 "+replay.size();
    }
    private String status(){
        return (fault.isEmpty()?locked()?"处理中 "+activity():last:fault)
            +" 冲突 "+conflicts+" 模板 "+models.keySet()+" 场景 "+scenes.keySet()+" 待存盘 "+removing
            +(scan==null?scanError:" 扫描中");
    }
    String command(net.minecraft.server.level.ServerPlayer player,String input,boolean idle){
        try{return execute(player,input,idle);}
        catch(IOException|IllegalArgumentException ex){return "场景操作失败 "+ex.getMessage();}
    }
    private String execute(net.minecraft.server.level.ServerPlayer player,String input,boolean idle)throws IOException{
        UUID user=player==null?CONSOLE:player.getUUID();
        String[] a=input.trim().split("\\s+");
        if(a.length==1||a[1].equals("list"))return status();
        if(a[1].equals("scan")){refresh(true);return "已请求扫描 world/smallgame/templates";}
        if(a[1].equals("map")){
            if(a.length<3||a[2].equals("list"))return "可用 "+maps.copies().keySet()+" 未就绪 "+maps.errors();
            if(a.length==4&&a[3].equals("spawns"))return library.listStarts(a[2]);
            if(scan!=null||locked()||!scanError.isEmpty())return "地图扫描中或未就绪，请检查场景状态";
            BlockPos floor=null,center=null;
            if(a.length>=5&&a[3].startsWith("spawn.")&&a[4].equals("here")){
                if(player==null||a.length!=5)return "请在选定的已开局地图使用 spawn.编号 here";
                var room=SmallGame.live.seats.get(user);
                if(room==null||!room.liveMatch()||room.matchLevel!=player.level()||room.copy==null
                    ||!room.copy.entry().card().id().equals(a[2]))return "请进入指定的比赛副本后取点";
                var current=maps.copies().get(a[2]);
                if(current==null||!current.blocks().equals(room.copy.blocks()))return "地图版本不符，请重新进场";
                center=room.mapOrigin();
                floor=player.blockPosition().below();
            }else if(!idle)return "有活动房间或编辑，暂不能改图";
            String msg=library.edit(a,models,floor,center);
            refresh(false);
            return msg;
        }
        if(a.length<3)return "/sg scene list | scan | info 名称 | preview 名称 模板 here | move 名称 dx dy dz | rotate 名称 90 | clip 名称 x1 y1 z1 x2 y2 z2 | show / apply / cancel / remove 名称 | area / spawn / reset";
        String name=a[2];
        if(a[1].equals("info")){
            var item=models.get(name);var scene=scenes.get(name);
            return name+" "+(item==null?"":item.model==null?item.error:"有效 "+item.model.blocks().size()+" 跳过 "+item.model.skipped())
                +(scene==null?item==null?"未找到":"":" 已绑定 "+scene.source()+" "+scene.dimension()+" "+scene.origin().toShortString()+(started?rules.describe(name):""));
        }
        if(a[1].equals("border")){
            boolean here=a.length==11&&a[10].equals("here")&&player!=null;
            if(!here&&a.length!=10)return "border 名称 游戏 房号 边长 半径或轮廓 层数 层距 外沿 [here]";
            if(locked()||!name.matches("[a-z0-9_-]{1,32}"))return "场景繁忙或名称无效";
            String profile=borders.getProperty("game."+a[3],"").trim();
            if(profile.isEmpty())return "未配置包边 "+a[3];
            var shape=new ArenaBorder.Shape(Integer.parseInt(a[5]),FloorMask.TYPES.contains(a[6])?0:Integer.parseInt(a[6]),
                Integer.parseInt(a[7]),Integer.parseInt(a[8]),Integer.parseInt(a[9]),
                FloorMask.TYPES.contains(a[6])?a[6]:Integer.parseInt(a[6])>0?"circle":"square");
            var plan=ArenaBorder.plan(shape,profile,borders,models);
            var builder=new SceneBlocks.Builder(plan.size());
            for(var e:plan.entrySet()){
                var q=e.getKey();builder.add(q.getX(),q.getY(),q.getZ(),builder.id(e.getValue()));
            }
            var at=arenas.anchor("arena",a[3],Integer.parseInt(a[4]));
            drop(user);
            if(drafts.size()>=8)return "预览已满";
            var d=new SceneDraft(name,"@border",here?player.level():at.level(),here?player.blockPosition():at.pos(),builder.build());
            drafts.put(user,d);return d.show(player,clock)+" 指纹 "+ArenaBorder.fingerprint(plan);
        }
        if(a[1].equals("cancel")){drop(user);return "已取消预览";}
        if(locked())return status();
        boolean preview=Set.of("preview","move","rotate","clip","align","show").contains(a[1]);
        if(!preview&&idle)arenas.releaseParked();
        if(!preview && (!idle||!arenas.idle()))return "请先清空房间、场地和草稿 "+status();
        if(!name.matches("[a-z0-9_-]{1,32}"))return "场景名限小写英文、数字、短横线或下划线";
        if(removing.contains(name))return "移除待存盘，请 save-all flush";
        if(Set.of("area","spawn","reset").contains(a[1])){
            var s=scenes.get(name);
            if(s==null)return "场景不存在";
            if(a[1].equals("reset")){rules.forget(name);return "已清除区域与出生点 "+name;}
            boolean area=a[1].equals("area");
            if(a.length!=(area?11:9))return "area 名称 游戏 房号 x1 y1 z1 x2 y2 z2 或 spawn 名称 游戏 房号 序号 x y z";
            int slot=Integer.parseInt(a[4]),index=area?-1:Integer.parseInt(a[5]);
            if(!area&&index<0)throw new IOException("出生序号错误");
            var anchor=arenas.anchor(slot==0?"hall":index==0?"wait":"arena",a[3],slot);
            var w=world(s.dimension());
            if(anchor.level()!=w)return "游戏维度不匹配";
            var min=SceneDraft.point(a,area?5:6);
            var max=area?SceneDraft.point(a,8):min;
            Arenas.check(w,min);Arenas.check(w,max);
            if(index==0&&!Arenas.safe(w,min))return "出生点脚下或净空不安全";
            rules.bind(a[3],slot,index,name,min,max);
            return "已保存 "+name+rules.describe(name);
        }
        if(Set.of("show","move","rotate","clip","align","apply").contains(a[1])){
            var d=drafts.get(user);
            if(d==null||!d.name.equals(name))return "请先 preview";
            if(d.source.equals("@border")&&!a[1].equals("show"))return "自动包边仅供预览，由开局按实际参数放置";
            d.clear(player);
            switch(a[1]){
                case "align"->{
                    if(a.length!=8)return "align 名称 游戏 房号 局部x 局部y 局部z";
                    var target=arenas.anchor("arena",a[3],Integer.parseInt(a[4]));
                    if(target.level()!=d.world)return "投影与比赛场地维度不同";
                    var local=SceneDraft.point(a,5);
                    var pos=target.pos().subtract(local);
                    Arenas.check(d.world,pos);d.origin=pos;
                }
                case "move"->{
                    if(a.length!=6)return "move 名称 dx dy dz";
                    var pos=d.origin.offset(delta(a[3]),delta(a[4]),delta(a[5]));
                    Arenas.check(d.world,pos);d.origin=pos;
                }
                case "rotate"->{
                    if(a.length!=4)return "rotate 名称 角度";
                    d.blocks=d.blocks.rotate(SceneDraft.rotation(Integer.parseInt(a[3])));
                }
                case "clip"->{
                    if(a.length!=9)return "clip 名称 x1 y1 z1 x2 y2 z2";
                    d.blocks=SceneDraft.crop(d.blocks,SceneDraft.point(a,3),SceneDraft.point(a,6));
                }
                case "apply"->{
                    if(scenes.containsKey(name)||scenes.size()>=64||d.blocks.size()+scenes.values().stream()
                            .mapToInt(v->v.blocks().size()).sum()>Projection.MAX)return "场景重名或超限";
                    drop(user);job=new Job(d.snapshot(),false,false);return status();
                }
            }
            return d.show(player,clock);
        }
        if(a[1].equals("remove")&&a.length==3){
            var s=scenes.get(name);
            if(s==null)return "场景不存在";
            job=new Job(s,true,false);return status();
        }
        if(a.length==5&&a[1].equals("preview")&&a[4].equals("here")&&player!=null){
            var pos=player.blockPosition();
            a=new String[]{"scene","preview",name,a[3],"world",player.level().dimension().identifier().toString(),"0",
                ""+pos.getX(),""+pos.getY(),""+pos.getZ()};
        }
        if(!Set.of("set","preview").contains(a[1])||a.length!=10)return "用法 /sg scene set 名称 投影 hub|hall|wait|arena|world 游戏或维度或- 房号 dx dy dz";
        if(scenes.containsKey(name)||scenes.size()>=64)return "场景已存在或超过 64 个";
        var m=models.get(a[3]);
        if(m==null||m.model==null)return "投影不可用，请 scene info "+a[3];
        if(!preview&&m.model.blocks().size()+scenes.values().stream().mapToInt(s->s.blocks().size()).sum()>Projection.MAX)return "场景总量超限";
        int slot=Integer.parseInt(a[6]);
        boolean absolute=a[4].equals("world")&&slot==0;
        var anchor=absolute?new Arenas.Anchor(arenas.existing(a[5]),BlockPos.ZERO):arenas.anchor(a[4],a[5],slot);
        var origin=absolute?new BlockPos(Integer.parseInt(a[7]),Integer.parseInt(a[8]),Integer.parseInt(a[9]))
            :anchor.pos().offset(delta(a[7]),delta(a[8]),delta(a[9]));
        Arenas.check(anchor.level(),origin);
        if(!BlockPos.of(origin.asLong()).equals(origin))throw new IllegalArgumentException("坐标超出存储范围");
        if(preview){
            drop(user);
            if(drafts.size()>=8)return "预览已满";
            var d=new SceneDraft(name,a[3],anchor.level(),origin,(SceneBlocks)m.model.blocks());
            drafts.put(user,d);
            return d.show(player,clock);
        }
        var s=new SceneStore(name,anchor.level().dimension().identifier().toString(),a[3],origin,m.model.blocks());
        job=new Job(s,false,false);
        return status()+" 跳过 "+m.model.skipped();
    }
    private static int delta(String arg){
        int n=Integer.parseInt(arg);
        if(n < -256||n>256)throw new IllegalArgumentException("偏移超出 ±256");
        return n;
    }
    static boolean writable(boolean remove,BlockState actual,BlockState template){
        return actual==(remove?template:Blocks.AIR.defaultBlockState());
    }
    private final class Job {
        final SceneStore s;
        final ServerLevel level;
        final boolean remove,restore;
        final SceneBlocks cells;
        final SceneStore[] overlaps;
        CompletableFuture<Void> save;
        int phase,count;
        boolean retry;
        final int start=clock;
        Job(SceneStore s,boolean remove,boolean restore){
            this.s=s;this.remove=remove;this.restore=restore;
            if(restore)phase=1;
            level=world(s.dimension());cells=(SceneBlocks)s.blocks();
            overlaps=remove||restore?new SceneStore[0]:scenes.values().stream()
                .filter(other->other.dimension().equals(s.dimension()))
                .filter(other->!(other.blocks() instanceof SceneBlocks packed)||
                    cells.bounds.intersects(s.origin(),packed.bounds,other.origin()))
                .toArray(SceneStore[]::new);
        }
        void persist(){
            save=CompletableFuture.runAsync(()->{
                try{
                    if(remove)Files.move(path(s.name(),false),path(s.name(),true),StandardCopyOption.ATOMIC_MOVE);
                    else s.save(path(s.name(),false));
                }catch(IOException e){throw new UncheckedIOException(e);}
            },io);
        }
        boolean step(){
            if(save!=null){
                if(!save.isDone())return false;
                save.join();save=null;
                scenes.put(s.name(),s);
                if(remove){removing.add(s.name());forget(s.name());}
            }
            if(count==cells.size()){
                if(phase==1){
                    last=(remove?"已移除 ":"已设置 ")+s.name()+" "+count+" 用时 "+(clock-start)+" tick";
                    return true;
                }
                if(!restore)persist();
                phase=1;count=0;
                return false;
            }
            retry=false;
            BlockPos pos=cells.at(count,s.origin());
            var state=cells.state(count++);
            Arenas.check(level,pos);

            if(!restore&&!remove&&phase==0){
                if(!level.dimension().identifier().getNamespace().equals("smallgame")
                        &&!level.hasChunkAt(pos))throw new IllegalStateException("已有维度请先加载目标区块");
                for(var other:overlaps)if(
                    other.blocks().containsKey(pos.subtract(other.origin())))throw new IllegalStateException("场景重叠");
                if(!journal.entries.isEmpty()&&journal.entries.containsKey(new ArenaJournal.Cell(s.dimension(),pos.asLong())))
                    throw new IllegalStateException("请先 save-all flush");
            }
            var actual=level.getBlockState(pos);
            var next=remove?Blocks.AIR.defaultBlockState():state;
            if((restore||remove)&&actual==next)return false;
            if(!writable(remove,actual,state)){
                if(restore||phase==1){conflicts++;return false;}
                throw new IllegalStateException("位置被占用 "+pos.toShortString());
            }
            if(!level.players().isEmpty()&&!level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
                    new AABB(pos).expandTowards(0,remove?1:0,0)).isEmpty()){
                if(phase==0)throw new IllegalStateException("玩家占用 "+pos.toShortString());
                retry=true;count--;return false;
            }
            if(phase==1)Arenas.put(level,pos,next);
            return false;
        }
    }
    private void forget(String name){
        try{rules.forget(name);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private void recover()throws IOException{
        if(!recovery.hasNext()){
            var cell=copies.next();
            if(cell==null){recovery=null;return;}
            var w=world(cell.world());var pos=cell.at();Arenas.check(w,pos);
            var current=w.getBlockState(pos);
            if(current==cell.state())Arenas.put(w,pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            else if(!current.isAir())conflicts++;
            return;
        }
        var e=recovery.next();recovered++;var cell=e.getKey();var w=world(cell.dimension());
        var pos=BlockPos.of(cell.pos());Arenas.check(w,pos);
        var now=w.getBlockState(pos);
        var before=restoreState(e.getValue(),now);
        if(before==null){conflicts++;return;}
        if(now!=before)Arenas.put(w,pos,before);
    }
    static BlockState restoreState(ArenaJournal.Entry entry,BlockState now)throws IOException{
        var before=SceneStore.decode(entry.before);
        if(!before.isAir())throw new IOException("原值异常");
        return now==before||entry.owns(now.toString())?before:null;
    }
    void tick(){
        if(scan!=null&&scan.isDone()){
            try{var next=scan.join();awards=next.awards();models=next.models();maps=next.maps();pools=next.pools();previews=next.previews();borders=next.borders();scanError="";}
            catch(Exception ex){scanError=" 扫描失败，保留旧目录，请检查数量、重名与包边配置";}
            scan=null;catalogReady=true;
            if(rescan){rescan=false;refresh(forceScan);forceScan=false;}
        }
        if(++clock%100==0)refresh(false);
        studio.tick(server);
        if(!drafts.isEmpty())for(UUID id:List.copyOf(drafts.keySet()))
            if(clock>=drafts.get(id).expires||!id.equals(CONSOLE)&&server.getPlayerList().getPlayer(id)==null)drop(id);
        if(!fault.isEmpty())return;
        try{
            if(!started){
                if(!startup.isDone())return;
                for(var s:startup.join()){
                    if(scenes.put(s.name(),s)!=null)throw new IOException("重复场景");
                    if(Files.exists(path(s.name(),true))){removing.add(s.name());forget(s.name());}
                    replay.add(s);
                }
                rules.validate(arenas,scenes);
                recovery=journal.entries.entrySet().iterator();started=true;
            }
            journal.sync();copies.sync();
            long end=System.nanoTime()+2000000;
            for(int i=0;i<4096&&System.nanoTime()<end;i++){
                if(recovery!=null){recover();continue;}
                if(job==null){
                    if(replay.isEmpty())break;
                    var s=replay.removeFirst();
                    job=new Job(s,removing.contains(s.name()),true);
                }
                if(job.save!=null&&!job.save.isDone())break;
                if(job.step())job=null;
                else if(job.retry)break;
            }
        }catch(Exception ex){
            if(job!=null&&!job.restore&&job.phase==0){last="预检拒绝 "+ex.getMessage();job=null;}
            else{fault="恢复或写入异常，保留记录并暂停准入";SmallGame.LOG.error(fault,ex);}
        }
    }
    void checkpoint(){
        studio.checkpoint();
        if(locked()||!arenas.idle())return;
        try{
            journal.checkpoint();copies.checkpoint();
            for(String name:List.copyOf(removing)){
                Files.deleteIfExists(path(name,true));scenes.remove(name);removing.remove(name);
            }
        }catch(IOException e){SmallGame.LOG.warn("保留恢复日志",e);}
    }
    void stop(){
        studio.stop(server);
        io.shutdown();
        try{copies.close();journal.close();}catch(IOException e){SmallGame.LOG.error("场地日志关闭异常",e);}
    }
}
