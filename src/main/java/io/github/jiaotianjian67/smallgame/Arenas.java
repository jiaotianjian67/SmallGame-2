package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.Api.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/** Owned by the server thread. Never permit a pack to choose a world or absolute coordinates. */
public final class Arenas {
    private final MinecraftServer server;
    private final Path file;
    final Scenes scenes;
    boolean idle(){return games.isEmpty()&&saved.isEmpty();}
    record Anchor(ServerLevel level,BlockPos pos){}
    ServerLevel existing(String dimension){
        var w=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(dimension)));
        if(w==null)throw new IllegalArgumentException("维度未加载");
        return w;
    }
    Anchor anchor(String kind,String game,int slot){
        if(kind.equals("hub")&&game.equals("-")&&slot==0){
            var w=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse("smallgame:winter_hub")));
            if(w!=null&&hub.contains(w)){
                var p=Objects.requireNonNull(hub.destination(),"主城出生点不可用");
                return new Anchor(w,BlockPos.containing(p.x(),p.y()-.01,p.z()));
            }
        }else if(prepared.contains(game)){
            if(kind.equals("hall")&&slot==0)return new Anchor(level(game),waitingFloor(Room.hall(game)));
            if(slot>=1&&slot<=4){
                if(kind.equals("wait"))return new Anchor(level(game),waitingFloor(new Room(game,slot)));
                if(kind.equals("arena"))return new Anchor(level(game),center(slot));
            }
        }
        throw new IllegalArgumentException("场景、游戏或房号不匹配");
    }
    final WinterHub hub;
    private final Map<String,Integer> ids = new TreeMap<>();
    private final Map<String,Integer> skyFloors=new HashMap<>();
    void catalog(Collection<Pack> packs){
        for(var pack:packs){
            int height=pack.arenaHas("landing")?64:24;
            if(!Objects.equals(skyFloors.put(pack.id(),height),height))prepared.remove(pack.id());
        }
    }
    private BlockPos lobby(Room room){
        int rise=skyFloors.getOrDefault(room.game,0);
        return room.hall||rise==0?room.lobby():room.center().above(rise);
    }
    private final Set<String> prepared = new HashSet<>();
    private Set<String> requested = Set.of();
    private final ArenaLeases<ResourceKey<net.minecraft.world.level.Level>> leases=new ArenaLeases<>();
    private final Map<Room,FieldState> games = new HashMap<>();
    private final Map<ServerLevel,Set<Long>> staticPlots=new IdentityHashMap<>();
    // Exclusive construction plots stay static until their last cleanup batch.
    private final Map<ServerLevel,it.unimi.dsi.fastutil.longs.LongOpenHashSet> contestChunks=new IdentityHashMap<>();
    void contestChunk(ServerLevel level,net.minecraft.world.level.ChunkPos pos,boolean hold){
        long key=plotKey(pos.getMinBlockX(),pos.getMinBlockZ());
        if(hold)contestChunks.computeIfAbsent(level,k->new it.unimi.dsi.fastutil.longs.LongOpenHashSet()).add(key);
        else{
            var set=contestChunks.get(level);
            if(set!=null&&set.remove(key)&&set.isEmpty())contestChunks.remove(level);
        }
    }
    private static long plotKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    void markStatic(ServerLevel world,BlockPos plot){
        var plots=staticPlots.computeIfAbsent(world,k->new HashSet<>());
        for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++)
            plots.add(plotKey((plot.getX()>>9)+dx,(plot.getZ()>>9)+dz));
    }
    boolean frozenPlot(ServerLevel level,int x,int z){
        var plots=staticPlots.get(level);
        return plots!=null&&plots.contains(plotKey(x>>9,z>>9));
    }
    boolean staticChunk(ServerLevel level,int x,int z){
        var held=contestChunks.get(level);
        if(held!=null&&held.contains(plotKey(x&~15,z&~15)))return true;
        var plots=staticPlots.get(level);
        if(plots!=null&&plots.contains(plotKey(x>>9,z>>9)))return true;
        for(var field:games.values())if(field.world==level&&field.copies!=null
            &&Math.abs(x-field.center.getX())<=384&&Math.abs(z-field.center.getZ())<=384)return true;
        return false;
    }
    private final Map<UUID,Snapshot> saved = new HashMap<>();
    private final Map<UUID,Room> waiting = new HashMap<>();
    static final int DEFAULT_CAPACITY=32;
    private int capacity = DEFAULT_CAPACITY;
    private boolean enabled;
    private final Map<String,HallLayout> halls=new HashMap<>();
    HallLayout layout(String game){return halls.get(game);}
    private BlockPos waitingFloor(Room room){
        var layout=room.hall?layout(room.game):null;
        if(layout!=null)return layout.spawn();
        return scenes.rules.waiting(room.game,room.slot,lobby(room));
    }
    private boolean overworldRain;
    private String problem;

    static boolean canShift(SceneBlocks map){
        return map.bounds!=null&&map.bounds.low().getZ()>=-35&&map.bounds.high().getZ()<=54;
    }
    static BlockPos largeCenter(int slot){return new BlockPos(slot*1024,160,2048);}
    static BlockPos center(int slot){return new BlockPos(512 * slot,160,0);}
    private record Room(String game,int slot,boolean hall) {
        Room(String game,int slot){this(game,slot,false);}
        Room {
            if (hall ? slot!=0 : slot < 1 || slot > 4) throw new IllegalArgumentException("房号越界");
        }
        static Room hall(String game){return new Room(game,0,true);}
        BlockPos center() { return Arenas.center(slot); }
        BlockPos lobby() { return center().offset(0, 6, -40); }
    }

    public Arenas(MinecraftServer server, Path root) {
        this.server = server;
        hub=new WinterHub(server,root);
        overworldRain = server.overworld().isRaining();
        file = server.getWorldPath(LevelResource.ROOT).resolve("smallgame-arenas.properties");
        scenes=new Scenes(server,this,file.resolveSibling("smallgame"));
        try {
            Path config = root.resolve("dimensions.properties");
            Files.createDirectories(root);
            if (!Files.exists(config)) Files.writeString(config, "capacity="+DEFAULT_CAPACITY+"\n", StandardOpenOption.CREATE_NEW);
            Properties limits = read(config);
            capacity = capacity(limits);
            if (Files.exists(file)) {
                Properties p = read(file);
                for (String k : p.stringPropertyNames()) {
                    if (!k.startsWith("game.")) continue;
                    int n = Integer.parseInt(p.getProperty(k));
                    if (n < 1 || n > 64 || ids.containsValue(n)) throw new IllegalArgumentException("重复或越界的维度映射");
                    ids.put(k.substring(5), n);
                }
                Path layoutFile=root.resolve("hall-layout.properties");
                if(Files.isRegularFile(layoutFile)){
                    Properties hallConfig=read(layoutFile);
                    var layout=HallLayout.parse(hallConfig);
                    ids.forEach((game,id)->{
                        if(id.toString().equals(hallConfig.getProperty("game."+game)))halls.put(game,layout);
                    });
                }
                enabled = Boolean.parseBoolean(p.getProperty("enabled"));
            }
        } catch (Exception ex) { problem = "场地配置错误：" + ex.getMessage(); }
    }

    static int capacity(Properties limits) {
        String value=limits.getProperty("capacity","").strip();
        try {
            int result=Integer.parseInt(value);
            if(result>=1 && result<=64)return result;
        } catch(NumberFormatException ignored) { }
        throw new IllegalArgumentException("capacity 须在 1 到 64");
    }

    private static Properties read(Path path) throws IOException {
        Properties p = new Properties();
        try (var in = Files.newInputStream(path)) { p.load(in); }
        return p;
    }

    private void save() throws IOException {
        Properties p = new Properties();
        ids.forEach((id,n) -> p.setProperty("game." + id, n.toString()));
        p.setProperty("enabled", Boolean.toString(enabled));
        Path tmp = Files.createTempFile(file.getParent(), "smallgame-", ".tmp");
        try (var out = Files.newOutputStream(tmp)) { p.store(out, "SmallGame dimension bindings"); }
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private ServerLevel dimension(int n) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse("smallgame:arena_" + n)));
    }

    boolean matches(String game,String dimension){
        return ids.containsKey(game)&&dimension.equals("smallgame:arena_"+ids.get(game));
    }
    int binding(String game){return ids.getOrDefault(game,0);}
    ServerLevel level(String id) {
        return Objects.requireNonNull(dimension(ids.get(id)), "维度未加载");
    }

    public String init() {
        if (problem != null) return problem;
        if (dimension(1) == null) return "未找到预注册维度，请检查数据包并重启";
        enabled = true;
        return bind(requested);
    }

    public boolean available(String game) { return !scenes.locked() && problem == null && enabled && prepared.contains(game); }

    public String bind(Set<String> active) {
        requested = Set.copyOf(active);
        if (problem != null) return problem;
        if (!enabled) return "尚未启用场地，请由管理员初始化";
        List<String> errors = new ArrayList<>();
        for (String id : new TreeSet<>(active)) {
            if (ids.containsKey(id)) continue;
            for (int n=1;n<=capacity;n++) {
                if (!ids.containsValue(n) && dimension(n) != null) { ids.put(id,n); break; }
            }
        }
        try { save(); }
        catch (IOException ex) { return problem = "无法保存维度映射：" + ex.getMessage(); }
        for (String id : active) {
            if (prepared.contains(id)) continue;
            Integer n = ids.get(id);
            if (n == null || n > capacity || dimension(n) == null) {
                errors.add(id + " 缺少维度，请扩容并重启");
                continue;
            }
            try {
                prepare(id);
                prepared.add(id);
            } catch (RuntimeException ex) { errors.add(id + " " + ex.getMessage()); }
        }
        return "已启用 " + prepared.size() + " 个游戏维度，每个 4 间房。" + String.join("；", errors);
    }

    static void check(ServerLevel level, BlockPos b) {
        if (!level.isInWorldBounds(b) || !level.getWorldBorder().isWithinBounds(b))
            throw new IllegalStateException("越过世界边界 " + b);
    }

    // A copied structure must not run placement logic (e.g. carved pumpkin golem scans).
    static final int COPY_FLAGS=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE;
    static void put(ServerLevel level, BlockPos b, BlockState state) {
        put(level,b,state,Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
    static void put(ServerLevel level, BlockPos b, BlockState state,int flags) {
        if (level.getBlockState(b) == state) return;
        if (!level.setBlock(b, state, flags)
                || level.getBlockState(b) != state) throw new IllegalStateException("写入失败 " + b);
    }

    // Preflight the shared hall and four waiting platforms before modifying any. Never replace foreign blocks.
    private boolean retireDeck(ServerLevel world,Room room,int dimension){
        var center=room.lobby();
        if(world.players().stream().anyMatch(p->p.blockPosition().closerThan(center,12)))return false;
        boolean current=true,old=true;
        var occupied=new ArrayList<BlockPos>();
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)for(int h=0;h<=4;h++){
            var pos=center.offset(x,h,z);
            var state=world.getBlockState(pos);
            current&=state==HallDesign.tile(dimension,room.slot,x,z,h).defaultBlockState();
            old&=state==HallDesign.legacy(room.slot,x,z,h).defaultBlockState();
            if(!current&&!old)return false;
            if(!state.isAir())occupied.add(pos);
        }
        for(var pos:occupied)put(world,pos,Blocks.AIR.defaultBlockState());
        return true;
    }
    private void prepare(String game) {
        ServerLevel world = level(game);
        Map<BlockPos,BlockState> plan = new LinkedHashMap<>(), legacy = new HashMap<>();
        for (int slot=0;slot<=4;slot++) {
            if(slot==0&&layout(game)!=null)continue;
            Room room = slot==0?Room.hall(game):new Room(game,slot);
            check(world,room.center().offset(-12,-96,-12));
            check(world,room.center().offset(12,4,12));
            boolean sky=!room.hall&&skyFloors.getOrDefault(game,0)>0;
            int radius=sky?7:5;
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                BlockPos floor = lobby(room).offset(x,0,z);
                for(int h=0;h<=(sky?6:4);h++){
                    if(sky){
                        plan.put(floor.above(h),HallDesign.sky(ids.get(game),x,z,h).defaultBlockState());
                        if(Math.max(Math.abs(x),Math.abs(z))<=5)
                            legacy.put(floor.above(h),HallDesign.deck(x,z,h).defaultBlockState());
                        continue;
                    }
                    plan.put(floor.above(h),HallDesign.tile(ids.get(game),slot,x,z,h).defaultBlockState());
                    legacy.put(floor.above(h),HallDesign.legacy(slot,x,z,h).defaultBlockState());
                }
            }
        }
        plan.forEach((p,s) -> {
            check(world,p);
            var existing = world.getBlockState(p);
            if (!existing.isAir() && existing != s && existing != legacy.get(p)) throw new IllegalStateException("准备区被占用 " + p);
        });
        plan.forEach((p,s) -> put(world,p,s));
        int retired=0;
        for(int slot=1;slot<=4;slot++){
            Room room=new Room(game,slot);
            if(!waitingFloor(room).equals(lobby(room))||lobby(room).equals(room.lobby()))continue;
            if(retireDeck(world,room,ids.get(game)))retired++;
        }
        if(retired>0)SmallGame.LOG.info("Retired side platforms {} {}",game,retired);
        // Existing platforms may span chunks saved with incomplete sky or block lighting.
        var lighting=world.getChunkSource().getLightEngine();
        plan.keySet().stream().map(net.minecraft.world.level.ChunkPos::containing).distinct()
            .forEach(lighting::propagateLightSources);
        plan.keySet().forEach(lighting::checkBlock);
    }

    static BlockState material(String block,net.minecraft.world.level.BlockGetter world,BlockPos b){
        String name=block.startsWith("ladder:")?"ladder":block;
        if(!SupplyRuntime.solid(name)||!name.matches("[a-z_]+")||name.equals("water_bucket"))return null;
        var state=BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState();
        if(state.isAir()||state.hasBlockEntity())return null;
        if(state.is(Blocks.LADDER)){
            if(!block.startsWith("ladder:"))return null;
            var direction=net.minecraft.core.Direction.byName(block.substring(7).toLowerCase(Locale.ROOT));
            if(direction==null||!direction.getAxis().isHorizontal())return null;
            state=state.setValue(LadderBlock.FACING,direction);
            return world instanceof net.minecraft.world.level.LevelReader level&&state.canSurvive(level,b)?state:null;
        }
        if(state.is(Blocks.ICE))state=Blocks.PACKED_ICE.defaultBlockState();
        if(name.endsWith("_leaves"))state=state.setValue(LeavesBlock.PERSISTENT,true);
        return state.is(Blocks.COBWEB)||state.is(Blocks.HONEY_BLOCK)||state.isCollisionShapeFullBlock(world,b)?state:null;
    }
    boolean lavaFloor(ServerLevel world,BlockPos pos){
        for(var f:games.values()){
            if(f.world!=world||!f.board.pillars()||pos.getY()!=f.center.getY()-25)continue;
            var cell=new Pos(pos.getX()-f.center.getX(),-25,pos.getZ()-f.center.getZ());
            if("minecraft:lava".equals(f.board.cells().get(cell)))return true;
        }
        return false;
    }
    boolean fluid(ServerLevel w,BlockPos origin,BlockPos target,BlockState next,long now){
        for(var f:games.values()){
            if(f.world==w&&f.board.footprint().equals("template")){
                var state=f.border.get(origin.subtract(f.center));
                if(state!=null&&state.is(Blocks.WATER))return true;
            }
            if(f.world!=w||f.ledger==null||f.ledger.water.isEmpty())continue;
            var a=origin.subtract(f.center);
            var from=new Pos(a.getX(),a.getY(),a.getZ());
            if(!f.ledger.water.contains(from))continue;
            if(!f.live||!f.built)return true;
            var b=target.subtract(f.center);
            int depth=next.isAir()?-1:next.getValue(net.minecraft.world.level.block.LiquidBlock.LEVEL);
            if(!f.ledger.liquid(from,new Pos(b.getX(),b.getY(),b.getZ()),depth,now)
                    &&(origin.equals(target)||f.ledger.water.size()<128&&f.ledger.cells.size()<4096&&f.ledger.busy(now)))
                f.schedule(origin);
            return true;
        }
        return false;
    }
    private static final class FieldState implements Effects,BuildLedger.World {
        private final ArenaJournal journal;
        private SceneRules.Rule area;
        private BlockPos waitingFloor,trimConflict;
        private Map<BlockPos,BlockState> border=Map.of();
        private Iterator<Map.Entry<BlockPos,BlockState>> borderScan;
        private Iterator<Map.Entry<BlockPos,BlockState>> borderBuild;
        private final Deque<BlockPos> trim=new ArrayDeque<>();
        private void checkTrim(BlockPos pos){
            if(area!=null&&!SceneRules.contains(area,pos))throw new IllegalArgumentException("比赛区域未覆盖包边 "+pos.toShortString());
            check(world,pos);
            if(Math.abs(pos.getX()-waitingFloor.getX())<=7&&Math.abs(pos.getZ()-waitingFloor.getZ())<=7
                    &&pos.getY()>=waitingFloor.getY()&&pos.getY()<=waitingFloor.getY()+6)
                throw new IllegalArgumentException("包边侵入等待区 "+pos.toShortString());
            if(before(pos)!=Blocks.AIR.defaultBlockState()||
                    !world.players().isEmpty()&&!world.getEntitiesOfClass(ServerPlayer.class,new net.minecraft.world.phys.AABB(pos)).isEmpty())
                throw new IllegalArgumentException("包边位置被占用 "+pos.toShortString());
        }
        private void within(BlockPos b){
            if(area!=null&&!SceneRules.contains(area,b))throw new IllegalStateException("写入超出比赛区域");
        }
        private RoomSurface<BlockPos,BlockState> surface;
        private boolean parked,retiring;
        private BlockState before(BlockPos b){
            var state=world.getBlockState(b);
            return surface==null?state:surface.original(b,state);
        }
        private void write(BlockPos b,BlockState state){
            within(b);
            journal.before(world,b,state);
            Arenas.put(world,b,state,COPY_FLAGS);
        }
        private void put(ServerLevel level,BlockPos b,BlockState state){
            if(surface!=null){
                surface.put(b.immutable(),world.getBlockState(b),state,!built,this::write);
                return;
            }
            within(b);
            journal.before(level,b,state);
            Arenas.put(level,b,state);
        }
        private boolean drain(RoomSurface.Phase phase,int budget){
            return surface.drain(phase,budget,world::getBlockState,this::write);
        }
        final ServerLevel world;
        final ArenaLeases.Lease<ResourceKey<net.minecraft.world.level.Level>> lease;
        private BlockPos center;
        private boolean shifted;
        final Map<Pos,BlockState> originals = new LinkedHashMap<>();
        final Map<Pos,BlockState> supports = new HashMap<>();
        final Map<Pos,BlockState> bases = new HashMap<>();
        final Map<Pos,BlockState> expected;
        final Map<String,BlockState> palette = new HashMap<>();
        final Board board;
        final Cover cover;
        final BlockState support;
        final Iterator<Map.Entry<Pos,String>> scan;
        final Map<UUID,Long> heard = new HashMap<>();
        final Set<UUID> participants = new HashSet<>();
        final List<BlockPos> removedPairs=new ArrayList<>();
        record Removed(long due,List<BlockPos> positions){}
        final Deque<Removed> recentRemovals=new ArrayDeque<>();
        final Deque<Pos> placed = new ArrayDeque<>();
        Iterator<Map.Entry<Pos,String>> build;
        final Deque<Pos> rails=new ArrayDeque<>();
        final Map<Pos,BlockState> railOriginals=new HashMap<>();
        final Deque<Pos> installedRails=new ArrayDeque<>();
        int areaIndex;
        boolean live = true, built;

        FieldState(ArenaJournal journal,ServerLevel world, BlockPos center, Board board, Cover cover,Set<String> variants,
                   ArenaLeases.Lease<ResourceKey<net.minecraft.world.level.Level>> lease) {
            this.journal=journal;this.lease=lease;
            this.cover=cover;
            support=(cover==null?Blocks.TNT:Blocks.SNOW_BLOCK).defaultBlockState();
            this.world = world;
            this.center = center;
            this.board = board;
            ArenaGeometry.validate(board);
            expected = board.layers()==1 && board.underlay().isEmpty() ? new HashMap<>() : null;
            palette.put("minecraft:air", Blocks.AIR.defaultBlockState());
            for(String key:variants){
                var block=BuiltInRegistries.BLOCK.getValue(Identifier.parse(key));
                if(block==Blocks.AIR||block.defaultBlockState().hasBlockEntity()
                    ||!block.defaultBlockState().isCollisionShapeFullBlock(world,center))
                    throw new IllegalArgumentException("不支持的回合材质 "+key);
                palette.put(key,block.defaultBlockState());
            }
            if (cover!=null ? !board.underlay().equals("minecraft:snow_block") :
                    !board.underlay().isEmpty() && !board.underlay().equals("tnt"))
                throw new IllegalArgumentException("未知底层");
            scan=board.cells().entrySet().iterator();
        }
        // Check the fall corridor too. The extra ring covers cells touched by a player's hitbox.
        boolean checkMargin(int reads) {
            if(board.radius()==0)return true;
            int limit=board.radius()+board.outerMargin()+(board.innerMargin()>0?1:2), diameter=2*limit+1;
            int height=(board.layers()-1)*board.spacing()+8;
            int end=diameter*diameter*height;
            while(areaIndex<end && reads-->0) {
                int column=areaIndex/height;
                int x=column%diameter-limit,z=column/diameter-limit,offset=areaIndex%height;
                int skip=ArenaGeometry.marginSkip(board,x,z,limit,height,offset);
                if(skip>0){
                    int count=Math.min(skip,reads+1);
                    areaIndex+=count;reads-=count-1;
                    continue;
                }
                areaIndex++;
                int y=4-offset;
                if(board.innerMargin()>0&&y>0&&ArenaGeometry.rail(x,z,ArenaGeometry.playRadius(board))){
                    var pos=new Pos(x,y,z);
                    var rail=at(pos);
                    within(rail);check(world,rail);
                    if(!before(rail).isAir())throw new IllegalStateException("护栏位置非空");
                    rails.addLast(pos);
                    if(ArenaGeometry.tile(x,z,board.radius()))continue;
                }
                BlockPos b=center.offset(x,y,z);
                check(world,b);
                if(!before(b).isAir())throw new IllegalStateException("场地外沿非空 "+b);
            }
            return areaIndex==end;
        }
        void inspect(Map.Entry<Pos,String> cell) {
            Pos p = cell.getKey();
            if (!ArenaGeometry.contains(board,p)) throw new IllegalArgumentException("相对坐标越界");
            BlockPos b = at(p);
            within(b);check(world,b);
            BlockState old = before(b);
            if (!old.isAir()) throw new IllegalStateException("场地非空 " + b);
            originals.put(p,old);
            if (!board.underlay().isEmpty()) {
                within(b.below());check(world,b.below());
                var support = before(b.below());
                if (!support.isAir() || world.hasNeighborSignal(b.below()))
                    throw new IllegalStateException("底层非空或存在红石信号 " + b.below());
                supports.put(p,support);
                if(cover!=null && cover.hasBase()){
                    BlockPos base=b.below(2);
                    within(base);check(world,base);
                    var original=before(base);
                    if(!original.isAir() || world.hasNeighborSignal(base))
                        throw new IllegalStateException("托底非空或存在红石信号 "+base);
                    bases.put(p,original);
                }
            }
            palette.computeIfAbsent(cell.getValue(), name -> {
                if(board.pillars()&&p.y()==-25&&name.equals("minecraft:lava"))return Blocks.LAVA.defaultBlockState();
                if(cover!=null && name.equals("minecraft:snow"))return Blocks.SNOW.defaultBlockState();
                var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(name));
                if (block == null || block == Blocks.AIR || block.defaultBlockState().hasBlockEntity()
                        || !block.defaultBlockState().isCollisionShapeFullBlock(world, b))
                    throw new IllegalArgumentException("非法地板 " + name);
                return block.defaultBlockState();
            });
            int clear=p.y()==0?4:board.spacing()-1;
            if(cover!=null&&cover.initial(p)>0){
                clear=cover.initial(p)+3;
                within(b.above(cover.initial(p)));
                check(world,b.above(clear));
            }
            if(!board.starts().isEmpty()&&board.starts().getFirst().y()>=30){
                clear=board.starts().getFirst().y()+5-p.y();
                check(world,b.above(clear));
            }
            for(int i=1;i<=clear;i++)
                if (!before(b.above(i)).isAir()) throw new IllegalStateException("场地净空不足 " + b);
        }
        private CopyJournal copies;
        private boolean permanent;
        private MapLibrary.Copy searchMap;
        private BlockPos deck;
        private BlockPos deckOffset;
        private boolean legacyDeck;
        private List<Prebuilt.Change> deckChanges;
        private int deckCursor;
        private boolean prepareDeck(int budget){
            if(deckChanges==null){
                recoverDeck(world,center.offset(deckOffset));
                deckChanges=Prebuilt.transition((SceneBlocks)border,deckOffset,legacyDeck,pos->before(center.offset(pos)));
            }
            while(deckCursor<deckChanges.size()&&budget-->0){
                var change=deckChanges.get(deckCursor);
                var pos=center.offset(change.pos());
                var state=before(pos);
                if(change.install()?!state.isAir():!state.is(Blocks.BARRIER))throw new IllegalStateException("准备平台被改动");
                Arenas.put(world,pos,(change.install()?Blocks.BARRIER:Blocks.AIR).defaultBlockState(),COPY_FLAGS);
                deckCursor++;
            }
            return deckCursor==deckChanges.size();
        }
        private int checkedStarts;
        // A permanent plot may be entirely cold. Queue FULL loads ahead of validation,
        // keeping the deck and spawns resident until player tickets take over.
        private static final TicketType ARRIVAL=new TicketType(1200L,TicketType.FLAG_LOADING);
        private List<net.minecraft.world.level.ChunkPos> arrivals;
        private int requestedChunks,readyChunks,arrivalAge;
        private boolean warmArrival(){
            if(arrivals==null){
                var keys=new LinkedHashSet<net.minecraft.world.level.ChunkPos>();
                var base=center.offset(deckOffset);
                for(int x:new int[]{-7,7})for(int z:new int[]{-7,7})
                    keys.add(net.minecraft.world.level.ChunkPos.containing(base.offset(x,0,z)));
                for(var p:board.starts())keys.add(net.minecraft.world.level.ChunkPos.containing(at(p)));
                arrivals=List.copyOf(keys);
            }
            if(++arrivalAge>400)throw new IllegalArgumentException("预建区加载超时");
            int end=Math.min(arrivals.size(),Math.min(requestedChunks+2,readyChunks+6));
            while(requestedChunks<end)world.getChunkSource().addTicketWithRadius(ARRIVAL,arrivals.get(requestedChunks++),0);
            while(readyChunks<requestedChunks){
                var key=arrivals.get(readyChunks);
                if(world.getChunkSource().getChunkNow(key.x(),key.z())==null)break;
                readyChunks++;
            }
            return readyChunks==arrivals.size();
        }
        private void releaseArrival(){
            while(requestedChunks>0)world.getChunkSource().removeTicketWithRadius(ARRIVAL,arrivals.get(--requestedChunks),0);
            arrivals=null;
        }
        private int scanned,written;
        private boolean largeStep(int budget){
            var map=(SceneBlocks)border;
            long until=System.nanoTime()+6_000_000;
            int max=Math.min(map.size(),scanned+Math.min(16384,budget*8));
            while(scanned<max){
                checkTrim(map.at(scanned++,center));
                if((scanned&127)==0&&System.nanoTime()>=until)return false;
            }
            if(scanned<map.size())return false;
            while(written<map.size()&&budget>0){
                int end=Math.min(map.size(),written+Math.min(512,budget));
                for(int i=written;i<end;i++)checkTrim(map.at(i,center));
                try{copies.before(world.dimension().identifier().toString(),center,map,written,end);}
                catch(IOException ex){throw new UncheckedIOException(ex);}
                while(written<end){
                    int i=written++;budget--;
                    Arenas.put(world,map.at(i,center),map.state(i),COPY_FLAGS);
                }
                if(System.nanoTime()>=until)break;
            }
            return built=written==map.size();
        }
        private boolean largeClear(int budget){
            var map=(SceneBlocks)border;
            long until=System.nanoTime()+6_000_000;
            live=false;
            while(written>0&&budget-->0){
                int i=written-1;
                var pos=map.at(i,center);
                var state=world.getBlockState(pos);
                if(state==map.state(i))Arenas.put(world,pos,Blocks.AIR.defaultBlockState());
                else if(!state.isAir())trimConflict=pos;
                written--;
                if((written&127)==0&&System.nanoTime()>=until)return false;
            }
            if(written==0&&trimConflict!=null)throw new IllegalStateException("保留副本内外来修改 "+trimConflict.toShortString());
            return written==0;
        }
        private Map.Entry<Pos,String> pending;
        boolean advance(int budget,int elapsed) {
            if (!live) throw new IllegalStateException("场地正在清理");
            if (built) return true;
            if(retiring)return built=drain(RoomSurface.Phase.RETIRE,budget);
            if(permanent){
                if(!warmArrival())return false;
                int end=Math.min(board.starts().size(),checkedStarts+Math.min(4,Math.max(1,budget/3)));
                while(checkedStarts<end){
                    var p=board.starts().get(checkedStarts++);
                    if(!safeSpawn(p)||before(at(p))!=border.get(new BlockPos(p.x(),p.y(),p.z())))
                        throw new IllegalArgumentException("预建区出生点不匹配，请检查区域文件");
                }
                return built=checkedStarts==board.starts().size()&&prepareDeck(budget);
            }
            if(copies!=null)return largeStep(budget);
            if (build==null) {
                if(!checkMargin(Math.min(65536,budget)*16))return false;
                int remaining=budget;
                while(remaining-->0 && scan.hasNext()) inspect(scan.next());
                if(scan.hasNext())return false;
                if(!border.isEmpty()){
                    if(borderScan==null)borderScan=border.entrySet().iterator();
                    while(remaining-->0&&borderScan.hasNext()){
                        var pos=center.offset(borderScan.next().getKey());
                        if(!shifted&&area==null&&board.footprint().equals("template")&&border instanceof SceneBlocks map
                                &&canShift(map)&&!before(pos).isAir()){
                            // No writes have begun. Recheck the entire copy in the same lease, with the same tick budget.
                            center=center.offset(0,0,72);
                            shifted=true;
                            borderScan=border.entrySet().iterator();
                            SmallGame.LOG.info("Map copy shifted +72 Z to avoid occupied block {}",pos.toShortString());
                            return false;
                        }
                        checkTrim(pos);
                    }
                    if(borderScan.hasNext())return false;
                    borderBuild=border.entrySet().iterator();
                }
                build=board.cells().entrySet().iterator();
            }
            int cost=columnCost();
            while(borderBuild!=null&&borderBuild.hasNext()&&budget>0){
                var entry=borderBuild.next();
                var block=center.offset(entry.getKey());
                checkTrim(block);
                trim.addLast(entry.getKey());
                within(block);
                if(surface!=null)put(world,block,entry.getValue());
                else write(block,entry.getValue());
                budget--;
            }
            if(borderBuild!=null&&borderBuild.hasNext())return false;
            // Invisible rails consume spare capacity throughout the build, not after the last column.
            int target=placementTarget(board.cells().size(),0,elapsed);
            while(placed.size()<target&&(pending!=null||build.hasNext())){
                if(pending==null)pending=build.next();
                var entry=pending;
                Pos p=entry.getKey();
                int extra=cover==null?0:cover.initial(p);
                if(budget<cost+extra)break;
                budget-=cost+extra;
                pending=null;
                BlockPos b=at(p);
                if(before(b)!=originals.get(p) || supports.containsKey(p)
                        && (before(b.below())!=supports.get(p) || world.hasNeighborSignal(b.below()))
                        || bases.containsKey(p) && (before(b.below(2))!=bases.get(p)
                        || world.hasNeighborSignal(b.below(2))))
                    throw new IllegalStateException("建场期间位置遭修改 "+b);
                placed.addLast(p);
                if(cover!=null&&cover.layers(p)==0)continue;
                block(p,entry.getValue());
                for(int h=1;h<=extra;h++)put(world,b.above(h),column(p,cover.layers(p),-h));
            }
            // The floor and its temporary collision ring share the same write allowance.
            while(budget-->0&&!rails.isEmpty()){
                var pos=rails.removeFirst();
                var block=at(pos);
                var old=before(block);
                if(!old.isAir())throw new IllegalStateException("护栏位置遭修改");
                railOriginals.put(pos,old);
                installedRails.addLast(pos);
                put(world,block,Blocks.BARRIER.defaultBlockState());
            }
            if(pending!=null||build.hasNext())return false;
            if(!rails.isEmpty())return false;
            if(surface!=null){
                retiring=true;
                if(budget<=0)return false;
                return built=drain(RoomSurface.Phase.RETIRE,budget);
            }
            return built=true;
        }
        int columnCost(){return bases.isEmpty()?(supports.isEmpty()?1:2):3;}
        boolean clean(int budget) {
            if(surface!=null){
                live=false;
                return drain(RoomSurface.Phase.RELEASE,budget);
            }
            if(permanent){
                for(var pin:List.copyOf(platforms)){
                    if(budget--<=0)return false;
                    erase(pin);platforms.remove(pin);altered.remove(pin);
                }
                live=false;
                if(deckChanges!=null&&deckCursor<deckChanges.size()){
                    while(deckCursor>0&&budget-->0){
                        var change=deckChanges.get(deckCursor-1);
                        var pos=center.offset(change.pos());
                        if(change.install()?!before(pos).is(Blocks.BARRIER):!before(pos).isAir())
                            throw new IllegalStateException("准备平台恢复冲突");
                        Arenas.put(world,pos,(change.install()?Blocks.AIR:Blocks.BARRIER).defaultBlockState(),COPY_FLAGS);
                        deckCursor--;
                    }
                    return deckCursor==0;
                }
                return true;
            }
            if(copies!=null)return largeClear(budget);
            budget=Math.min(budget,cleanLimit(board));
            live=false;
            if(!trim.isEmpty())budget=ArenaBorder.clear(trim,border,budget,
                p->world.getBlockState(center.offset(p)),p->put(world,center.offset(p),Blocks.AIR.defaultBlockState()),
                p->trimConflict=center.offset(p));
            while(budget>0&&!installedRails.isEmpty()){
                var pos=installedRails.getLast();
                var block=at(pos);
                var state=world.getBlockState(block);
                if(!state.is(Blocks.BARRIER)&&state!=railOriginals.get(pos))throw new IllegalStateException("护栏遭修改");
                put(world,block,railOriginals.get(pos));
                installedRails.removeLast();
                budget--;
            }
            int cost=columnCost();
            while(budget>=cost && !placed.isEmpty()) {
                Pos p=placed.getLast();
                BlockPos b=at(p);
                int extra=cover==null?0:cover.height(p);
                if(budget<cost+extra)break;
                checkOwned(p,b);
                for(int h=extra;h>0;h--)put(world,b.above(h),Blocks.AIR.defaultBlockState());
                budget-=extra;
                put(world,b,originals.get(p));
                if(supports.containsKey(p))put(world,b.below(),supports.get(p));
                if(bases.containsKey(p))put(world,b.below(2),bases.get(p));
                placed.removeLast();
                budget-=cost;
            }
            if(!trim.isEmpty()||!installedRails.isEmpty()||!placed.isEmpty())return false;
            if(trimConflict!=null)throw new IllegalStateException("已保留外来包边方块并清理其他格 "+trimConflict.toShortString());
            return true;
        }
        @Override public void till(UUID seat,Pos pos){
            require(pos);
            long tick=world.getGameTime();
            if(!participants.contains(seat)||heard.getOrDefault(seat,Long.MIN_VALUE)==tick)return;
            var p=world.getServer().getPlayerList().getPlayer(seat);
            if(p==null||p.level()!=world||p.isSpectator())return;
            var b=at(pos);
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.HOE_TILL),
                net.minecraft.sounds.SoundSource.BLOCKS,b.getX()+.5,b.getY()+1,b.getZ()+.5,1f,1f,tick));
            heard.put(seat,tick);
            Feel.personal(p,Feel.Event.SCORE,"§a✓ 已涂色");
        }
        @Override public void sound(Pos pos,String sound) {
            require(pos);
            if(!"minecraft:entity.tnt.primed".equals(sound))throw new IllegalArgumentException("音效未声明");
            BlockPos b=at(pos);
            long tick=world.getGameTime();
            var packet=new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.TNT_PRIMED),
                net.minecraft.sounds.SoundSource.BLOCKS,b.getX()+.5,b.getY()+1,b.getZ()+.5,.6f,1f,tick);
            for(UUID id:participants) {
                if(heard.getOrDefault(id,Long.MIN_VALUE)==tick)continue;
                var player=world.getServer().getPlayerList().getPlayer(id);
                if(player!=null && player.level()==world && player.distanceToSqr(b.getX()+.5,b.getY()+1,b.getZ()+.5)<=256) {
                    player.connection.send(packet);
                    heard.put(id,tick);
                }
            }
        }
        private BuildLedger ledger;
        public void attach(BuildLedger value){ledger=value;}
        public boolean wettable(Pos p){
            var b=at(p);
            return live&&built&&(area==null||SceneRules.contains(area,b))&&world.hasChunkAt(b)
                &&world.getWorldBorder().isWithinBounds(b)&&world.getBlockState(b).isAir();
        }
        public void water(Pos p,int depth){
            var b=at(p);
            var state=Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,depth);
            if(expected.containsKey(p))checkOwned(p,b);
            else {originals.put(p,world.getBlockState(b));placed.addLast(p);}
            expected.put(p,state);
            put(world,b,state);
            wake(b);
        }
        private void wake(BlockPos b){
            for(var d:net.minecraft.core.Direction.values())schedule(b.relative(d));
            schedule(b);
        }
        private void schedule(BlockPos b){
            var fluid=world.getFluidState(b);
            if(!fluid.isEmpty())world.scheduleTick(b,fluid.getType(),fluid.getType().getTickDelay(world));
        }
        public void dry(Pos p){erase(p);}
        public boolean empty(Pos p){
            BlockPos b=at(p);
            return live&&built&&(area==null||SceneRules.contains(area,b))&&world.hasChunkAt(b)&&world.getWorldBorder().isWithinBounds(b)
                &&world.getBlockState(b).isAir()&&world.getEntities((net.minecraft.world.entity.Entity)null,new net.minecraft.world.phys.AABB(b),
                    entity->!entity.isSpectator()&&entity.isAlive()).isEmpty();
        }
        public boolean accepts(Pos p,String block){return material(block,world,at(p))!=null;}
        public void place(Pos p,String block){
            if(!empty(p))throw new IllegalStateException("搭建位置已变化");
            var b=at(p);
            var state=Objects.requireNonNull(material(block,world,b),"搭建预检后材料变化");
            originals.put(p,world.getBlockState(b));placed.addLast(p);
            expected.put(p,state);
            put(world,b,state);
        }
        public void erase(Pos p){
            var b=at(p);
            checkOwned(p,b);
            put(world,b,originals.get(p));
            expected.remove(p);placed.remove(p);originals.remove(p);
            if(ledger!=null&&!ledger.water.isEmpty())wake(b);
        }
        BlockPos at(Pos p) { return center.offset(p.x(),p.y(),p.z()); }
        void require(Pos p) {
            if (!live || !originals.containsKey(p)) throw new IllegalStateException("无效场地写入");
        }
        private final Set<Pos> altered=new HashSet<>();
        private final Set<Pos> platforms=new HashSet<>();
        @Override public boolean support(Pos p,boolean add){
            if(!live||!built||expected==null)return false;
            if(searchMap==null){
                if(p.y()!=1||!board.cells().containsKey(new Pos(p.x(),0,p.z())))return false;
            }else if(add){
                var floor=new BlockPos(p.x(),p.y()-1,p.z());
                var state=searchMap.blocks().get(floor);
                if(state==null||!searchMap.allowsFoot(floor)||!state.isCollisionShapeFullBlock(world,at(p).below())
                    ||world.getBlockState(at(p).below())!=state)return false;
            }
            BlockPos b=at(p);
            if(area!=null&&!SceneRules.contains(area,b))return false;
            if(!add){
                if(!platforms.contains(p))return false;
                erase(p);platforms.remove(p);altered.remove(p);
                return true;
            }
            if(platforms.size()>=16||originals.containsKey(p)||!world.getBlockState(b).isAir())return false;
            var state=Blocks.BARRIER.defaultBlockState();
            originals.put(p,world.getBlockState(b));
            placed.addLast(p);expected.put(p,state);altered.add(p);platforms.add(p);
            put(world,b,state);
            return true;
        }
        @Override public boolean terrain(Pos p,boolean raise){
            if(!built||!live||p.y()!=0||expected==null||!board.cells().containsKey(p)||altered.contains(p))return false;
            var base=expected.get(p);
            if(base==null||base.isAir()||base.hasBlockEntity()||world.getBlockState(at(p))!=base)return false;
            Pos above=new Pos(p.x(),1,p.z());
            var b=at(above);
            if(area!=null&&!SceneRules.contains(area,b))return false;
            if(!world.getBlockState(b).isAir()||!world.getBlockState(b.above()).isAir()
                ||!world.getBlockState(b.above(2)).isAir()||!world.getEntities(null,new net.minecraft.world.phys.AABB(b)).isEmpty())return false;
            if(raise){
                if(originals.containsKey(above))return false;
                originals.put(above,world.getBlockState(b));
                placed.addLast(above);
                expected.put(above,base);
                altered.add(above);
                put(world,b,base);
            }else block(p,"minecraft:air");
            altered.add(p);
            return true;
        }
        @Override public void block(Pos p, String id) {
            require(p);
            BlockPos b = at(p);
            BlockState next = Objects.requireNonNull(palette.get(id),"未声明方块 " + id);
            if(built||surface==null)checkOwned(p,b);
            if(cover!=null && !next.isAir())next=column(p,cover.layers(p),0);
            // Gravity blocks require support before placement and must disappear first.
            if (!next.isAir() && bases.containsKey(p)) put(world,b.below(2),support);
            if (!next.isAir() && supports.containsKey(p)) put(world,b.below(),support);
            put(world,b,next);
            if(expected!=null) expected.put(p,next);
            if (next.isAir() && supports.containsKey(p)) put(world,b.below(),supports.get(p));
            if (next.isAir() && bases.containsKey(p)) put(world,b.below(2),bases.get(p));
            // Section broadcasts may separate y=16n and y=16n-1. Publish both verified
            // states in the same client task, support first, before the normal deltas.
            if(built&&next.isAir()&&cover==null&&supports.containsKey(p)){
                removedPairs.add(b);
            }
        }
        private ClientboundBundlePacket removalBundle(List<BlockPos> positions,boolean boundaryOnly){
            List<Packet<? super ClientGamePacketListener>> packets=new ArrayList<>();
            for(var b:positions){
                if(boundaryOnly&&!crossSection(b.getY()))continue;
                // Re-read both blocks. Never replay stale air over a restored or edited pair.
                if(!world.getBlockState(b).isAir()||!world.getBlockState(b.below()).isAir())continue;
                packets.add(new ClientboundBlockUpdatePacket(world,b.below()));
                packets.add(new ClientboundBlockUpdatePacket(world,b));
            }
            return packets.isEmpty()?null:new ClientboundBundlePacket(packets);
        }
        @Override public void flushRemovals(){
            if(removedPairs.isEmpty())return;
            var fresh=List.copyOf(removedPairs);
            removedPairs.clear();
            var bundle=removalBundle(fresh,false);
            if(bundle==null)return;
            recentRemovals.addLast(new Removed(world.getGameTime()+4,fresh));
            for(UUID id:participants){
                var p=world.getServer().getPlayerList().getPlayer(id);
                if(p!=null&&p.level()==world&&!p.hasDisconnected())p.connection.send(bundle);
            }
        }
        void retryRemovals(){
            if(!live||recentRemovals.isEmpty()||recentRemovals.getFirst().due()>world.getGameTime())return;
            var retry=recentRemovals.removeFirst().positions();
            var boundaries=removalBundle(retry,true);
            ClientboundBundlePacket delayed=null;
            boolean checked=false;
            for(UUID id:participants){
                var p=world.getServer().getPlayerList().getPlayer(id);
                if(p==null||p.level()!=world||p.hasDisconnected())continue;
                if(p.connection.latency()>=150){
                    if(!checked){delayed=removalBundle(retry,false);checked=true;}
                    if(delayed!=null)p.connection.send(delayed);
                }else if(boundaries!=null)p.connection.send(boundaries);
            }
        }
        @Override public void replace(Map<Pos,String> cells) {
            if (!live || expected==null || !cells.keySet().equals(originals.keySet()) || cells.size()>(board.masked()?1369:1024))
                throw new IllegalStateException("换图范围不符");
            // Compare with our last write, not merely membership in that palette.
            var changes=new LinkedHashMap<Pos,BlockState>();
            for (var entry:cells.entrySet()) {
                Pos p=entry.getKey();
                BlockPos b=at(p);
                check(world,b);
                BlockState next=palette.get(entry.getValue());
                if (next==null || next.isAir()) throw new IllegalArgumentException("换图材质未声明");
                BlockState old=world.getBlockState(b);
                if (old!=expected.get(p)) throw new IllegalStateException("换图前场地遭修改 "+b);
                if (old!=next) changes.put(p,next);
            }
            var attempted=new ArrayList<Pos>(changes.size());
            try {
                changes.forEach((p,state)->{
                    attempted.add(p);
                    put(world,at(p),state);
                });
            } catch(RuntimeException failure) {
                for(Pos p:attempted.reversed()) {
                    try {
                        BlockPos b=at(p);
                        BlockState actual=world.getBlockState(b);
                        if(actual==changes.get(p)) put(world,b,expected.get(p));
                        else if(actual!=expected.get(p)) throw new IllegalStateException("换图回退冲突 "+b);
                    } catch(RuntimeException rollback) {
                        failure.addSuppressed(rollback);
                    }
                }
                throw failure;
            }
            expected.putAll(changes);
        }
        private static BlockState snow(int n) {
            return n==0?Blocks.AIR.defaultBlockState():Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,n);
        }
        // Keep solid support for a one-layer top. Only expose lower snow when the top is gone.
        BlockState column(Pos p,int remaining,int depth){
            if(depth<0&&remaining==0)return Blocks.AIR.defaultBlockState();
            if(depth<0){
                if(cover.frozen(p,-depth))return Blocks.BLUE_ICE.defaultBlockState();
                return snow(Math.clamp(cover.upper(remaining)+8*depth,0,8));
            }
            if(remaining==0)return switch(depth){
                case 0 -> originals.get(p);
                case 1 -> supports.get(p);
                default -> bases.get(p);
            };
            if(depth==0)return snow(Math.min(8,cover.upper(remaining)));
            if(depth==1){
                if(cover.base(remaining)>0)return Blocks.AIR.defaultBlockState();
                if(cover.lower(remaining)>0)return snow(cover.lower(remaining));
            }
            if(depth==2&&cover.base(remaining)>0)return snow(cover.base(remaining));
            return support;
        }
        boolean harvest(Pos p) {
            int before=cover.layers(p);
            return cover.harvest(p,n->replaceColumn(p,before,n));
        }
        void replaceColumn(Pos p,int before,int n){
                BlockPos b=at(p);
                int cost=columnCost();
                int first=-cover.height(p);
                for(int d=first;d<cost;d++)
                    if(world.getBlockState(b.below(d))!=column(p,before,d))
                        throw new IllegalStateException("采集位置遭修改 "+b.below(d));
                int attempted=first;
                try {
                    for(;attempted<cost;attempted++)
                        put(world,b.below(attempted),column(p,n,attempted));
                } catch(RuntimeException failure) {
                    for(int d=attempted;d>=first;d--)try {
                        BlockPos pos=b.below(d);
                        var actual=world.getBlockState(pos);
                        if(actual==column(p,n,d))put(world,pos,column(p,before,d));
                        else if(actual!=column(p,before,d))throw new IllegalStateException("采集回退冲突 "+pos);
                    } catch(RuntimeException rollback){failure.addSuppressed(rollback);}
                    throw failure;
                }
        }
        boolean safeSpawn(Pos p) {
            BlockPos b=at(p);
            if(cover==null)return safe(world,b);
            return cover.upper(cover.layers(p))>0 && world.getBlockState(b)==column(p,cover.layers(p),0)
                    && world.getBlockState(b.below())==support && (!cover.hasBase() || world.getBlockState(b.below(2))==support)
                    && world.getBlockState(b.above()).isAir()
                    && world.getBlockState(b.above(2)).isAir() && world.getWorldBorder().isWithinBounds(b);
        }
        void checkOwned(Pos p,BlockPos b) {
            if((board.islandBoundary()>0||altered.contains(p))&&built&&expected.containsKey(p)){
                if(world.getBlockState(b)!=expected.get(p))throw new IllegalStateException("临时场地遭修改，隔离 "+b);
                return;
            }
            if(cover!=null){
                for(int d=-cover.height(p);d<columnCost();d++){
                    var actual=world.getBlockState(b.below(d));
                    if(!actual.isAir() && actual!=column(p,cover.layers(p),d))
                        throw new IllegalStateException("采集列遭修改，隔离 "+b.below(d));
                }
                return;
            }
            var current = world.getBlockState(b);
            if (!current.isAir() && !palette.containsValue(current))
                throw new IllegalStateException("场地遭修改，隔离 " + b);
            if (supports.containsKey(p)) {
                var below = world.getBlockState(b.below());
                if (!below.isAir() && below!=support)
                    throw new IllegalStateException("底层遭修改，隔离 " + b.below());
            }
        }
        @Override public void particle(Pos p) {
            require(p);
            BlockPos b = at(p);
            world.sendParticles(ParticleTypes.CRIT,b.getX()+.5,b.getY()+1.1,b.getZ()+.5,5,.2,.05,.2,.04);
        }
    }

    // A primed support or a falling surface must never become an explosive or a dropped item.
    boolean allowEntity(net.minecraft.world.entity.Entity entity, ServerLevel world) {
        if(!ContestHost.allowEntity(world,entity)||!PillarPlay.track(world,entity))return false;
        boolean primed = entity instanceof net.minecraft.world.entity.item.PrimedTnt;
        if (!primed && !(entity instanceof net.minecraft.world.entity.item.FallingBlockEntity)) return true;
        for (FieldState field : games.values()) {
            if (field.world!=world || field.supports.isEmpty() || field.build==null) continue;
            BlockPos rel = entity.blockPosition().subtract(field.center);
            if (field.supports.containsKey(new Pos(rel.getX(),rel.getY()+(primed?1:0),rel.getZ()))) return false;
        }
        return true;
    }

    boolean protectedSnow(ServerLevel level,BlockPos pos) {
        if(pos.getY()<158||pos.getY()>166)return false;
        for(FieldState field:games.values()) {
            if(field.world!=level || field.cover==null)continue;
            if(field.parked&&field.originals.containsKey(new Pos(pos.getX()-field.center.getX(),0,pos.getZ()-field.center.getZ())))return true;
            Pos p=new Pos(pos.getX()-field.center.getX(),0,pos.getZ()-field.center.getZ());
            int y=pos.getY()-field.center.getY();
            if(field.cover.layers(p)>0&&(y==field.cover.targetY(p)||y>=0&&y<field.cover.height(p)))return true;
        }
        return false;
    }

    boolean shatter(io.github.jiaotianjian67.smallgame.Room r,Pos cell){
        var field=games.get(new Room(r.pack.id(),r.slot));
        if(field==null||!field.built||!field.live||r.game==null||r.game.done()
            ||field.cover==null||field.cover!=r.game.cover()||field.cover.ice(cell)==0)return false;
        var b=field.at(cell);
        int height=field.cover.ice(cell);
        for(int i=1;i<=height;i++)if(!field.world.getBlockState(b.above(i)).is(Blocks.BLUE_ICE))
            throw new IllegalStateException("冰锥位置遭修改");
        for(int i=height;i>=1;i--)field.put(field.world,b.above(i),Blocks.AIR.defaultBlockState());
        field.cover.broken(cell);
        return true;
    }

    boolean restoreCenter(io.github.jiaotianjian67.smallgame.Room r,Pos cell){
        var f=games.get(new Room(r.pack.id(),r.slot));
        if(f==null||!f.live||!f.built||r.game.done()||f.cover!=r.game.cover()||f.cover.layers(cell)!=0
            ||!f.board.cells().containsKey(cell))throw new IllegalStateException("无效补雪列");
        var b=f.at(cell);
        if(!f.world.getEntitiesOfClass(ServerPlayer.class,new net.minecraft.world.phys.AABB(b).expandTowards(0,-2,0)).isEmpty())return false;
        if(!f.world.getBlockState(b.above()).isAir()||!f.world.getBlockState(b.above(2)).isAir())
            throw new IllegalStateException("补雪位置遭修改");
        f.replaceColumn(cell,0,f.cover.restoredLayers());
        return true;
    }
    void collapse(io.github.jiaotianjian67.smallgame.Room r,Pos cell){
        var f=games.get(new Room(r.pack.id(),r.slot));
        if(f==null||!f.built||!f.live||f.cover==null||f.cover!=r.game.cover()||f.cover.collapse==null
                ||!f.board.cells().containsKey(cell)||r.game.done())throw new IllegalStateException("无效塌陷列");
        f.replaceColumn(cell,f.cover.layers(cell),0);
    }
    boolean harvest(io.github.jiaotianjian67.smallgame.Room r,Pos cell) {
        FieldState field=games.get(new Room(r.pack.id(),r.slot));
        return field!=null && field.built && field.live && field.cover!=null && r.game!=null
                && !r.game.done() && field.board==r.game.board() && field.cover==r.game.cover() && field.harvest(cell);
    }

    public boolean buildStep(String game,int slot,Board board,int budget) {
        return buildStep(game,slot,board,null,Set.of(),budget,Arenas.PREPARE,null,false,null);
    }

    private final TargetRules.Budget targetBudget=new TargetRules.Budget();
    WolfTargets createTargets(String game,int slot,TargetMatch match){
        var field=games.get(new Room(game,slot));
        if(field==null || !field.live || !field.built)throw new IllegalStateException("场地未就绪");
        return new WolfTargets(field.world,field.center,match.layout,targetBudget,match.seats.size(),match.settings.perSeat());
    }

    boolean buildStep(String game,int slot,Game match,int budget,int elapsed) {
        return buildStep(game,slot,match.board(),match.cover(),match.variants(),budget,elapsed,match.copy==null?null:match.waterHazard?match.copy.wet():match.copy.blocks(),match.copy!=null&&match.copy.large(),match);
    }

    private boolean buildStep(String game,int slot,Board board,Cover cover,Set<String> variants,int budget,int elapsed,SceneBlocks copy,boolean large,Game match) {
        if(budget<2)throw new IllegalArgumentException("建场预算不足");
        Room room=new Room(game,slot);
        if(!available(game))throw new IllegalStateException("场地未就绪");
        var old=games.get(room);
        if(old!=null&&old.parked&&copy!=null){
            clearStep(game,slot,budget);
            return false;
        }
        var field=games.compute(room,(key,existing)->{
            if(existing!=null&&!existing.parked)return existing;
            var world=level(game);
            var indexed=match!=null&&match.copy!=null&&(large||match.copy.prebuilt())?Prebuilt.lookup(file.getParent(),game,ids.get(game),slot,match.copy,match.waterHazard):null;
            var plot=indexed==null?null:indexed.origin();
            var origin=plot!=null?plot:large?largeCenter(slot):scenes.rules.origin(game,slot,board);
            int x=key.center().getX(),z=key.center().getZ();
            var limit=plot==null?scenes.rules.area(game,slot,board,origin):null;
            var region=large||plot!=null?new ArenaLeases.Region<>(world.dimension(),origin.getX()-384,origin.getZ()-384,origin.getX()+384,origin.getZ()+384):limit==null?new ArenaLeases.Region<>(world.dimension(),x-128,z-128,x+128,z+128)
                    :new ArenaLeases.Region<>(world.dimension(),limit.min().getX(),limit.min().getZ(),limit.max().getX(),limit.max().getZ());
            var lease=existing==null?leases.acquire(region):leases.reuse(existing.lease,region);
            try{
                var next=new FieldState(scenes.journal,world,origin,board,cover,variants,lease);
                if(plot!=null){
                    if(match.copy.search())next.searchMap=match.copy;
                    next.permanent=true;next.legacyDeck=indexed.legacy();
                    markStatic(world,plot);
                    SmallGame.LOG.info("Prebuilt {}:{} map={} origin={}",game,slot,match.copy.entry().card().id(),plot.toShortString());
                }else if(large)next.copies=scenes.copies;
                if(copy==null){
                    next.surface=old==null?new RoomSurface<>():old.surface;
                    next.surface.next();
                }
                next.area=limit;
                next.waitingFloor=waitingFloor(key);
                next.border=copy==null?scenes.border(game,board):copy;
                if(copy!=null)next.deckOffset=Prebuilt.deck(copy);
                if(copy!=null&&plot==null){
                    try{next.border=Prebuilt.withDeck(copy);}
                    catch(IOException ex){throw new UncheckedIOException(ex);}
                }
                if(copy==null&&!next.border.isEmpty())SmallGame.LOG.info("Border {}:{} blocks={} fingerprint={}",
                    game,slot,next.border.size(),ArenaBorder.fingerprint(next.border));
                return next;
            }catch(RuntimeException failure){
                // The constructor only validates. Later build failures must keep the lease through cleanup.
                if(existing==null)leases.release(lease);
                throw failure;
            }
        });
        if(field.board!=board)throw new IllegalStateException("场地已租用");
        return field.advance(budget,elapsed);
    }

    String copyProgress(String game,int slot){
        var field=games.get(new Room(game,slot));
        if(field==null)return "等待建场";
        if(field.permanent)return Scenes.progress("核对预建地图",field.checkedStarts,field.board.starts().size());
        int size=field.border.size();
        return field.scanned<size?Scenes.progress("检查场地",field.scanned,size):Scenes.progress("搭建地图",field.written,size);
    }

    boolean tripleCost(String game,int slot){
        var field=games.get(new Room(game,slot));
        return field!=null&&field.build!=null&&field.columnCost()==3;
    }

    // Estimate only. advance() still rechecks the world before every write.
    int demand(String game,int slot,int elapsed,boolean clearing){
        var field=games.get(new Room(game,slot));
        if(field==null)return clearing?3:WRITE_LIMIT;
        if(field.parked||field.retiring&&!field.built)return WRITE_LIMIT;
        if(field.permanent)return field.legacyDeck&&(!clearing||field.deckCursor>0)?Math.min(WRITE_LIMIT,786):3;
        if(field.copies!=null)return Math.max(3,clearing?field.written:field.border.size()-field.written);
        if(clearing){
            var board=field.board;
            return Math.clamp((field.cover==null||field.placed.isEmpty()?0:field.cover.height(field.placed.getLast()))+field.trim.size()+field.installedRails.size()+field.placed.size()*field.columnCost(),3,cleanLimit(board));
        }
        if(field.build==null)return WRITE_LIMIT;
        int target=placementTarget(field.board.cells().size(),0,elapsed);
        return (field.pending==null||field.cover==null?0:field.cover.initial(field.pending.getKey()))+field.border.size()-field.trim.size()+field.rails.size()+Math.max(0,target-field.placed.size())*field.columnCost();
    }

    private static int cleanLimit(Board board){
        return board.islandBoundary()>0||board.perimeter()||board.size()>25&&!board.starts().isEmpty()?128:WRITE_LIMIT;
    }

    static boolean crossSection(int y){return (y&15)==0;}
    static final int WRITE_LIMIT=1024;
    static final int PREPARE=100;
    static int placementTarget(int columns,int first,int elapsed){
        return columns;
    }

    boolean prebuilt(String game,int slot){
        var field=games.get(new Room(game,slot));
        return field!=null&&field.permanent;
    }
    BlockPos introFloor(String game,int slot){
        var id=new Room(game,slot);
        var field=games.get(id);
        return field!=null&&field.deck!=null?field.deck:waitingFloor(id);
    }
    void stage(String game,int slot,List<ServerPlayer> players){
        Room room=new Room(game,slot);
        var field=games.get(room);
        if(field==null||!(field.border instanceof SceneBlocks)||!field.built||field.deck!=null)throw new IllegalStateException("平台未就绪");
        var deck=field.center.offset(field.deckOffset);
        for(int i=0;i<players.size();i++){
            var floor=deck.offset(Prebuilt.seat(i));
            if(!room.equals(waiting.get(players.get(i).getUUID()))||!field.world.getBlockState(floor).is(Blocks.BARRIER)
                    ||!safe(field.world,floor))throw new IllegalArgumentException("地图上方准备平台不可用");
        }
        field.deck=deck;
        for(int i=0;i<players.size();i++){
            var floor=deck.offset(Prebuilt.seat(i));
            teleport(players.get(i),field.world,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,0,45);
            updateLobbySpeed(players.get(i));
        }
    }
    boolean stillWaiting(String game,int slot,Set<UUID> members){
        var room=new Room(game,slot);
        var field=games.get(room);
        if(field!=null&&field.deck!=null)return false;
        return !members.isEmpty()&&members.stream().allMatch(id->room.equals(waiting.get(id)));
    }
    // Only retire an exact generated platform. Never clear a bounding box of map blocks.
    private record RemovedDeck(ServerLevel world,Map<BlockPos,BlockState> blocks){}
    private final Map<Room,RemovedDeck> playingDecks=new HashMap<>();
    private static Path marker(ServerLevel level,BlockPos deck){
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("smallgame")
            .resolve("deck-"+level.dimension().identifier().toString().replace(':','-').replace('/','-')+"-"+deck.asLong()+".active");
    }
    private static void recoverDeck(ServerLevel level,BlockPos deck){
        Path path=marker(level,deck);
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return;
        var cells=Prebuilt.footprint(deck);
        for(var pos:cells){
            var state=level.getBlockState(pos);
            if(!state.isAir()&&!state.is(Blocks.BARRIER))throw new IllegalStateException("准备平台恢复冲突");
        }
        for(var pos:cells)put(level,pos,Blocks.BARRIER.defaultBlockState(),COPY_FLAGS);
        try{Files.delete(path);}catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    void retireWaiting(String game,int slot){
        var key=new Room(game,slot);
        var world=level(game);
        var sky=lobby(key);
        var blocks=new LinkedHashMap<BlockPos,BlockState>();
        if(skyFloors.getOrDefault(game,0)>0&&waitingFloor(key).equals(sky)){
            for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++)for(int y=0;y<=4;y++){
                var expected=HallDesign.sky(ids.get(game),x,z,y).defaultBlockState();
                if(!expected.isAir())blocks.put(sky.offset(x,y,z),expected);
            }
            if(blocks.entrySet().stream().anyMatch(e->world.getBlockState(e.getKey())!=e.getValue()))blocks.clear();
        }
        var field=games.get(key);
        if(field!=null&&field.deck!=null){
            if(field.world!=world)throw new IllegalStateException("准备平台维度不符");
            var deck=Prebuilt.footprint(field.deck);
            for(var pos:deck)if(!world.getBlockState(pos).is(Blocks.BARRIER))
                throw new IllegalStateException("准备平台发生变化，保留现场");
            if(field.permanent){
                var path=marker(world,field.deck);
                try{
                    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
                        Files.writeString(path,"temporary",StandardOpenOption.CREATE_NEW);
                }catch(IOException ex){throw new UncheckedIOException(ex);}
            }
            for(var pos:deck)blocks.put(pos,Blocks.BARRIER.defaultBlockState());
        }
        if(blocks.isEmpty())return;
        if(playingDecks.putIfAbsent(key,new RemovedDeck(world,blocks))!=null)throw new IllegalStateException("平台已撤场");
        for(var pos:blocks.keySet())put(world,pos,Blocks.AIR.defaultBlockState(),COPY_FLAGS);
    }
    void restoreWaiting(String game,int slot){
        var key=new Room(game,slot);
        var deck=playingDecks.remove(key);
        if(deck==null)return;
        for(var e:deck.blocks.entrySet()){
            if(deck.world.getBlockState(e.getKey()).isAir())put(deck.world,e.getKey(),e.getValue(),COPY_FLAGS);
        }
        var field=games.get(key);
        if(field!=null&&field.permanent&&field.deck!=null){
            try{Files.deleteIfExists(marker(deck.world,field.deck));}
            catch(IOException ex){SmallGame.LOG.warn("准备平台恢复标记未清理",ex);}
        }
    }

    public void start(String game,int slot,Board board,List<ServerPlayer> players) {
        Room room = new Room(game,slot);
        FieldState field = games.get(room);
        if (field==null || !field.built || !field.live || field.board!=board || !field.participants.isEmpty())
            throw new IllegalStateException("场地未就绪");
        Set<Pos> occupied=new HashSet<>();
        List<Pos> starts=new ArrayList<>();
        int i=0;
        for (ServerPlayer p : players) {
            if (!room.equals(waiting.get(p.getUUID()))) throw new IllegalStateException("玩家不在本准备区");
            boolean template=board.footprint().equals("template");
            Pos start=ArenaGeometry.spawn(board,i,players.size());
            Pos pos=template?start:scenes.rules.spawn(game,slot,i,start);
            starts.add(pos);i++;
            if(!occupied.add(pos) || !template&&!board.cells().containsKey(pos) || !field.safeSpawn(pos))
                throw new IllegalStateException("出生点不可用");
        }
        i=0;
        for(ServerPlayer p:players) {
            clearLobbySpeed(p);
            BlockPos floor=field.at(starts.get(i++));
            float yaw=spawnYaw(floor,field.center,p.getYRot());
            double y=floor.getY()+1;
            if(field.cover!=null&&!board.perimeter()){
                // A single snow layer has no collision shape.
                int layers=field.world.getBlockState(floor).getValue(SnowLayerBlock.LAYERS);
                y=floor.getY()+(layers-1)/8.0;
            }
            teleport(p,field.world,floor.getX()+.5,y,floor.getZ()+.5,yaw,board.perimeter()?20:0);
            field.participants.add(p.getUUID());
            waiting.remove(p.getUUID());
        }
        field.releaseArrival();
    }

    public Effects effects(String game,int slot) {
        return Objects.requireNonNull(games.get(new Room(game,slot)), "比赛场地不存在");
    }

    private static void enforceInset(ServerPlayer p,FieldState field){
        var b=field.board;
        var c=field.center;
        double x=p.getX()-c.getX(),y=p.getY()-c.getY(),z=p.getZ()-c.getZ();
        if(!ArenaGeometry.supported(b,x,z)||y<1){
            var target=ArenaGeometry.inset(b,x,y,z);
            var tile=new Pos((int)Math.floor(target.x()),0,(int)Math.floor(target.z()));
            var floor=field.at(tile);
            var box=p.getBoundingBox().move(target.x()-x,target.y()-y,target.z()-z);
            if(!field.originals.containsKey(tile)||!safe(field.world,floor)||!field.world.noCollision(p,box))
                throw new IllegalStateException("内界缺少安全脚点");
            double tx=c.getX()+target.x(),ty=c.getY()+target.y(),tz=c.getZ()+target.z();
            if(y<1)teleport(p,field.world,tx,ty,tz,p.getYRot(),p.getXRot());
            else if(!p.teleportTo(field.world,tx,ty,tz,Set.of(net.minecraft.world.entity.Relative.DELTA_Y),
                    p.getYRot(),p.getXRot(),false))throw new IllegalStateException("内界限位失败");
        }
        // Private, low-rate boundary hint, independent of the gameplay overlays.
        if(field.world.getGameTime()%10!=0)return;
        double radius=ArenaGeometry.playRadius(b)+.5,distance=Math.hypot(x-.5,z-.5);
        if(distance<radius-1.5)return;
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket(
            ParticleTypes.END_ROD,false,false,c.getX()+.5+(x-.5)*radius/distance,c.getY()+1.4,
            c.getZ()+.5+(z-.5)*radius/distance,.16f,.3f,.16f,0f,4));
    }

    BlockPos origin(String game,int slot){
        var field=games.get(new Room(game,slot));
        return field==null?center(slot):field.center;
    }
    public Foot foot(ServerPlayer p,String game,int slot) {
        Room room=new Room(game,slot);
        BlockPos c=origin(game,slot);
        if (p.level()!=level(game)) return new Foot(0,-200,0,false);
        var field=games.get(room);
        if(field!=null && field.live && field.built && !field.board.pillars() && field.board.islandBoundary()>0 && field.participants.contains(p.getUUID())){
            double dx=p.getX()-c.getX()-.5,dz=p.getZ()-c.getZ()-.5;
            double distance=Math.hypot(dx,dz);
            if(distance>field.board.islandBoundary()+1){
                double scale=(field.board.islandBoundary()-.05)/distance;
                if(!p.teleportTo(field.world,c.getX()+.5+dx*scale,p.getY(),c.getZ()+.5+dz*scale,
                        Set.of(net.minecraft.world.entity.Relative.DELTA_Y),p.getYRot(),p.getXRot(),false))
                    throw new IllegalStateException("柱体场地限位失败");
            }
        }
        boolean constrained=field!=null && field.live && field.built && field.board.radius()>0 && field.participants.contains(p.getUUID());
        if(constrained&&field.board.innerMargin()>0)enforceInset(p,field);
        else if(constrained&&Math.hypot(p.getX()-c.getX()-.5,p.getZ()-c.getZ()-.5)>ArenaGeometry.limit(field.board)+1) {
            double dx=p.getX()-c.getX()-.5,dz=p.getZ()-c.getZ()-.5;
            double scale=(field.board.radius()+field.board.outerMargin()-.05)/Math.hypot(dx,dz);
            if(!p.teleportTo(field.world,c.getX()+.5+dx*scale,p.getY(),c.getZ()+.5+dz*scale,
                    Set.of(net.minecraft.world.entity.Relative.DELTA_Y),p.getYRot(),p.getXRot(),false))
                throw new IllegalStateException("场地限位失败");
        }
        var box=p.getBoundingBox();
        return new Foot(p.getX()-c.getX(),box.minY-c.getY(),p.getZ()-c.getZ(),p.onGround(),
                box.minX-c.getX(),box.maxX-c.getX(),box.minZ-c.getZ(),box.maxZ-c.getZ());
    }

    void spectate(ServerPlayer p,String game,int slot){
        Room room=new Room(game,slot);
        if(!games.containsKey(room)||!waiting.remove(p.getUUID(),room))
            throw new IllegalStateException("观战场地已失效");
        clearLobbySpeed(p);
    }

    void resume(ServerPlayer p,String game,int slot,Foot f,Game match) {
        Room room = new Room(game,slot);
        if (!room.equals(waiting.get(p.getUUID())) || !games.containsKey(room))
            throw new IllegalStateException("重连席位已失效");
        BlockPos c=origin(game,slot);
        int ceiling=games.get(room).board.pillars()?224:games.get(room).board.starts().stream().mapToInt(Pos::y).max().orElse(0)+12;
        if(f==null||!Double.isFinite(f.x())||!Double.isFinite(f.y())||!Double.isFinite(f.z()))
            throw new IllegalArgumentException("重连坐标无效");
        if(match.copy!=null){
            var copy=match.copy;
            var floor=BlockPos.containing(f.x(),f.y(),f.z()).below();
            var world=level(game);
            var field=games.get(room);
            if(field.board!=match.board()||!field.live||!field.built||field.world!=world
                ||!copy.allowsFoot(floor)||!world.isInWorldBounds(c.offset(floor).above(2)))
                throw new IllegalArgumentException("重连副本越界");
            var box=p.getBoundingBox().move(c.getX()+f.x()-p.getX(),c.getY()+f.y()-p.getY(),c.getZ()+f.z()-p.getZ());
            if(!world.getWorldBorder().isWithinBounds(box))throw new IllegalArgumentException("重连超出边界");
            for(int x=net.minecraft.util.Mth.floor(box.minX)>>4;x<=net.minecraft.util.Mth.floor(box.maxX)>>4;x++)
                for(int z=net.minecraft.util.Mth.floor(box.minZ)>>4;z<=net.minecraft.util.Mth.floor(box.maxZ)>>4;z++)
                    world.getChunk(x,z);
            if(!world.noCollision(box)||match.waterHazard&&MapWater.touches(world,box))
                throw new IllegalArgumentException("重连落点不安全");
        }else if (!(Math.abs(f.x()) < 64 && Math.abs(f.z()) < 64 && f.y() > -128 && f.y() < Math.max(12,ceiling)))
            throw new IllegalArgumentException("重连位置越界");
        clearLobbySpeed(p);
        teleport(p,level(game),c.getX()+f.x(),c.getY()+f.y(),c.getZ()+f.z(),p.getYRot(),p.getXRot());
        games.get(room).participants.add(p.getUUID());
        waiting.remove(p.getUUID());
    }

    public void clear(String game,int slot) {
        while(!clearStep(game,slot,WRITE_LIMIT)){ /* Drain all batches before server shutdown. */ }
    }

    boolean resetStep(String game,int slot,int budget){
        var f=games.get(new Room(game,slot));
        if(f==null||f.surface==null||!f.built||f.palette.containsKey("minecraft:lava"))return clearStep(game,slot,budget);
        f.live=false;
        f.ledger=null;
        f.participants.clear();
        f.recentRemovals.clear();f.removedPairs.clear();
        if(!f.drain(RoomSurface.Phase.RESET,budget))return false;
        f.parked=true;
        return true;
    }
    void releaseParked(){
        for(var entry:List.copyOf(games.entrySet()))if(entry.getValue().parked){
            var room=entry.getKey();
            clear(room.game,room.slot);
        }
    }
    public boolean clearStep(String game,int slot,int budget) {
        if(budget<2)throw new IllegalArgumentException("清场预算不足");
        Room room = new Room(game,slot);
        FieldState field = games.get(room);
        if (field == null) return true;
        field.releaseArrival();
        if(!field.clean(budget))return false;
        leases.release(field.lease);
        games.remove(room);
        return true;
    }

    record Snapshot(ServerLevel world,double x,double y,double z,float yaw,float pitch,
            GameType mode,Abilities.Packed abilities,float hp,int food,float saturation,
            int selected,List<ItemStack> items,Room room,int fire,int frozen) {
        Snapshot(ServerPlayer p,Room room) {
            this(p.level(),p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot(),p.gameMode(),
                    p.getAbilities().pack(),p.getHealth(),p.getFoodData().getFoodLevel(),p.getFoodData().getSaturationLevel(),
                    p.getInventory().getSelectedSlot(),copy(p),room,p.getRemainingFireTicks(),p.getTicksFrozen());
        }

        Snapshot at(Room next){
            return new Snapshot(world,x,y,z,yaw,pitch,mode,abilities,hp,food,saturation,selected,items,next,fire,frozen);
        }

        private static List<ItemStack> copy(ServerPlayer p) {
            List<ItemStack> out = new ArrayList<>();
            for (int i=0;i<p.getInventory().getContainerSize();i++) out.add(p.getInventory().getItem(i).copy());
            return out;
        }

        void apply(ServerPlayer p) {
            p.setGameMode(mode);
            p.getAbilities().apply(abilities);
            p.onUpdateAbilities();
            for (int i=0;i<items.size();i++) p.getInventory().setItem(i,items.get(i).copy());
            p.getInventory().setSelectedSlot(selected);
            p.getInventory().setChanged();
            p.inventoryMenu.broadcastFullState();
            p.setHealth(hp);
            p.setRemainingFireTicks(fire);
            p.setSharedFlagOnFire(fire>0);
            p.setTicksFrozen(frozen);
            p.getFoodData().setFoodLevel(food);
            p.getFoodData().setSaturation(saturation);
        }
    }

    static boolean safe(ServerLevel world,BlockPos floor) {
        return world.getWorldBorder().isWithinBounds(floor) && world.isInWorldBounds(floor.above(2))
                && world.getBlockState(floor).isCollisionShapeFullBlock(world,floor)
                && world.getBlockState(floor.above()).isAir() && world.getBlockState(floor.above(2)).isAir();
    }

    static void teleport(ServerPlayer p,ServerLevel world,double x,double y,double z,float yaw,float pitch) {
        if(p.level()!=world&&p.containerMenu instanceof Vanilla.Menu)p.closeContainer();
        if (!p.teleportTo(world,x,y,z,Set.of(),yaw,pitch,false)) throw new IllegalStateException("传送失败");
        p.setDeltaMovement(0,0,0);
        p.resetFallDistance();
    }

    static float spawnYaw(BlockPos floor,BlockPos center,float current){
        return floor.getX()==center.getX()&&floor.getZ()==center.getZ()?current:HallLayout.face(floor,center);
    }
    static BlockPos inset(BlockPos center,BlockPos pos,int limit){
        return center.offset(Math.clamp(pos.getX()-center.getX(),-limit,limit),0,
            Math.clamp(pos.getZ()-center.getZ(),-limit,limit));
    }
    private static void recover(ServerPlayer p,ServerLevel world,BlockPos center,int limit){
        var near=p.level()==world?inset(center,p.blockPosition(),limit):center;
        if(safe(world,near))move(p,world,near);
        else if(safe(world,center))move(p,world,center);
    }
    private static void move(ServerPlayer p, ServerLevel world,BlockPos floor) {
        if (!safe(world,floor)) throw new IllegalStateException("落点不安全");
        teleport(p,world,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,p.getYRot(),p.getXRot());
    }

    String hall(UUID id){
        Room location=waiting.get(id);
        return location!=null&&location.hall?location.game:"";
    }
    String enterHall(ServerPlayer p,String game){
        if(hall(p.getUUID()).equals(game))return "";
        return enter(p,Room.hall(game));
    }
    public String enter(ServerPlayer p,String game,int slot) {
        return enter(p,new Room(game,slot));
    }
    private String enter(ServerPlayer p,Room room) {return enter(p,room,null);}
    String transferToHall(ServerPlayer p,String source,int from,String game){
        return enter(p,Room.hall(game),new Room(source,from));
    }
    String transfer(ServerPlayer p,String source,int from,String game,int slot){
        return enter(p,new Room(game,slot),new Room(source,from));
    }
    private String enter(ServerPlayer p,Room room,Room source) {
        String game=room.game;
        if (!available(game)) return "场地未启用或维度不足";
        UUID id=p.getUUID();
        scenes.drop(id);
        Snapshot original=saved.get(id);
        if(source!=null&&(original==null||!source.equals(original.room)))return "原房间状态已变化";
        if(source==null&&original!=null&&hall(id).isEmpty()&&!room.hall)return "仍有待恢复的玩家状态";
        if (!p.isAlive() || p.isPassenger() || p.isVehicle() || p.isSleeping() || p.isFallFlying() || p.isOnFire()
                || p.isUsingItem() || !p.getActiveEffects().isEmpty() || !p.containerMenu.getCarried().isEmpty()
                || !p.inventoryMenu.getCraftSlots().isEmpty()) return "请先结束骑乘、使用物品、药效或合成操作";
        if (p.containerMenu != p.inventoryMenu && !(p.containerMenu instanceof Vanilla.Menu)) p.closeContainer();
        BlockPos spawn;
        // A running field retires its staging deck. Spectators and reconnects transfer directly.
        boolean direct=!room.hall&&(playingDecks.containsKey(room)||games.containsKey(room)&&games.get(room).live);
        try{spawn=direct?null:benchSpawn(p,room);}
        catch(IllegalStateException failure){return failure.getMessage();}
        saved.put(id,original==null?new Snapshot(p,room):original.at(room));
        if(original==null&&!backedUp(id)){
            saved.remove(id);
            return "无法保存入场状态，已取消";
        }
        try {
            p.getInventory().clearContent();
            p.inventoryMenu.broadcastFullState();
            adventure(p);
            if(direct){waiting.put(id,room);clearLobbySpeed(p);}
            else bench(p,room,spawn);
            if(original!=null){
                var field=games.get(original.room);
                if(field!=null)field.participants.remove(id);
            }
            return "";
        } catch (RuntimeException ex) {
            if(source!=null)saved.put(id,original);
            else restore(p);
            return "无法进入准备区：" + ex.getMessage();
        }
    }

    private static void adventure(ServerPlayer p){
        p.setGameMode(GameType.ADVENTURE);
        p.getAbilities().invulnerable=true;
        p.getAbilities().mayfly=false;
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
    }

    public void bench(ServerPlayer p,String game,int slot) {
        bench(p,new Room(game,slot));
    }
    private void bench(ServerPlayer p,Room room) {bench(p,room,benchSpawn(p,room));}
    private BlockPos benchSpawn(ServerPlayer p,Room room) {
        String game=room.game;
        ServerLevel world=level(game);
        BlockPos center=waitingFloor(room);
        if(room.hall&&layout(game)!=null){
            return layout(game).landing(q->safe(world,q),q->world.players().stream().anyMatch(other->other!=p&&
                other.distanceToSqr(q.getX()+.5,q.getY()+1,q.getZ()+.5)<.81));
        }
        if(!center.equals(room.lobby())&&safe(world,center)&&world.players().stream().noneMatch(other->other!=p&&
                other.distanceToSqr(center.getX()+.5,center.getY()+1,center.getZ()+.5)<2.25))return center;
        BlockPos spawn=center;
        for(int i=0;i<24+49;i++){
            // Keep the legacy layout first, then scan the interior with one-block separation.
            double angle=(i*3+1)*Math.PI/4;
            BlockPos candidate;
            if(i<8)candidate=center.offset((int)Math.round(3*Math.cos(angle)),0,(int)Math.round(3*Math.sin(angle)));
            else if(i>=24)candidate=center.offset((i-24)%7-3,0,(i-24)/7-3);
            else {
                int offset=(i%4)*2-4;
                candidate=switch((i-8)/4) {
                    case 0 -> center.offset(offset,0,-4);
                    case 1 -> center.offset(4,0,offset);
                    case 2 -> center.offset(-offset,0,4);
                    default -> center.offset(-4,0,-offset);
                };
            }
            double spacing=i<24?2.25:.81;
            if(safe(world,candidate)&&world.players().stream().noneMatch(other->other!=p &&
                other.distanceToSqr(candidate.getX()+.5,candidate.getY()+1,candidate.getZ()+.5)<spacing)){
                spawn=candidate;break;
            }
        }
        if(!safe(world,spawn)||spawn.equals(center)&&world.players().stream().anyMatch(other->other!=p&&
                other.distanceToSqr(center.getX()+.5,center.getY()+1,center.getZ()+.5)<.81))
            throw new IllegalStateException("准备区落点不安全或已满");
        return spawn;
    }
    private void bench(ServerPlayer p,Room room,BlockPos spawn){
        if (!saved.containsKey(p.getUUID())) throw new IllegalStateException("缺少玩家快照");
        ServerLevel world=level(room.game);
        BlockPos center=waitingFloor(room);
        float yaw=(float)Math.toDegrees(Math.atan2(spawn.getX()-center.getX(),center.getZ()-spawn.getZ()));
        if(room.hall&&layout(room.game)!=null)yaw=HallLayout.face(spawn,layout(room.game).board());
        teleport(p,world,spawn.getX()+.5,spawn.getY()+1,spawn.getZ()+.5,yaw,15);
        clearSky(p);
        waiting.put(p.getUUID(),room);
        updateLobbySpeed(p);
    }

    private static void clearSky(ServerPlayer p) {
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING,0));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,0));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,0));
    }

    private static final Identifier LOBBY_SPEED=Identifier.parse("smallgame:lobby_speed");
    private static final Identifier LOBBY_JUMP=Identifier.parse("smallgame:lobby_jump");
    // Trial velocities for 1.5 / 2 blocks under vanilla gravity (v - .08) * .98.
    enum Travel {
        NORMAL(1,.42), HUB(1.5,.463413072), HALL(2.5,.544852177),
        READY(1.25,.463413072), VIEW(1,.463413072);
        private final double speedDelta,jumpDelta;
        Travel(double speed,double initial){
            speedDelta=speed-1;
            jumpDelta=initial/.42-1;
        }
        void apply(AttributeInstance speed,AttributeInstance jump){
            MatchItems.modifier(speed,LOBBY_SPEED,speedDelta);
            MatchItems.modifier(jump,LOBBY_JUMP,jumpDelta);
        }
        void apply(ServerPlayer p){
            apply(p.getAttribute(Attributes.MOVEMENT_SPEED),p.getAttribute(Attributes.JUMP_STRENGTH));
        }
    }
    // Optional comparison on the same projection deck, without changing the world or game pack.
    private static final boolean FAST_VIEW=Boolean.getBoolean("smallgame.trial.fastViewDeck");
    static Travel travel(boolean walking,boolean hub,boolean waiting,boolean hall,boolean deck,boolean fastView){
        if(!walking)return Travel.NORMAL;
        if(!waiting)return hub?Travel.HUB:Travel.NORMAL;
        if(hall)return Travel.HALL;
        return deck&&!fastView?Travel.VIEW:Travel.READY;
    }
    // Optional server-side foot trajectory. Discard falls, transitions and incomplete jumps.
    static final class JumpSample {
        private Travel mode;
        private double base,peak;
        private int ticks;
        private boolean grounded;
        double sample(Travel next,boolean ground,double y){
            if(mode!=next||next==Travel.NORMAL){
                grounded=false;ticks=0;mode=next;
            }
            if(next==Travel.NORMAL)return 0;
            if(ground){
                double height=ticks>=4&&Math.abs(base-y)<.05?peak-base:0;
                grounded=true;base=peak=y;ticks=0;
                return height;
            }
            if(grounded){
                if(++ticks>32||y<base-.05||y>base+3||ticks==1&&y<=base){
                    grounded=false;ticks=0;
                }else peak=Math.max(peak,y);
            }
            return 0;
        }
    }
    static void clearLobbySpeed(ServerPlayer p){Travel.NORMAL.apply(p);}
    void contestEnter(ServerPlayer p){waiting.remove(p.getUUID());clearLobbySpeed(p);}
    Travel updateLobbySpeed(ServerPlayer p){
        var room=waiting.get(p.getUUID());
        boolean here=room!=null&&level(room.game)==p.level();
        var field=here&&!room.hall?games.get(room):null;
        var mode=travel(!p.isSpectator()&&!p.getAbilities().flying,room==null&&hub.contains(p.level()),
            here,here&&room.hall,field!=null&&field.deck!=null,FAST_VIEW);
        mode.apply(p);
        return mode;
    }

    public void tick() {
        for(var field:games.values())field.retryRemovals();
        // Vanilla broadcasts weather transitions across dimensions, even to fixed skies.
        boolean rain = server.overworld().isRaining();
        boolean changed = overworldRain!=rain;
        overworldRain = rain;
        for (var e : saved.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            // A manual mode change must not carry building or flight into a managed area.
            if(SmallGame.contest(p)!=null)continue;
            if(SupplyRuntime.nativePlay(p)){
                if(!SmallGame.pinned(p)&&p.gameMode()!=GameType.SURVIVAL)p.setGameMode(GameType.SURVIVAL);
                continue;
            }
            if(SmallGame.pinned(p)){ /* Explicit personal override. */ }
            else if(SmallGame.settling(p)){if(!p.isSpectator())p.setGameMode(GameType.SPECTATOR);}
            else if(SmallGame.watching(p,false)&&!SmallGame.hovering(p)){
                if(!p.isSpectator())p.setGameMode(GameType.SPECTATOR);
            }else if(SupplyRuntime.active(p)!=null && SupplyRuntime.active(p).build!=null){
                // Survival sends START/ABORT even with an empty hand. InventoryMixin still owns every mutation.
                if(p.gameMode()!=GameType.SURVIVAL){
                    p.setGameMode(GameType.SURVIVAL);p.getAbilities().invulnerable=true;p.onUpdateAbilities();
                }
            }else if(p.gameMode()!=GameType.ADVENTURE)adventure(p);
            if(waiting.containsKey(e.getKey())&&supplyPlayers.contains(e.getKey()))p.setHealth(p.getMaxHealth());
            if (changed && p.level()==level(e.getValue().room.game)) clearSky(p);
            p.resetFallDistance();
            p.getFoodData().setFoodLevel(20);
            p.getFoodData().setSaturation(20);
            var match=SmallGame.live.seats.get(e.getKey());
            boolean combat=match!=null&&match.pvp()&&match.opening==null&&p.level()==match.matchLevel
                &&MatchItems.present(match,e.getKey())&&!p.isSpectator();
            if(!p.isSpectator()&&p.getAbilities().invulnerable==combat){
                p.getAbilities().invulnerable=!combat;
                p.onUpdateAbilities();
            }
            Room room = waiting.get(e.getKey());
            if (room == null) continue;
            var field=games.get(room);
            if(field!=null&&field.deck!=null&&match!=null&&match.skyWait){
                var deck=field.deck;
                if(p.level()!=field.world||p.getY()<deck.getY()||p.getY()>deck.getY()+6
                        ||Math.abs(p.getX()-deck.getX()-.5)>6.5||Math.abs(p.getZ()-deck.getZ()-.5)>6.5)
                    recover(p,field.world,deck,5);
                continue;
            }
            BlockPos b = waitingFloor(room);
            if(room.hall&&layout(room.game)!=null){
                if(p.level()!=level(room.game)||!layout(room.game).contains(p.blockPosition()))
                    move(p,level(room.game),benchSpawn(p,room));
                continue;
            }
            boolean sky=!room.hall&&skyFloors.getOrDefault(room.game,0)>0;
            double limit=sky?6.5:5;
            if (p.level()!=level(room.game) || p.getY()<b.getY() || p.getY()>b.getY()+6
                    || Math.abs(p.getX()-b.getX()-.5)>limit || Math.abs(p.getZ()-b.getZ()-.5)>limit) {
                recover(p,level(room.game),b,sky?5:3);
            }
        }
    }

    private final Set<UUID> journaled=new HashSet<>();
    private Path journal(UUID id){
        return file.resolveSibling("smallgame").resolve("pending-inventory").resolve(id+".nbt");
    }
    private final Set<UUID> supplyPlayers=new HashSet<>();
    private final Map<UUID,String> transactions=new HashMap<>();
    private static final String RESTORED="sg.return.";
    boolean supplyBackup(UUID id){
        if(!backedUp(id))return false;
        supplyPlayers.add(id);
        return true;
    }
    private boolean backedUp(UUID id){
        var s=saved.get(id);
        var p=server.getPlayerList().getPlayer(id);
        if(s==null||p==null)return false;
        Path path=journal(id);
        try{
            if(journaled.contains(id))return true;
            if(!Files.notExists(path)){
                var prior=readPlayer(path,id);
                if(!p.entityTags().contains(marker(prior)))return false;
            }
            var ops=p.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            var tag=new net.minecraft.nbt.CompoundTag();
            String tx=UUID.randomUUID().toString();
            tag.putInt("format",1);
            tag.putString("tx",tx);
            tag.putString("player",id.toString());
            tag.putString("game",s.room.game);
            tag.putString("dimension",s.world.dimension().identifier().toString());
            tag.putDouble("x",s.x);tag.putDouble("y",s.y);tag.putDouble("z",s.z);
            tag.putFloat("yaw",s.yaw);tag.putFloat("pitch",s.pitch);
            tag.putInt("fire",s.fire);tag.putInt("frozen",s.frozen);
            tag.putFloat("hp",s.hp);tag.putInt("food",s.food);tag.putFloat("sat",s.saturation);
            tag.put("mode",GameType.CODEC.encodeStart(ops,s.mode).getOrThrow());
            tag.put("abilities",Abilities.Packed.CODEC.encodeStart(ops,s.abilities).getOrThrow());
            tag.putInt("selected",s.selected);
            tag.put("items",ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops,s.items).getOrThrow());
            Files.createDirectories(path.getParent());
            var tmp=Files.createTempFile(path.getParent(),"inventory-",".tmp");
            try{
                net.minecraft.nbt.NbtIo.writeCompressed(tag,tmp);
                try(var ch=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){ch.force(true);}
                readPlayer(tmp,id);
                Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                transactions.put(id,RESTORED+tx);
                journaled.add(id);
            }finally{Files.deleteIfExists(tmp);}
            return true;
        }catch(Exception ex){SmallGame.LOG.error("Inventory snapshot failed",ex);return false;}
    }
    static net.minecraft.nbt.CompoundTag readPlayer(Path path,UUID id)throws IOException{
        var tag=net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtAccounter.create(32L<<20));
        if(tag.contains("format")||tag.contains("tx")||tag.contains("player")){
            if(tag.getIntOr("format",0)!=1||!id.toString().equals(tag.getStringOr("player","")))
                throw new IOException("玩家记录不匹配");
            UUID.fromString(tag.getStringOr("tx",""));
        }
        return tag;
    }
    static String marker(net.minecraft.nbt.CompoundTag tag){
        return RESTORED+tag.getStringOr("tx","legacy");
    }
    // The marker and the restored inventory are saved in the same vanilla player.dat.
    private void mark(ServerPlayer p,String token){
        for(String old:List.copyOf(p.entityTags()))if(old.startsWith(RESTORED))p.removeTag(old);
        if(!p.addTag(token))throw new IllegalStateException("玩家标签已满");
        var id=p.getUUID();
        journaled.remove(id);transactions.remove(id);supplyPlayers.remove(id);
    }
    static Snapshot decode(net.minecraft.nbt.CompoundTag tag,com.mojang.serialization.DynamicOps<net.minecraft.nbt.Tag> ops,
                           ServerLevel w,int slots)throws IOException{
            var items=ItemStack.OPTIONAL_CODEC.listOf().parse(ops,tag.get("items")).getOrThrow();
            int selected=tag.getIntOr("selected",-1);
            if(items.size()!=slots||selected<0||selected>=9)throw new IOException("背包尺寸不匹配");
            if(!tag.contains("format"))return new Snapshot(null,0,0,0,0,0,null,null,0,0,0,selected,items,null,0,0);
            Snapshot snapshot=new Snapshot(w,tag.getDouble("x").orElseThrow(),
                tag.getDouble("y").orElseThrow(),tag.getDouble("z").orElseThrow(),
                tag.getFloat("yaw").orElseThrow(),tag.getFloat("pitch").orElseThrow(),
                GameType.CODEC.parse(ops,tag.get("mode")).getOrThrow(),
                Abilities.Packed.CODEC.parse(ops,tag.get("abilities")).getOrThrow(),
                tag.getFloat("hp").orElseThrow(),tag.getInt("food").orElseThrow(),tag.getFloat("sat").orElseThrow(),
                selected,items,Room.hall(tag.getString("game").orElseThrow()),tag.getIntOr("fire",0),tag.getIntOr("frozen",0));
            if(!Double.isFinite(snapshot.x)||!Double.isFinite(snapshot.y)||!Double.isFinite(snapshot.z)
                    ||!Float.isFinite(snapshot.yaw)||!Float.isFinite(snapshot.pitch)||!Float.isFinite(snapshot.hp)
                    ||!Float.isFinite(snapshot.saturation)||snapshot.hp<=0||snapshot.food<0||snapshot.food>20)
                throw new IOException("玩家状态越界");
            return snapshot;
    }
    boolean recoverInventory(ServerPlayer p){
        Path path=journal(p.getUUID());
        if(Files.notExists(path))return false;
        try{
            var tag=readPlayer(path,p.getUUID());
            if(p.entityTags().contains(marker(tag)))return false;
            var ops=p.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            var inv=p.getInventory();
            ServerLevel w=null;
            if(tag.contains("format"))w=Objects.requireNonNull(server.getLevel(ResourceKey.create(Registries.DIMENSION,
                Identifier.parse(tag.getString("dimension").orElseThrow()))));
            var snapshot=decode(tag,ops,w,inv.getContainerSize());
            if(tag.contains("format")){
                snapshot.apply(p);
                returnHome(p,snapshot);
            }else{
                for(int i=0;i<snapshot.items.size();i++)inv.setItem(i,snapshot.items.get(i));
                inv.setSelectedSlot(snapshot.selected);inv.setChanged();p.inventoryMenu.broadcastFullState();
            }
            mark(p,marker(tag));
            return tag.contains("format");
        }catch(Exception ex){
            p.connection.disconnect(Component.literal("原背包恢复失败，请联系管理员"));
            throw new IllegalStateException("待恢复背包已保留",ex);
        }
    }

    public void restore(ServerPlayer p) {
        clearLobbySpeed(p);
        Snapshot s = saved.get(p.getUUID());
        if (s == null) {recoverInventory(p);return;}
        var field=games.get(s.room);
        if(field!=null)field.participants.remove(p.getUUID());
        waiting.remove(p.getUUID());
        s.apply(p);
        returnHome(p,s);
        mark(p,transactions.get(p.getUUID()));
        saved.remove(p.getUUID());
    }
    private void returnHome(ServerPlayer p,Snapshot s){
        if(hub.contains(s.world)){
            hub.home(p);
            return;
        }
        BlockPos b = BlockPos.containing(s.x,s.y,s.z).below();
        var box = p.getBoundingBox().move(s.x-p.getX(),s.y-p.getY(),s.z-p.getZ());
        if ((safe(s.world,b) || s.abilities.flying() && s.world.isInWorldBounds(b))
                && s.world.getWorldBorder().isWithinBounds(box) && s.world.noCollision(box))
            teleport(p,s.world,s.x,s.y,s.z,s.yaw,s.pitch);
        else {
            var spawn = server.getRespawnData();
            var spawnWorld = server.findRespawnDimension();
            BlockPos safeSpawn = spawn.pos().below();
            if (safe(spawnWorld,safeSpawn)) move(p,spawnWorld,safeSpawn);
            else move(p,level(s.room.game),waitingFloor(s.room));
            p.sendSystemMessage(Component.literal("原落点失效，已转移至安全点"));
        }
    }

    public void disconnect(ServerPlayer p) { restore(p); }
}
