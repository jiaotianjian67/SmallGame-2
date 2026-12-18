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
    final ArenaJournal journal;
    private final MinecraftServer server;
    private final Arenas arenas;
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("sg-scenes").factory());
    private Map<String,Model> models=Map.of();
    private final Map<String,SceneStore> scenes=new TreeMap<>();
    private final Set<String> removing=new HashSet<>();
    private final Deque<SceneStore> replay=new ArrayDeque<>();
    private CompletableFuture<Map<String,Model>> scan;
    private final CompletableFuture<List<SceneStore>> startup;
    private Iterator<Map.Entry<ArenaJournal.Cell,ArenaJournal.Entry>> recovery;
    private Job job;
    private boolean started;
    private int clock,conflicts;
    private String fault="",last="就绪",scanError="";
    Scenes(MinecraftServer server,Arenas arenas,Path root){
        this.server=server;this.arenas=arenas;
        templates=root.resolve("templates");dir=root.resolve("scenes");
        journal=new ArenaJournal(root.resolve("arena.wal"));
        startup=CompletableFuture.supplyAsync(()->{
            try{
                Files.createDirectories(dir);Files.createDirectories(templates);
                if(Files.isSymbolicLink(dir)||Files.isSymbolicLink(templates))throw new IOException("目录链接");
                journal.read();
                var result=new ArrayList<SceneStore>();
                try(var files=Files.list(dir)){
                    int total=0;
                    for(var path:files.filter(p->p.toString().endsWith(".scene")||p.toString().endsWith(".remove")).limit(65).toList()){
                        String name=path.getFileName().toString().split("\\.")[0];
                        var s=SceneStore.load(name,path);
                        total+=s.blocks().size();
                        if(result.size()>=64||total>400000)throw new IOException("场景总量超限");
                        result.add(s);
                    }
                }
                return result;
            }catch(IOException e){throw new UncheckedIOException(e);}
        },io);
        refresh(false);
    }
    private void refresh(boolean force){
        if(scan!=null)return;
        var cache=models;
        scan=CompletableFuture.supplyAsync(()->{
            var result=new TreeMap<String,Model>();
            try(var files=Files.list(templates)){
                int total=0;
                for(var path:files.filter(p->p.getFileName().toString().endsWith(".litematic")).limit(33).toList()){
                    if(result.size()>=32)throw new IOException("最多 32 个投影");
                    String name=path.getFileName().toString().replaceFirst("\\.litematic$","");
                    try{
                        if(!name.matches("[\\p{L}0-9_-]{1,48}"))throw new IOException("文件名请用中英文、数字、短横线或下划线");
                        long time=Files.getLastModifiedTime(path).toMillis(),size=Files.size(path);
                        Model item=cache.get(name);
                        if(force||item==null||item.time!=time||item.size!=size)
                            item=new Model(time,size,Projection.read(path),"");
                        if(total+item.model.blocks().size()>400000)throw new IOException("模板总量超限");
                        total+=item.model.blocks().size();
                        result.put(name,item);
                    }catch(Exception ex){
                        result.put(name.replaceAll("[\\p{Cntrl}§]","_"),new Model(-1,-1,null,ex instanceof IOException?ex.getMessage():"格式或方块不兼容"));
                    }
                }
                return result;
            }catch(IOException e){throw new UncheckedIOException(e);}
        },io);
    }
    boolean locked(){return !started||!fault.isEmpty()||recovery!=null||!replay.isEmpty()||job!=null;}
    private Path path(String name,boolean remove){return dir.resolve(name+(remove?".remove":".scene"));}
    private ServerLevel world(String key){
        return Objects.requireNonNull(server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(key))),"维度未加载");
    }
    private String status(){
        return (fault.isEmpty()?locked()?"处理中 "+(job==null?"恢复":job.s.name()+" "+job.phase+" "+job.count):last:fault)
            +" 冲突 "+conflicts+" 模板 "+models.keySet()+" 场景 "+scenes.keySet()+" 待存盘 "+removing
            +(scan==null?scanError:" 扫描中");
    }
    String command(String input,boolean idle){
        String[] a=input.trim().split("\\s+");
        if(a.length==1||a[1].equals("list"))return status();
        if(a[1].equals("scan")){refresh(true);return "已请求扫描 world/smallgame/templates";}
        if(a.length<3)return "用法 /sg scene list|scan|info|set|remove";
        String name=a[2];
        if(a[1].equals("info")){
            var item=models.get(name);var scene=scenes.get(name);
            return name+" "+(item==null?"":item.model==null?item.error:"有效 "+item.model.blocks().size()+" 跳过 "+item.model.skipped())
                +(scene==null?item==null?"未找到":"":" 已绑定 "+scene.source()+" "+scene.dimension()+" "+scene.origin().toShortString());
        }
        if(locked()||!idle||!arenas.idle())return "请先清空房间、场地和草稿 "+status();
        if(!name.matches("[a-z0-9_-]{1,32}"))return "场景名限小写英文、数字、短横线或下划线";
        if(removing.contains(name))return "移除待存盘，请 save-all flush";
        if(a[1].equals("remove")&&a.length==3){
            var s=scenes.get(name);
            if(s==null)return "场景不存在";
            job=new Job(s,true,false);return status();
        }
        if(!a[1].equals("set")||a.length!=10)return "用法 /sg scene set 名称 投影 hub|hall|wait|arena|world 游戏或维度或- 房号 dx dy dz";
        if(scenes.containsKey(name)||scenes.size()>=64)return "场景已存在或超过 64 个";
        var m=models.get(a[3]);
        if(m==null||m.model==null)return "投影不可用，请 scene info "+a[3];
        if(m.model.blocks().size()+scenes.values().stream().mapToInt(s->s.blocks().size()).sum()>400000)return "场景总量超限";
        int slot=Integer.parseInt(a[6]);
        boolean absolute=a[4].equals("world")&&slot==0;
        var anchor=absolute?new Arenas.Anchor(arenas.existing(a[5]),BlockPos.ZERO):arenas.anchor(a[4],a[5],slot);
        var origin=absolute?new BlockPos(Integer.parseInt(a[7]),Integer.parseInt(a[8]),Integer.parseInt(a[9]))
            :anchor.pos().offset(delta(a[7]),delta(a[8]),delta(a[9]));
        Arenas.check(anchor.level(),origin);
        if(!BlockPos.of(origin.asLong()).equals(origin))throw new IllegalArgumentException("坐标超出存储范围");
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
        Iterator<Map.Entry<BlockPos,BlockState>> cells;
        CompletableFuture<Void> save;
        int phase,count;
        Job(SceneStore s,boolean remove,boolean restore){
            this.s=s;this.remove=remove;this.restore=restore;
            level=world(s.dimension());cells=s.blocks().entrySet().iterator();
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
                if(remove)removing.add(s.name());
            }
            if(!cells.hasNext()){
                if(phase==1){last=(remove?"已移除 ":"已设置 ")+s.name()+" "+count;return true;}
                if(!restore)persist();
                cells=s.blocks().entrySet().iterator();phase=1;count=0;
                return false;
            }
            var e=cells.next();count++;
            BlockPos pos=s.origin().offset(e.getKey());
            Arenas.check(level,pos);
            if(Math.abs(pos.getX()-s.origin().getX())>256||Math.abs(pos.getZ()-s.origin().getZ())>256)
                throw new IllegalStateException("超出投影原点 ±256");
            if(!restore&&!remove&&phase==0){
                if(!level.dimension().identifier().getNamespace().equals("smallgame")
                        &&!level.hasChunkAt(pos))throw new IllegalStateException("已有维度请先加载目标区块");
                for(var other:scenes.values())if(other.dimension().equals(s.dimension())&&
                    other.blocks().containsKey(pos.subtract(other.origin())))throw new IllegalStateException("场景重叠");
                if(journal.entries.containsKey(new ArenaJournal.Cell(s.dimension(),pos.asLong())))
                    throw new IllegalStateException("请先 save-all flush");
            }
            var actual=level.getBlockState(pos);
            var next=remove?Blocks.AIR.defaultBlockState():e.getValue();
            if((restore||remove)&&actual==next)return false;
            if(!writable(remove,actual,e.getValue())||!level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,new AABB(pos)).isEmpty()){
                if(restore||phase==1){conflicts++;return false;}
                throw new IllegalStateException("位置被占用 "+pos.toShortString());
            }
            if(phase==1)Arenas.put(level,pos,next);
            return false;
        }
    }
    private void recover()throws IOException{
        if(!recovery.hasNext()){recovery=null;return;}
        var e=recovery.next();var cell=e.getKey();var w=world(cell.dimension());
        var pos=BlockPos.of(cell.pos());Arenas.check(w,pos);
        var now=w.getBlockState(pos);
        var before=SceneStore.decode(e.getValue().before);
        if(!before.isAir())throw new IOException("原值异常");
        if(now==before)return;
        if(!e.getValue().owns(now.toString())){conflicts++;return;}
        Arenas.put(w,pos,before);
    }
    void tick(){
        if(scan!=null&&scan.isDone()){
            try{models=scan.join();scanError="";}
            catch(Exception ex){scanError=" 扫描失败，检查目录和文件数量";models=Map.of();}
            scan=null;
        }
        if(++clock%100==0)refresh(false);
        if(!fault.isEmpty())return;
        try{
            if(!started){
                if(!startup.isDone())return;
                for(var s:startup.join()){
                    if(scenes.put(s.name(),s)!=null)throw new IOException("重复场景");
                    if(Files.exists(path(s.name(),true)))removing.add(s.name());
                    replay.add(s);
                }
                recovery=journal.entries.entrySet().iterator();started=true;
            }
            journal.sync();
            long end=System.nanoTime()+2000000;
            for(int i=0;i<256&&System.nanoTime()<end;i++){
                if(recovery!=null){recover();continue;}
                if(job==null){
                    if(replay.isEmpty())break;
                    var s=replay.removeFirst();
                    job=new Job(s,removing.contains(s.name()),true);
                }
                if(job.save!=null&&!job.save.isDone())break;
                if(job.step())job=null;
            }
        }catch(Exception ex){
            if(job!=null&&!job.restore&&job.phase==0){last="预检拒绝 "+ex.getMessage();job=null;}
            else{fault="恢复或写入异常，保留记录并暂停准入";SmallGame.LOG.error(fault,ex);}
        }
    }
    void checkpoint(){
        if(locked()||!arenas.idle())return;
        try{
            journal.checkpoint();
            for(String name:List.copyOf(removing)){
                Files.deleteIfExists(path(name,true));scenes.remove(name);removing.remove(name);
            }
        }catch(IOException e){SmallGame.LOG.warn("保留恢复日志",e);}
    }
    void stop(){
        io.shutdown();
        try{journal.close();}catch(IOException e){SmallGame.LOG.error("场地日志关闭异常",e);}
    }
}
