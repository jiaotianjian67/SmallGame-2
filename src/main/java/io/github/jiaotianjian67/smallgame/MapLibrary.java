package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import static io.github.jiaotianjian67.smallgame.MapMarkers.*;
import static io.github.jiaotianjian67.smallgame.Schema.check;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Only the server administrator may edit these files. Publication happens after preflight. */
final class MapLibrary {
    record Copy(MapVote.Entry entry,SceneBlocks blocks,MapMarkers markers,List<BlockPos> starts,
                List<BlockPos> pickups,BlockPos spectator,boolean locked,Map<BlockPos,RoomFacilities.Device> devices,SceneBlocks wet){}
    record Catalog(Map<String,Copy> copies,Map<String,String> errors){
        boolean available(String pool){
            return copies.values().stream().anyMatch(c->c.entry.pool().equals(pool));
        }
    }
    private final Path dir;
    private record Cached(Projection model,String text,String water,Copy copy){}
    private final Map<String,Cached> cache=new HashMap<>();
    MapLibrary(Path root){dir=root.resolve("maps");}

    private static String read(Path file)throws IOException{
        if(Files.isSymbolicLink(file)||Files.size(file)>65536)throw new IOException("点区文件超限或链接");
        return Files.readString(file);
    }
    private static Properties properties(String text)throws IOException{
        var p=new Properties();p.load(new StringReader(text));return p;
    }
    Catalog scan(Map<String,Scenes.Model> templates)throws IOException{
        var maps=new TreeMap<String,Copy>();
        var errors=new TreeMap<String,String>();
        if(Files.notExists(dir))return new Catalog(Map.of(),Map.of());
        if(Files.isSymbolicLink(dir))throw new IOException("地图目录禁止链接");
        try(var list=Files.list(dir)){
            for(var file:list.filter(p->p.toString().endsWith(".properties")).limit(33).toList()){
                String id=file.getFileName().toString().replaceFirst("[.]properties$","");
                if(maps.size()+errors.size()>=32)throw new IOException("最多 32 张地图");
                try{
                    String text=read(file);
                    var props=properties(text);
                    var template=templates.get(props.getProperty("template",""));
                    check(template!=null&&template.model()!=null,"模板未就绪");
                    var model=template.model();
                    String water=MapWater.read(dir,id);
                    var old=cache.get(id);
                    if(old==null||model!=old.model||!text.equals(old.text)||!water.equals(old.water)){
                        old=new Cached(model,text,water,compile(id,text,model,water));cache.put(id,old);
                    }
                    if(old.copy.entry.enabled())maps.put(id,old.copy);
                    else errors.put(id,"已停用");
                }catch(Exception e){errors.put(id,e.getMessage()==null?"地图配置无效":e.getMessage());}
            }
        }
        cache.keySet().removeIf(id->!maps.containsKey(id)&&!"已停用".equals(errors.get(id)));
        return new Catalog(Collections.unmodifiableMap(maps),Map.copyOf(errors));
    }

