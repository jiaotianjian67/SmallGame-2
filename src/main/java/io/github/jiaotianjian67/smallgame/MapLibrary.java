package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import static io.github.jiaotianjian67.smallgame.MapMarkers.*;
import static io.github.jiaotianjian67.smallgame.Schema.check;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Only the server administrator may edit these files. Publication happens after preflight. */
final class MapLibrary {
    record Copy(MapVote.Entry entry,SceneBlocks blocks,MapMarkers markers,List<BlockPos> starts,
                List<BlockPos> pickups,BlockPos spectator,boolean locked,Map<BlockPos,RoomFacilities.Device> devices,SceneBlocks wet,boolean large,boolean prebuilt,String geometry,boolean spread){
        Copy(MapVote.Entry entry,SceneBlocks blocks,MapMarkers markers,List<BlockPos> starts,List<BlockPos> pickups,
                BlockPos spectator,boolean locked,Map<BlockPos,RoomFacilities.Device> devices,SceneBlocks wet,boolean large,boolean prebuilt,String geometry){
            this(entry,blocks,markers,starts,pickups,spectator,locked,devices,wet,large,prebuilt,geometry,false);
        }
        List<BlockPos> assignment(int count,Random random){
            if(!spread)return starts;
            var selected=new ArrayList<>(starts.subList(0,count));
            Collections.shuffle(selected,random);
            return selected;
        }
        // A compiled role map always has at least one pickup. Search maps explicitly forbid them.
        boolean search(){return large&&pickups.isEmpty();}
        boolean allowsFoot(BlockPos floor){
            var bounds=wet.bounds;
            boolean inside=large?within(floor.getX(),floor.getZ())
                &&floor.getY()>=bounds.low().getY()-2&&floor.getY()<=bounds.high().getY()+8:
                Math.abs((long)floor.getX())<=126&&Math.abs((long)floor.getZ())<=126&&floor.getY()>=-121;
            return inside&&markers.zones().stream().noneMatch(z->z.kind()==MapMarkers.Area.EXCLUDE&&z.contains(floor));
        }
        boolean within(double x,double z){
            var b=wet.bounds;
            return x>=b.low().getX()-1&&x<b.high().getX()+2&&z>=b.low().getZ()-1&&z<b.high().getZ()+2;
        }
    }
    record Catalog(Map<String,Copy> copies,Map<String,String> errors){
        boolean available(String pool){
            return copies.values().stream().anyMatch(c->c.entry.pool().equals(pool));
        }
    }
    record Target(String game,String pool,int dimension,boolean large,boolean water,boolean search,int capacity){
        Target(String game,String pool,int dimension,boolean large,boolean water,boolean search){
            this(game,pool,dimension,large,water,search,16);
        }
        Target(String game,String pool,int dimension,boolean large,boolean water){this(game,pool,dimension,large,water,false);}
    }
    static Catalog playable(Path world,Target target,Catalog next,Catalog previous){
        var ready=new TreeMap<String,Copy>();
        var pending=new TreeMap<String,String>();
        for(var entry:next.copies().entrySet()){
            String id=entry.getKey();var map=entry.getValue();
            if(!map.entry.pool().equals(target.pool)||map.large()!=target.large||map.search()!=target.search)continue;
            try{
                if(map.large()||map.prebuilt())for(int slot=1;slot<=4;slot++)
                    Prebuilt.lookup(world,target.game,target.dimension,slot,map,target.water);
                if(target.search&&target.capacity==32&&map.entry.max()==16&&map.starts.size()==16){
                    var old=previous.copies().get(id);
                    map=old!=null&&old.blocks==map.blocks&&old.entry.revision().equals(map.entry.revision())
                        &&old.starts.size()==32?old:expandStarts(map);
                }
                ready.put(id,map);
            }catch(IllegalArgumentException invalid){
                var old=previous.copies().get(id);
                if(old!=null&&old.search()==target.search&&old.large()==target.large&&old.entry.pool().equals(target.pool)&&!old.geometry.equals(map.geometry)){
                    try{
                        for(int slot=1;slot<=4;slot++)Prebuilt.lookup(world,target.game,target.dimension,slot,old,target.water);
                        ready.put(id,old);
                    }catch(IllegalArgumentException noLongerAvailable){/* omit incomplete plots */}
                }
                pending.put(id,ready.containsKey(id)?"新图待预建，沿用旧图":"预建未就绪");
            }
        }
        return new Catalog(Collections.unmodifiableMap(ready),Map.copyOf(pending));
    }
    // Only traverse empty, level stone paths connected to the original spawn points.
    private static Copy expandStarts(Copy map){
        var starts=new ArrayList<>(map.starts);
        var queue=new ArrayDeque<>(starts);
        var seen=new HashSet<>(starts);
        var options=new ArrayList<BlockPos>();
        while(!queue.isEmpty()&&seen.size()<65536){
            var q=queue.remove();
            for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL){
                var p=q.relative(dir);
                if(!seen.add(p))continue;
                var state=map.blocks.get(p);
                if(state==null||!(state.is(Blocks.STONE)||state.is(Blocks.STONE_BRICKS))
                    ||map.blocks.containsKey(p.above())||map.blocks.containsKey(p.above(2))||!map.allowsFoot(p))continue;
                queue.add(p);
                options.add(p);
            }
        }
        var distances=new double[options.size()];
        Arrays.fill(distances,Double.MAX_VALUE);
        int checked=0;
        while(starts.size()<32){
            int best=-1;
            for(int i=0;i<options.size();i++){
                var p=options.get(i);
                if(checked==0)distances[i]=p.distSqr(map.spectator);
                for(int j=checked;j<starts.size();j++)distances[i]=Math.min(distances[i],p.distSqr(starts.get(j)));
                if(distances[i]>=16&&(best<0||distances[i]>distances[best]))best=i;
            }
            if(best<0)return map;
            checked=starts.size();
            starts.add(options.get(best));
        }
        var e=map.entry;
        return new Copy(new MapVote.Entry(e.pool(),e.card(),e.min(),32,e.revision(),e.enabled()),map.blocks,
            map.markers,List.copyOf(starts),map.pickups,map.spectator,map.locked,map.devices,map.wet,map.large,map.prebuilt,map.geometry);
    }
    private final Path dir;
    private record Cached(Projection model,String text,String water,Copy copy){}
    private final Map<String,Cached> cache=new java.util.concurrent.ConcurrentHashMap<>();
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
        if(Files.notExists(dir)){cache.clear();return new Catalog(Map.of(),Map.of());}
        if(Files.isSymbolicLink(dir))throw new IOException("地图目录禁止链接");
        int seen=0;
        try(var list=Files.list(dir)){
            for(var file:list.filter(p->p.toString().endsWith(".properties")).limit(33).toList()){
                String id=file.getFileName().toString().replaceFirst("[.]properties$","");
                if(seen++>=32)throw new IOException("最多 32 张地图");
                try{
                    check(id.matches("[a-z0-9_-]{1,40}"),"地图 ID 无效");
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
                }catch(Exception e){
                    var old=cache.get(id);
                    boolean keep=old!=null&&old.copy.entry.enabled();
                    if(keep)maps.put(id,old.copy);
                    errors.put(id,(keep?"新修订无效，继续使用旧版 · ":"")+(e.getMessage()==null?"地图配置无效":e.getMessage()));
                }
            }
        }
        cache.keySet().removeIf(id->!maps.containsKey(id)&&!"已停用".equals(errors.get(id)));
        return new Catalog(Collections.unmodifiableMap(maps),Map.copyOf(errors));
    }

    static SceneBlocks closeStripes(SceneBlocks source)throws IOException{
        var extra=new ArrayList<BlockPos>();
        for(int i=0;i<source.size();i++){
            var s=source.state(i);
            if(!s.is(Blocks.BLACK_WOOL)&&!s.is(Blocks.YELLOW_WOOL))continue;
            var other=s.is(Blocks.BLACK_WOOL)?Blocks.YELLOW_WOOL:Blocks.BLACK_WOOL;
            var q=source.pos(i);
            if(List.of(q.north(),q.south(),q.east(),q.west()).stream().noneMatch(p->{
                var neighbor=source.get(p);return neighbor!=null&&neighbor.is(other);
            }))continue;
            for(var p=q.above();p.getY()<=source.bounds.high().getY();p=p.above()){
                var old=source.get(p);
                if(old!=null){if(old.is(Blocks.BARRIER))continue;break;}
                check(source.size()+extra.size()<1800000,"屏障格数超限");
                extra.add(p);
            }
        }
        if(extra.isEmpty())return source;
        var out=new SceneBlocks.Builder(source.size()+extra.size());
        for(int i=0;i<source.size();i++){
            var p=source.pos(i);
            out.add(p.getX(),p.getY(),p.getZ(),out.id(source.state(i)));
        }
        int id=out.id(Blocks.BARRIER.defaultBlockState());
        for(var p:extra)out.add(p.getX(),p.getY(),p.getZ(),id);
        return out.build();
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
        boolean spread=p.containsKey("spread");
        check(!spread||"true".equals(p.getProperty("spread"))&&"true".equals(p.getProperty("large"))&&!p.containsKey("search"),
            "分散点序仅支持大型身份地图");
        check(min>=1&&min<=max&&max<=(spread||p.containsKey("search")?32:24),"地图人数不符");
        var rotation=SceneDraft.rotation(Integer.parseInt(p.getProperty("rotation","0")));
        var origin=pos(p.getProperty("offset","0 0 0").split(" +"),0);
        boolean large=Boolean.parseBoolean(p.getProperty("large","false"));
        boolean search=p.containsKey("search");
        check(!search||"true".equals(p.getProperty("search"))&&large&&min>=1&&max<=32&&water.isBlank()
            &&!p.containsKey("pickupFloor"),"寻找地图须为 1–32 人大型干地图");
        check(!model.exact()||large&&"true".equals(p.getProperty("prebuilt"))&&rotation==net.minecraft.world.level.block.Rotation.NONE&&!p.containsKey("bounds")&&water.isBlank(),"完整投影仅支持原尺寸静态预建区");
        check(model.blocks().size()<=(model.exact()?2400000:large?1800000:65536),"比赛副本格数超限");
        Zone clip=null;
        if(p.containsKey("bounds")){
            var coords=p.getProperty("bounds").trim().split(" +");
            check(coords.length==6,"范围需要两个角点");
            clip=new Zone(Area.PICKUP,pos(coords,0),pos(coords,3));
            check(!clip.min().equals(clip.max()),"框选范围太小");
        }
        boolean prebuilt=p.containsKey("prebuilt");
        check(!prebuilt||"true".equals(p.getProperty("prebuilt")),"预建标记须为 true 或省略");
        boolean marked="marked".equals(p.getProperty("pickupFloor"));
        check(!p.containsKey("pickupFloor")||large&&marked,"pickupFloor 仅允许大型地图 marked");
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
            else check(Set.of("pool","title","author","description","template","min","max","rotation","offset","enabled","locked","large","bounds","pickupFloor","prebuilt","search","spread").contains(key),"不支持的地图字段 "+key);
        }
        check(!large||zones.stream().noneMatch(z->z.kind()==Area.PICKUP),"大型副本仅允许精确资源点");
        if(clip!=null){
            for(var point:points)check(clip.contains(point.at()),"点位超出框选范围");
            for(var zone:zones)check(clip.contains(zone.min())&&clip.contains(zone.max()),"区域超出框选范围");
        }
        var bounds=large?new Zone(Area.PICKUP,new BlockPos(-384,-190,-384),new BlockPos(384,154,384)):new Zone(Area.PICKUP,new BlockPos(-126,-120,-126),new BlockPos(126,145,126));
        var markers=new MapMarkers(points,zones).place(rotation,origin,bounds);
        var builder=new SceneBlocks.Builder(model.blocks().size());
        for(var e:model.blocks().entrySet()){
            if(clip!=null&&!clip.contains(e.getKey()))continue;
            var q=e.getKey().rotate(rotation).offset(origin);
            check(bounds.contains(q),"投影超出房间，请调整偏移");
            builder.add(q.getX(),q.getY(),q.getZ(),builder.id(e.getValue().rotate(rotation)));
        }
        if(large){
            int barrier=builder.id(Blocks.BARRIER.defaultBlockState());
            if(model.barriers()!=null)for(var pos:model.barriers().keySet()){
                if(clip!=null&&!clip.contains(pos))continue;
                var q=pos.rotate(rotation).offset(origin);
                check(bounds.contains(q),"屏障超出房间");
                builder.add(q.getX(),q.getY(),q.getZ(),barrier);
            }
        }
        var blocks=builder.build();
        if(large&&!model.exact())blocks=closeStripes(blocks);
        check(!large||blocks.size()<=(model.exact()?2400000:1800000),"含屏障的副本格数超限");
        var starts=new ArrayList<BlockPos>();
        var drops=new LinkedHashSet<BlockPos>();
        var walk=new HashSet<BlockPos>();
        var surface=large?new HashMap<BlockPos,Double>():null;
        for(var e:blocks.entrySet()){
            var q=e.getKey();
            if(large){
                var shape=e.getValue().getCollisionShape(EmptyBlockGetter.INSTANCE,q);
                if(shape.isEmpty()||obstructs(blocks,q.above())||obstructs(blocks,q.above(2)))continue;
                double h=shape.max(net.minecraft.core.Direction.Axis.Y);
                if(h<=0||h>1)continue;
                surface.put(q,h);
            }else if(blocks.containsKey(q.above())||blocks.containsKey(q.above(2)))continue;
            if(!large&&!e.getValue().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,q))continue;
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
            check(walk.contains(q)&&!blocks.containsKey(q.above())&&!blocks.containsKey(q.above(2))&&blocks.get(q).isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,q),"点位缺少承载或两格净空 "+q.toShortString());
            switch(point.kind()){
                case SPAWN->starts.add(q);
                case SPECTATOR->{check(spectator==null,"仅允许一个观战点");spectator=q;}
                case PICKUP->drops.add(q);
                default->throw new IllegalArgumentException();
            }
        }
        if(search)check(starts.size()>=max&&starts.size()<=32&&spectator!=null&&drops.isEmpty()&&devices.isEmpty(),
            "寻找地图须有足够出生点（最多 32）和一个观战点，无资源点与身份设施");
        else check(starts.size()>=max&&spectator!=null&&!drops.isEmpty(),"出生点、观战点或资源点不足");
        for(var e:devices.entrySet()){
            var q=e.getValue().target();
            check(blocks.containsKey(e.getKey())&&blocks.containsKey(q),"设施或目标不属于地图");
            if(large||prebuilt)check(e.getValue().type()!=RoomFacilities.Type.DOOR&&e.getValue().type()!=RoomFacilities.Type.TRAP,
                "预建区不支持改写方块的门和陷阱");
            switch(e.getValue().type()){
                case PASSAGE,LIFT,TRAP->check(walk.contains(q)&&!starts.contains(q)&&!drops.contains(q),"设施目标冲突");
                case DOOR->check(blocks.get(q).hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN),"目标不是可开关方块");
                default->{}
            }
        }
        var wet=MapWater.merge(blocks,water,rotation,origin,markers,drops,large);
        var dry=blocks;
        if(large&&wet!=blocks)walk.removeIf(q->wet.get(q.above())!=dry.get(q.above())||wet.get(q.above(2))!=dry.get(q.above(2)));
        var queue=new ArrayDeque<BlockPos>();
        queue.add(starts.getFirst());walk.remove(starts.getFirst());
        while(!queue.isEmpty()){
            var q=queue.remove();
            if(large){
                for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL){
                    for(int length=1;length<=4;length++){
                        var dest=q.relative(dir,length);
                        for(int dy=-2;dy<=1;dy++){
                            var step=dest.above(dy);
                            if(!walk.contains(step))continue;
                            double rise=dy+surface.get(step)-surface.get(q);
                            if(Math.abs(rise)>1.2||length==4&&rise>0)continue;
                            if(length==1){
                                if(rise>0&&obstructs(wet,q.above(3))||rise<0&&obstructs(wet,step.above(3)))continue;
                            }else if(!jump(wet,q,dir,length,dy))continue;
                            walk.remove(step);queue.add(step);
                        }
                    }
                }
                continue;
            }
            for(var n:List.of(q.north(),q.south(),q.west(),q.east()))for(int d=-1;d<=1;d++){
                var step=n.above(d);
                if(d>0&&blocks.containsKey(q.above(3))||d<0&&blocks.containsKey(n.above(2)))continue;
                if(walk.remove(step))queue.add(step);
            }
        }
        check(Collections.disjoint(walk,starts)&&Collections.disjoint(walk,drops),"出生和资源点须可步行连通 "+starts.stream().filter(walk::contains).count()+"/"+drops.stream().filter(walk::contains).count());
        if(large&&!search){
            if(spread)check(starts.size()==max,"分散点表需按优先级提供与人数上限相同的出生点");
            for(var q:starts){
                check(drops.stream().anyMatch(d->!walk.contains(d)&&d.distSqr(q)<=25),"出生点附近缺少可达金块 "+q.toShortString());
                for(var other:starts)if(!q.equals(other)){
                    long dx=q.getX()-other.getX(),dz=q.getZ()-other.getZ();
                    check(dx*dx+dz*dz>=(spread?49:400),"大型副本出生点水平间隔不足"+(spread?7:20)+"格");
                }
            }
            check(drops.size()<=96,"大型地图金块点超过 96");
            if(!marked)for(var q:drops)check(blocks.get(q).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK),"金块点必须位于金块上");
        }
        var digest=MessageDigest.getInstance("SHA-256");
        if(!water.isEmpty())digest.update(water.getBytes(UTF_8));
        digest.update(text.getBytes(UTF_8));
        var shape=MessageDigest.getInstance("SHA-256");
        if(large||prebuilt)shape.update(water.getBytes(UTF_8));
        for(var e:blocks.entrySet()){
            var line=(e.getKey().toShortString()+"="+e.getValue()+"\n").getBytes(UTF_8);
            digest.update(line);
            if(large||prebuilt)shape.update(line);
        }
        var entry=new MapVote.Entry(pool,card,min,max,HexFormat.of().formatHex(digest.digest()),Boolean.parseBoolean(p.getProperty("enabled","true")));
        return new Copy(entry,blocks,markers,List.copyOf(starts),List.copyOf(drops),spectator,Boolean.parseBoolean(p.getProperty("locked","false")),Map.copyOf(devices),wet,large,prebuilt,HexFormat.of().formatHex(shape.digest()),spread);
    }

    private static boolean obstructs(SceneBlocks blocks,BlockPos q){
        var state=blocks.get(q);
        return state!=null&&(!state.getFluidState().isEmpty()||!state.getCollisionShape(EmptyBlockGetter.INSTANCE,q).isEmpty());
    }
    private static boolean jump(SceneBlocks blocks,BlockPos q,net.minecraft.core.Direction dir,int length,int dy){
        for(int i=0;i<=length;i++){
            var column=q.relative(dir,i);
            for(int y=(i==length?dy:0)+1;y<=4;y++)if(obstructs(blocks,column.above(y)))return false;
        }
        return true;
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