    static BlockPos pos(String[] v,int offset){
        return new BlockPos(Integer.parseInt(v[offset]),Integer.parseInt(v[offset+1]),Integer.parseInt(v[offset+2]));
    }
    static Copy compile(String id,String text,Projection model)throws Exception{
        return compile(id,text,model,"");
    }
    static Copy compile(String id,String text,Projection model,String water)throws Exception{
        var p=properties(text);
        var card=new MapVote.Card(id,p.getProperty("title",id),p.getProperty("author","管理员"),p.getProperty("description",id));
        String pool=p.getProperty("pool","");
        check(pool.matches("[a-z0-9_-]{1,40}"),"地图池名无效");
        int min=Integer.parseInt(p.getProperty("min")),max=Integer.parseInt(p.getProperty("max"));
        check(min>=1&&min<=max&&max<=24,"地图人数不符");
        var rotation=SceneDraft.rotation(Integer.parseInt(p.getProperty("rotation","0")));
        var origin=pos(p.getProperty("offset","0 0 0").split(" +"),0);
        check(model.blocks().size()<=65536,"单个比赛副本最多 65536 格");
        var devices=new HashMap<BlockPos,RoomFacilities.Device>();
        var points=new ArrayList<Point>();
        var zones=new ArrayList<Zone>();
        for(var key:new TreeSet<>(p.stringPropertyNames())){
            if(key.matches("(spawn|spectator|pickup|facility)[.][a-z0-9_-]{1,24}")){
                var v=p.getProperty(key).split(" +");
                check(v.length==3,"点位需要三个坐标");
                if(key.startsWith("facility.")){
                    String action="action."+key.substring(9);
                    var spec=p.getProperty(action,"").split(" +");
                    check(spec.length==4&&devices.size()<64,"设施需要类型和目标坐标，最多 64 个");
                    var target=pos(spec,1).rotate(rotation).offset(origin);
                    var type=RoomFacilities.Type.valueOf(spec[0].toUpperCase(Locale.ROOT));
                    devices.put(pos(v,0).rotate(rotation).offset(origin),new RoomFacilities.Device(type,target));
                }
                points.add(new Point(Kind.valueOf(key.split("[.]")[0].toUpperCase(Locale.ROOT)),pos(v,0)));
            }else if(key.matches("(exclude|region)[.][a-z0-9_-]{1,24}")){
                var v=p.getProperty(key).split(" +");
                check(v.length==6,"区域需要六个坐标");
                zones.add(new Zone(key.startsWith("exclude.")?Area.EXCLUDE:Area.PICKUP,pos(v,0),pos(v,3)));
            }else if(key.startsWith("action."))check(p.containsKey("facility."+key.substring(7)),"缺少设施触发点");
            else check(Set.of("pool","title","author","description","template","min","max","rotation","offset","enabled","locked").contains(key),"不支持的地图字段 "+key);
        }
        var bounds=new Zone(Area.PICKUP,new BlockPos(-126,-120,-126),new BlockPos(126,145,126));
        var markers=new MapMarkers(points,zones).place(rotation,origin,bounds);
        var builder=new SceneBlocks.Builder(model.blocks().size());
        for(var e:model.blocks().entrySet()){
            var q=e.getKey().rotate(rotation).offset(origin);
            check(bounds.contains(q),"投影超出房间，请调整偏移");
            builder.add(q.getX(),q.getY(),q.getZ(),builder.id(e.getValue().rotate(rotation)));
        }
        var blocks=builder.build();
        var starts=new ArrayList<BlockPos>();
        var drops=new LinkedHashSet<BlockPos>();
        var walk=new HashSet<BlockPos>();
        for(var e:blocks.entrySet()){
            var q=e.getKey();
            if(blocks.containsKey(q.above())||blocks.containsKey(q.above(2)))continue;
            if(!e.getValue().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,q))continue;
            boolean exclude=false,region=false;
            for(var zone:markers.zones())if(zone.contains(q)){
                if(zone.kind()==Area.EXCLUDE)exclude=true;
                else region=true;
            }
            if(!exclude){walk.add(q);if(region)drops.add(q);}
        }
        BlockPos spectator=null;
        for(var point:markers.points()){
            var q=point.at();
            if(point.kind()==Kind.FACILITY)continue;
            check(walk.contains(q),"点位缺少承载或两格净空 "+q.toShortString());
            switch(point.kind()){
                case SPAWN->starts.add(q);
                case SPECTATOR->{check(spectator==null,"仅允许一个观战点");spectator=q;}
                case PICKUP->drops.add(q);
                default->throw new IllegalArgumentException();
            }
        }
        check(starts.size()>=max&&spectator!=null&&!drops.isEmpty(),"出生点、观战点或资源点不足");
        for(var e:devices.entrySet()){
            var q=e.getValue().target();
            check(blocks.containsKey(e.getKey())&&blocks.containsKey(q),"设施或目标不属于地图");
            switch(e.getValue().type()){
                case PASSAGE,LIFT,TRAP->check(walk.contains(q)&&!starts.contains(q)&&!drops.contains(q),"设施目标冲突");
                case DOOR->check(blocks.get(q).hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN),"目标不是可开关方块");
                default->{}
            }
        }
        var queue=new ArrayDeque<BlockPos>();
        queue.add(starts.getFirst());walk.remove(starts.getFirst());
        while(!queue.isEmpty()){
            var q=queue.remove();
            for(var n:List.of(q.north(),q.south(),q.west(),q.east()))for(int d=-1;d<=1;d++){
                var step=n.above(d);
                if(d>0&&blocks.containsKey(q.above(3))||d<0&&blocks.containsKey(n.above(2)))continue;
                if(walk.remove(step))queue.add(step);
            }
        }
        check(Collections.disjoint(walk,starts)&&Collections.disjoint(walk,drops),"出生和资源点须可步行连通");
        var wet=MapWater.merge(blocks,water,rotation,origin,markers,drops);
        var digest=MessageDigest.getInstance("SHA-256");
        if(!water.isEmpty())digest.update(water.getBytes(UTF_8));
        digest.update(text.getBytes(UTF_8));
        for(var e:blocks.entrySet())digest.update((e.getKey().toShortString()+"="+e.getValue()+"\n").getBytes(UTF_8));
        var entry=new MapVote.Entry(pool,card,min,max,HexFormat.of().formatHex(digest.digest()),Boolean.parseBoolean(p.getProperty("enabled","true")));
        return new Copy(entry,blocks,markers,List.copyOf(starts),List.copyOf(drops),spectator,Boolean.parseBoolean(p.getProperty("locked","false")),Map.copyOf(devices),wet);
    }

    static BlockPos local(BlockPos floor,BlockPos center,Properties p){
        var offset=pos(p.getProperty("offset","0 0 0").split(" +"),0);
        return floor.subtract(center).subtract(offset).rotate(SceneDraft.rotation(-Integer.parseInt(p.getProperty("rotation","0"))));
    }
    String listStarts(String id)throws IOException{
        if(!id.matches("[a-z0-9_-]{1,40}")||Files.isSymbolicLink(dir))throw new IOException("地图 ID 无效");
        var p=properties(read(dir.resolve(id+".properties")));
        var lines=new StringJoiner("\n");
        for(var key:new TreeSet<>(p.stringPropertyNames()))
            if(key.startsWith("spawn."))lines.add(key+" = "+p.getProperty(key));
        return lines.length()==0?"尚无出生点":lines.toString();
    }
    String edit(String[] a)throws IOException{return edit(a,Map.of(),null,null);}
    String edit(String[] a,Map<String,Scenes.Model> models,BlockPos floor,BlockPos center)throws IOException{
        if(a.length<5)return "scene map 地图ID 字段 值";
        String id=a[2],key=a[3];
        if(!id.matches("[a-z0-9_-]{1,40}")||!key.matches("[a-z0-9_.-]{1,40}"))throw new IOException("地图ID或字段无效");
        Files.createDirectories(dir);
        if(Files.isSymbolicLink(dir))throw new IOException("禁止目录链接");
        Path file=dir.resolve(id+".properties");
        String original=Files.exists(file)?read(file):"";
        var p=properties(original);
        var old=cache.get(id);
        if(old!=null&&!old.text.equals(original))throw new IOException("点表已变更，请先扫描");
        String value=String.join(" ",Arrays.copyOfRange(a,4,a.length));
        if(floor!=null){
            if(old==null||!key.matches("spawn[.][a-z0-9_-]{1,24}"))throw new IOException("请指定已预检地图的出生点");
            var at=local(floor,center,p);
            value=at.getX()+" "+at.getY()+" "+at.getZ();
        }
        if(value.equals("-"))p.remove(key);else p.setProperty(key,value);
        var temp=Files.createTempFile(dir,"map-",".tmp");
        try{
            try(var writer=Files.newBufferedWriter(temp)){p.store(writer,null);}
            if(Files.size(temp)>65536)throw new IOException("地图定义超过 64 KiB");
            if(old!=null){
                var template=models.get(p.getProperty("template",""));
                var model=models.isEmpty()&&Objects.equals(p.getProperty("template"),properties(original).getProperty("template"))
                    ?old.model:template==null?null:template.model();
                if(model==null)throw new IOException("模板未就绪，保留原图");
                try{
                    if(!old.water.equals(MapWater.read(dir,id)))throw new IOException("水域已变更，请先扫描");
                    compile(id,read(temp),model,old.water);
                }
                catch(Exception e){throw new IOException("预检未通过，保留原图 · "+e.getMessage(),e);}
            }
            if(!original.equals(Files.exists(file)?read(file):""))throw new IOException("点表已变更，取消写入");
            Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
        return "已保存 "+id+" 的 "+key+"，请用 /sg scene map list 核对预检";
    }
}
