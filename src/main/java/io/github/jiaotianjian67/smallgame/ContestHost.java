package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.time.Clock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.context.*;
import net.minecraft.resources.Identifier;
import net.minecraft.commands.CommandSourceStack;
import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.PlotField.Plot;
import static net.minecraft.commands.Commands.*;
import static io.github.jiaotianjian67.smallgame.BuildRound.Phase.*;

/** 单局服务器线程宿主。独立于等待厅、投影编辑区及普通对局地形。 */
final class ContestHost implements BuildRound.Host {
    private final Platform owner;
    private final Room room;
    private final ServerLevel world;
    private final BuildPlan plan;
    private final BuildRound game;
    private final GuessPlan rotation;
    private final GuessRound guess;
    private PlotField field;
    private final Plot initialPlot;
    private GuessRound.Phase previous;
    private List<String> hints=List.of();
    private String lastLine="";
    private final List<UUID> players;
    private final Map<UUID,String> names;
    private final Map<BlockPos,BlockState> written=new LinkedHashMap<>();
    private final Map<String,BlockState> palette=new HashMap<>();
    // 不执行实体、药水或桶的原版使用逻辑。非方块素材作为无数据、不可拾取的展示物。
    private final Map<UUID,Long> lastEdit=new HashMap<>();
    boolean swing(ServerPlayer p){
        return owner.now-lastEdit.getOrDefault(p.getUUID(),-10L)>1&&eraseDisplay(p);
    }
    private final Map<BlockPos,Display> ornaments=new HashMap<>();
    private final Map<UUID,Set<BlockPos>> decorations=new HashMap<>();
    private void removeOrnament(BlockPos at,UUID id){
        var list=decorations.get(id);
        if(list==null||!list.remove(at))return;
        var display=ornaments.remove(at);
        if(display!=null)display.discard();
    }
    private void clearOrnaments(){
        ornaments.values().forEach(Entity::discard);ornaments.clear();decorations.clear();
    }
    private static boolean creativeItem(ItemStack stack){
        if(stack.isEmpty())return true;
        var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key.getNamespace().equals("minecraft")&&!key.getPath().matches(".*(command_block|structure_block|structure_void|jigsaw|barrier|debug_stick|test_block|spawner|light$|knowledge_book).*");
    }
    boolean editable(ServerPlayer p,BlockPos at){return nativeBuild(p)&&within(p.getUUID(),at);}
    private boolean within(UUID id,BlockPos at){
        var pos=at.subtract(center(field.plot(id)));
        return inside(pos,field.offset,field.side,field.height);
    }
    static boolean inside(BlockPos pos,int offset,int side,int height){
        return pos.getX()>=-offset&&pos.getX()<side-offset&&pos.getZ()>=-offset&&pos.getZ()<side-offset&&pos.getY()>=0&&pos.getY()<=height;
    }
    private void decorate(ServerPlayer p,BlockHitResult hit){
        var stack=p.getMainHandItem();
        if(stack.isEmpty()||!creativeItem(stack))return;
        UUID id=p.getUUID();
        var at=hit.getBlockPos().relative(hit.getDirection());
        if(!within(id,at)||!world.getBlockState(at).isAir())return;
        var owned=decorations.computeIfAbsent(id,key->new HashSet<>());
        if(owned.size()>=64){floorNotice(id,"每块地皮最多 64 件展示物");return;}
        if(ornaments.containsKey(at))return;
        Display entity;
        if(stack.getItem() instanceof BlockItem bi&&bi.getBlock().defaultBlockState().getRenderShape()==RenderShape.MODEL){
            var model=new Display.BlockDisplay(EntityType.BLOCK_DISPLAY,world){
                @Override public boolean shouldBeSaved(){return false;}
            };
            model.setBlockState(bi.getBlock().defaultBlockState());model.setPos(at.getX(),at.getY(),at.getZ());entity=model;
        }else{
            var model=new Display.ItemDisplay(EntityType.ITEM_DISPLAY,world){
                @Override public boolean shouldBeSaved(){return false;}
            };
            model.setItemStack(new ItemStack(stack.getItem()));model.setItemTransform(ItemDisplayContext.FIXED);
            model.setPos(at.getX()+.5,at.getY()+.5,at.getZ()+.5);model.setYRot(180-p.getYRot());entity=model;
        }
        if(world.addFreshEntity(entity)){owned.add(at);ornaments.put(at,entity);}
    }
    boolean eraseDisplay(ServerPlayer p){
        if(!building(p)||ornaments.isEmpty())return false;
        var owned=decorations.get(p.getUUID());if(owned==null)return false;
        var start=p.getEyePosition();var end=start.add(p.getLookAngle().scale(5));
        var ray=world.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,
            net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        BlockPos nearest=null;double best=start.distanceToSqr(ray.getLocation())+.001;
        for(var pos:owned){
            var point=new net.minecraft.world.phys.AABB(pos).clip(start,end);
            if(point.isPresent()&&start.distanceToSqr(point.get())<best){
                best=start.distanceToSqr(point.get());nearest=pos;
            }
        }
        if(nearest==null)return false;
        removeOrnament(nearest,p.getUUID());return true;
    }
    private final Map<Integer,Villager> vendors=new HashMap<>();
    private final List<Display.TextDisplay> displays=new ArrayList<>();
    private final Map<UUID,BlockPos> resumes=new HashMap<>();
    private final Map<UUID,ItemStack[]> bags=new HashMap<>();
    private final Set<UUID> permitted=new HashSet<>();
    private final ServerBossEvent bar=new ServerBossEvent(UUID.randomUUID(),Component.empty(),BossEvent.BossBarColor.YELLOW,BossEvent.BossBarOverlay.PROGRESS);
    private final long started;
    private final TicketType tickets=new TicketType(18000L,TicketType.FLAG_LOADING);
    private final Set<net.minecraft.world.level.ChunkPos> pinned=new HashSet<>();
    private int built,scanned;
    private boolean closed,settled;
    private Plot current;
    private BuildRound.Phase phase;
    private final String token;

    private final List<PlotField.Material> materials=new ArrayList<>();
    private final List<Map.Entry<BlockPos,BlockState>> base=new ArrayList<>();

    private final int EDGE,ceiling;
    private final boolean wide;
    private final List<BlockPos> centers=new ArrayList<>();
    private List<Map.Entry<BlockPos,BlockState>> layout;
    private int seatIndex,cellIndex,sectionIndex;
    private final Map<Entity,UUID> creations=new HashMap<>();
    static boolean allowEntity(ServerLevel level,Entity entity){
        if(entity instanceof ServerPlayer||entity instanceof Display)return true;
        var host=at(level,entity.blockPosition());
        if(host==null||host.vendors.containsValue(entity))return true;
        UUID builder=host.creator(entity.blockPosition());
        if(builder==null)return false;
        host.creations.put(entity,builder);
        return true;
    }
    private void clearCreations(){
        creations.keySet().forEach(Entity::discard);creations.clear();
    }
    private void checkSpace(BlockPos center,int index){
        int x=center.getX()-32+(index%4)*16,z=center.getZ()-32+(index/4%4)*16;
        int y=center.getY()+index/16*16;
        var section=world.getChunk(x>>4,z>>4).getSection(world.getSectionIndex(y));
        if(section.hasOnlyAir())return;
        for(int dy=(index<16?1:0);dy<(index>=96?7:16);dy++)for(int dx=0;dx<16;dx++)for(int dz=0;dz<16;dz++)
            if(!section.getBlockState(dx,dy,dz).isAir())throw new IllegalStateException("建造空间存在外部修改 "+new BlockPos(x+dx,y+dy,z+dz));
    }
    private boolean internal;
    private static final Map<ServerLevel,Map<Long,ContestHost>> active=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<BlockPos,Projection>> cached=new WeakHashMap<>();
    private Projection source;
    boolean nativeBuild(ServerPlayer p){return wide&&building(p)&&p.isCreative();}
    static boolean fireProtected(ServerLevel world,BlockPos pos){return at(world,pos)!=null;}
    private boolean ready(){return wide?seatIndex==centers.size():built==base.size();}
    private static ContestHost at(ServerLevel level,BlockPos pos){
        if(!level.getServer().isSameThread()||active.isEmpty())return null;
        var map=active.get(level);
        return map==null?null:map.get(net.minecraft.world.level.ChunkPos.containing(pos).pack());
    }
    static boolean denied(ServerLevel level,BlockPos pos){
        var host=at(level,pos);
        if(host==null||host.internal)return false;
        return host.creator(pos)==null;
    }
    private UUID creator(BlockPos pos){
        if(closed||permitted.isEmpty())return null;
        for(var id:permitted)if(within(id,pos))return id;
        return null;
    }
    static void changed(ServerLevel level,BlockPos pos,BlockState state){
        var host=at(level,pos);
        if(host==null||host.internal)return;
        var id=host.creator(pos);if(id==null)return;
        // onPlace can synchronously replace the original state (lava + water).
        // The outer setBlockState returns last and must not overwrite the nested result.
        state=level.getBlockState(pos);
        host.record(pos.immutable(),state);
        host.field.observed(id,host.local(host.field.plot(id),pos),state.isAir()?PlotField.AIR:host.code(state));
    }
    private BlockState initial(BlockPos at){
        return at.getY()==144?Blocks.WHITE_TERRACOTTA.defaultBlockState():Blocks.AIR.defaultBlockState();
    }
    private void record(BlockPos pos,BlockState state){
        if(state==initial(pos))written.remove(pos);else written.put(pos,state);
    }
    private void install(BlockPos pos,BlockState state){
        internal=true;
        try{Arenas.put(world,pos,state,Arenas.COPY_FLAGS);}finally{internal=false;}
    }
    static List<Map.Entry<BlockPos,BlockState>> layout(Projection projection){
        var cells=(SceneBlocks)projection.blocks();
        if(!projection.exact()||cells.size()>250000)throw new IllegalArgumentException("请校验建筑模板摘要及体积");
        var origin=cells.bounds.low().offset(61,2,61);
        var result=new ArrayList<Map.Entry<BlockPos,BlockState>>();
        for(var e:cells.entrySet()){
            var p=e.getKey().subtract(origin);
            if(p.getX() < -61||p.getX()>60||p.getZ() < -61||p.getZ()>60||p.getY() < -2||p.getY()>133)
                throw new IllegalArgumentException("建筑模板范围错误");
            boolean floor=p.getX()>=-32&&p.getX()<32&&p.getZ()>=-32&&p.getZ()<32;
            if(floor&&p.getY()==-1)continue;
            if(floor&&p.getY()>0&&p.getY()<103)throw new IllegalArgumentException("建造区存在装饰 "+p);
            result.add(Map.entry(p,e.getValue()));
        }
        for(int x=-32;x<32;x++)for(int z=-32;z<32;z++){
            if(!cells.getOrDefault(origin.offset(x,0,z),Blocks.AIR.defaultBlockState()).is(Blocks.WHITE_TERRACOTTA)
                ||!cells.getOrDefault(origin.offset(x,103,z),Blocks.AIR.defaultBlockState()).is(Blocks.BARRIER))
                throw new IllegalArgumentException("建筑模板底板或顶盖缺失");
            result.add(Map.entry(new BlockPos(x,-1,z),Blocks.BEDROCK.defaultBlockState()));
        }
        result.sort(Comparator.comparingLong(e->net.minecraft.world.level.ChunkPos.containing(e.getKey()).pack()));
        return result;
    }
    private void printPlots(){
        int chunks=0;
        var saved=cached.computeIfAbsent(world,k->new HashMap<>());
        for(int budget=4096;budget>0&&!ready();){
            var center=centers.get(seatIndex);
            boolean reuse=saved.get(center)==source;
            if(cellIndex==(reuse?64:layout.size())){
                // 只扫描内侧 4×4 区块，纯空气区段常数时间跳过。复租也不接管服内编辑。
                int end=Math.min(112,sectionIndex+16);
                while(sectionIndex<end)checkSpace(center,sectionIndex++);
                if(sectionIndex<112)return;
                saved.put(center,source);cellIndex=sectionIndex=0;seatIndex++;continue;
            }
            var pos=reuse?center.offset(cellIndex%8*16-64,0,cellIndex/8*16-64):center.offset(layout.get(cellIndex).getKey());
            var chunk=net.minecraft.world.level.ChunkPos.containing(pos);
            if(!pinned.contains(chunk)){
                if(chunks++>=4)return;
                var prior=active.computeIfAbsent(world,k->new HashMap<>()).putIfAbsent(chunk.pack(),this);
                if(prior!=null&&prior!=this)throw new IllegalStateException("地皮正在使用");
                pinned.add(chunk);world.getChunkSource().addTicketWithRadius(tickets,chunk,0);
            }
            if(!reuse){
                var state=layout.get(cellIndex).getValue();
                var old=world.getBlockState(pos);
                if(old!=state){
                    if(!old.isAir())throw new IllegalStateException("建筑模板区域被占用 "+pos);
                    install(pos,state);
                }
            }
            cellIndex++;budget--;
        }
    }
    ContestHost(Platform owner,Room room){
        this.owner=owner;this.room=room;started=owner.now;
        rotation=room.pack.data().getAsJsonObject("rules").has("guess")?GuessPlan.read(room.pack,owner.catalog.values()):null;
        plan=rotation==null?BuildPlan.read(room.pack):null;world=owner.arenas.level(room.pack.id());
        players=List.copyOf(room.members.keySet());names=Map.copyOf(room.members);
        token=room.match.toString().substring(0,8);
        game=rotation!=null?null:new BuildRound(room.match,plan,players,new Random(room.match.getMostSignificantBits()),this,
            owner.recentTopics.getOrDefault(room.pack.id(),Set.of()),owner.winningTopics.getOrDefault(room.pack.id(),List.of()));
        guess=rotation==null?null:new GuessRound(rotation,room.modes.indexOf(room.selectedMode()),players,
            owner.guessHistory,owner.guessFirst.get(room.key),room.match.getLeastSignificantBits(),started,
            owner.cycle(room.pack.id(),room.modes.indexOf(room.selectedMode())));
        field=guess==null?game.field:new PlotField(rotation.stride,rotation.template,List.of(guess.board().builder()),this);
        wide=field.side==64;EDGE=wide?60:21;ceiling=wide?103:36;
        initialPlot=guess==null?null:field.plot(guess.board().builder());
        palette.put(PlotField.AIR,Blocks.AIR.defaultBlockState());
        for(Block block:BuiltInRegistries.BLOCK){
            var state=block.defaultBlockState();
            if(!safe(state))continue;
            String id=code(state);
            if(block!=Blocks.TNT&&!(block instanceof FallingBlock)&&state.isCollisionShapeFullBlock(world,BlockPos.ZERO))
                materials.add(new PlotField.Material(id,id.matches(".*(planks|wood|log|bamboo|stem|hyphae).*")?"木材":
                    id.matches(".*(wool|concrete|terracotta|stained).*")?"彩色":"石材",block.getName().getString()));
        }
        Map<BlockPos,BlockState> decor=Map.of();
        String template=rotation==null?plan.template():rotation.template;
        if(!template.equals("generated")){
            var model=owner.arenas.scenes.models().get(template);
            if(model==null||model.model()==null||model.model().skipped()!=0||!wide&&model.model().blocks().size()>4096)
                throw new IllegalArgumentException("建筑地皮外圈模板不可用");
            if(wide){
                source=model.model();layout=layout(source);
                for(var id:guess==null?players:List.of(guess.board().builder())){
                    var center=center(field.plot(id));centers.add(center);
                    Arenas.check(world,center.offset(-61,-2,-61));Arenas.check(world,center.offset(60,133,60));
                }
                return;
            }
            decor=model.model().blocks();
            for(var pos:decor.keySet()){
                int d=Math.max(Math.abs(pos.getX()),Math.abs(pos.getZ()));
                if(d<17||d>18||pos.getY()<2||pos.getY()>32||
                        pos.getX()==0&&Math.abs(pos.getZ())==17)throw new IllegalArgumentException("外圈模板越界或覆盖锚点");
            }
        }
        for(UUID id:guess==null?players:List.of(guess.board().builder())){
            var c=center(field.plot(id));
            decor.forEach((pos,state)->base.add(Map.entry(c.offset(pos),state)));
            Arenas.check(world,c.offset(-EDGE,-2,-EDGE));Arenas.check(world,c.offset(EDGE,36,EDGE));
            for(int x=-17;x<=17;x++)for(int z=-17;z<=17;z++){
                int d=Math.max(Math.abs(x),Math.abs(z));
                if(d<=13){putBase(c.offset(x,-1,z),Blocks.BARRIER);putBase(c.offset(x,0,z),Blocks.WHITE_TERRACOTTA);}
                else putBase(c.offset(x,0,z),d==14?Blocks.QUARTZ_BLOCK:d==17?Blocks.WAXED_CUT_COPPER:Blocks.DARK_OAK_PLANKS);
                if(d==17)putBase(c.offset(x,1,z),Blocks.GLASS);
            }
        }
    }
    private void putBase(BlockPos p,Block b){base.add(Map.entry(p,b.defaultBlockState()));}
    private BlockPos center(Plot plot){
        return new BlockPos(4096+room.slot*1536+plot.origin().x(),144,(wide?8192:4096)+plot.origin().z());
    }
    static boolean safe(BlockState s){
        var b=s.getBlock();String path=BuiltInRegistries.BLOCK.getKey(b).getPath();
        // 只写默认或朝向状态，永不使用客户端方块实体数据或执行物品 useOn。
        if(!(b.asItem() instanceof BlockItem)||s.isAir()||!s.getFluidState().isEmpty())return false;
        if(path.matches(".*(command_block|structure_block|jigsaw|barrier|portal|piston|tripwire|sculk_sensor|sculk_shrieker|fire$|light$|debug|respawn_anchor|cactus|magma_block|powder_snow|sweet_berry|pressure_plate|frosted_ice|test_block|spawner|vault).*"))return false;
        return !s.hasBlockEntity()||path.matches(".*(chest|barrel|furnace|smoker|shulker_box|sign|banner|skull|head|bed|decorated_pot|bookshelf|enchanting_table|ender_chest|brewing_stand|jukebox|loom|bell|crafter|dispenser|dropper|hopper|campfire)");
    }
    private String code(BlockState s){
        String key=BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        if(!s.getProperties().isEmpty())key+=s.getValues()
            .map(e->e.property().getName()+"="+e.valueName()).sorted()
            .collect(java.util.stream.Collectors.joining(",","[","]"));
        palette.putIfAbsent(key,s);return key;
    }
    private static Block material(ItemStack stack){
        if(stack.getItem() instanceof BlockItem bi&&safe(bi.getBlock().defaultBlockState()))return bi.getBlock();
        return null;
    }
    public boolean allowed(String state,boolean floor){
        var s=palette.get(state);
        return s!=null&&!s.is(Blocks.TNT)&&safe(s)&&(!floor||s.isCollisionShapeFullBlock(world,BlockPos.ZERO)&&!(s.getBlock() instanceof FallingBlock));
    }
    private void change(BlockPos pos,BlockState state){
        var old=written.get(pos);
        if(old==null?!world.getBlockState(pos).isAir():world.getBlockState(pos)!=old)throw new IllegalStateException("地皮出现外部方块 "+pos);
        Arenas.put(world,pos,state,Arenas.COPY_FLAGS);
        if(state.isAir())written.remove(pos);else written.put(pos,state);
    }
    public boolean write(Plot plot,Pos local,String state){
        var pos=center(plot).offset(local.x(),local.y(),local.z());
        if(!wide){change(pos,palette.get(state));return true;}
        var next=palette.get(state);
        if(world.getBlockState(pos)!=written.getOrDefault(pos,initial(pos)))throw new IllegalStateException("地皮存在外部修改 "+pos);
        install(pos,next);record(pos,next);
        if(!permitted.isEmpty()){
            world.updateNeighborsAt(pos,next.getBlock());
            if(next.getBlock() instanceof FallingBlock)world.scheduleTick(pos,next.getBlock(),2);
        }
        return true;
    }
    private void prepare(){
        int width=2*EDGE+1,volume=width*width*37;
        int chunks=0;
        for(int i=0;i<8192&&scanned<volume*(guess==null?players.size():1);i++,scanned++){
            var c=center(guess==null?field.plot(players.get(scanned/volume)):initialPlot);
            int k=scanned%volume;
            var pos=c.offset(k%width-EDGE,k/(width*width)-1,k/width%width-EDGE);
            var chunk=net.minecraft.world.level.ChunkPos.containing(pos);
            if(!pinned.contains(chunk)){
                if(chunks++>=4)return;
                pinned.add(chunk);owner.arenas.contestChunk(world,chunk,true);world.getChunkSource().addTicketWithRadius(tickets,chunk,0);
            }
            if(!world.getBlockState(pos).isAir())throw new IllegalStateException("地皮被占用 "+pos);
        }
        if(scanned<volume*(guess==null?players.size():1))return;
        for(int i=0;i<512&&built<base.size();i++,built++){
            var item=base.get(built);change(item.getKey(),item.getValue());
        }
    }
    public boolean prepared(UUID id,Plot plot,String template){return ready();}
    private void warp(ServerPlayer p,Plot plot,boolean viewing){
        var c=center(plot);var pos=viewing?plot.viewer():plot.spawn();
        BlockPos to=c.offset(pos.x(),pos.y(),pos.z());
        if(!viewing)to=resumes.getOrDefault(p.getUUID(),to);
        else if(wide){
            // Stagger the audience so other players do not all spawn inside the camera.
            int seat=Math.max(0,players.indexOf(p.getUUID()));
            int cols=Math.min(8,players.size());
            var spot=to.offset((seat%cols)*2-cols+1,(seat/cols)*2,seat/cols);
            if(world.getBlockState(spot).isAir()&&world.getBlockState(spot.above()).isAir())to=spot;
        }
        if(!to.closerThan(c,wide?145:45)||!world.getBlockState(to).isAir()||!world.getBlockState(to.above()).isAir())to=c.offset(0,3,15);
        float yaw=viewing&&wide?180-(float)Math.toDegrees(Math.atan2(to.getX()-c.getX(),to.getZ()-c.getZ())):180;
        Arenas.teleport(p,world,to.getX()+.5,to.getY()+.1,to.getZ()+.5,yaw,viewing?24:0);
    }
    private void empty(ServerPlayer p){
        p.closeContainer();p.inventoryMenu.setCarried(ItemStack.EMPTY);p.getInventory().clearContent();
        p.inventoryMenu.sendAllDataToRemote();
    }
    public void creative(UUID id,boolean on){
        ServerPlayer p=owner.player(id);
        if(on)permitted.add(id);else permitted.remove(id);
        if(p==null)return;
        empty(p);
        p.setGameMode(on?GameType.CREATIVE:guess!=null?GameType.SPECTATOR:GameType.ADVENTURE);
        p.getAbilities().mayfly=true;p.getAbilities().invulnerable=true;p.getAbilities().flying=true;p.onUpdateAbilities();
        InventoryLock.sync(p,!on);
        if(on){
            hideHand(p,false);
            var items=bags.remove(id);
            if(items!=null)for(int i=0;i<9;i++)p.getInventory().setItem(i,items[i]);
            else p.getInventory().setItem(0,new ItemStack(Items.QUARTZ_BLOCK,64));
            p.inventoryMenu.sendAllDataToRemote();warp(p,field.plot(id),false);
        }
    }
    boolean building(ServerPlayer p){return !closed&&(guess==null||guess.canBuild(p.getUUID()))&&permitted.contains(p.getUUID())&&p.level()==world;}
    void slot(ServerPlayer p,ServerboundSetCreativeModeSlotPacket packet){
        int index=packet.slotNum();
        if(building(p)&&index>=9&&index<=44&&p.containerMenu==p.inventoryMenu){
            var stack=packet.itemStack();
            if(creativeItem(stack)){
                p.inventoryMenu.getSlot(index).set(stack.isEmpty()?ItemStack.EMPTY:new ItemStack(stack.getItem(),Math.clamp(stack.getCount(),1,stack.getMaxStackSize())));
                p.inventoryMenu.broadcastChanges();return;
            }
        }
        p.inventoryMenu.sendAllDataToRemote();
    }
    void pick(ServerPlayer p,BlockPos pos){
        if(!building(p)||!p.isWithinBlockInteractionRange(pos,0))return;
        var state=world.getBlockState(pos);
        if(safe(state)){p.getInventory().setItem(p.getInventory().getSelectedSlot(),new ItemStack(state.getBlock().asItem(),64));p.inventoryMenu.sendAllDataToRemote();}
    }
    private Pos local(Plot plot,BlockPos at){
        var q=at.subtract(center(plot));return new Pos(q.getX(),q.getY(),q.getZ());
    }
    // Resolve connected shapes and support loss locally. No unrestricted physics outside the plot.
    private void neighbors(UUID id,BlockPos at){
        var queue=new java.util.ArrayDeque<BlockPos>();
        queue.add(at);
        for(int n=0;n<32&&!queue.isEmpty();n++){
            var origin=queue.remove();
            for(var dir:net.minecraft.core.Direction.values()){
                var pos=origin.relative(dir);
                var old=written.get(pos);
                if(old==null||!within(id,pos)||world.getBlockState(pos)!=old)continue;
                var next=Block.updateFromNeighbourShapes(old,world,pos);
                if(next!=old&&(next.isAir()||safe(next))&&field.reshape(id,local(field.plot(id),pos),next.isAir()?PlotField.AIR:code(next)))queue.add(pos);
            }
        }
    }
    private boolean paired(ServerPlayer p,BlockPos at,BlockState state,boolean remove){
        BlockPos other;
        BlockState matching;
        if(state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)){
            var half=net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
            other=state.getValue(half)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER?at.above():at.below();
            matching=state.cycle(half);
        }else if(state.getBlock() instanceof BedBlock){
            var face=state.getValue(BedBlock.FACING);
            other=at.relative(state.getValue(BedBlock.PART)==net.minecraft.world.level.block.state.properties.BedPart.FOOT?face:face.getOpposite());
            matching=state.cycle(BedBlock.PART);
        }else return false;
        UUID id=p.getUUID();var plot=field.plot(id);
        if(!within(id,at)||!within(id,other))return true;
        if(remove&&world.getBlockState(other)!=matching)return false;
        if(!remove&&!world.getBlockState(other).isAir())return true;
        if(field.pair(id,plot.seat(),local(plot,at),remove?PlotField.AIR:code(state),local(plot,other),remove?PlotField.AIR:code(matching))){
            neighbors(id,at);neighbors(id,other);
            editSound(p,at,state,remove);
            removeOrnament(at,id);removeOrnament(other,id);
        }
        p.connection.send(new ClientboundBlockUpdatePacket(world,other));
        return true;
    }
    private void editSound(ServerPlayer actor,BlockPos at,BlockState state,boolean remove){
        // Creative clients predict their own sounds. Only viewers share the active plot.
        if(guess==null)return;
        each(viewer->{
            if(viewer!=actor&&viewer.level()==world&&at.closerToCenterThan(viewer.position(),16))
                room.sounds.block(viewer,at,state,remove,owner.now);
        });
    }
    void edit(ServerPlayer p,BlockPos pos,BlockHitResult hit){
        if(p.level()!=world)return;
        if(!p.isWithinBlockInteractionRange(pos,1)){
            if(building(p)&&p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>144)
                owner.session(p).fair.incident(p,owner,IncidentWindow.Kind.PLACING);
            return;
        }
        BlockPos target=pos;
        try{
            if(!building(p)||p.containerMenu!=p.inventoryMenu)return;
            lastEdit.put(p.getUUID(),owner.now);
            if(hit==null&&(eraseDisplay(p)||paired(p,pos,world.getBlockState(pos),true)))return;
            String state=PlotField.AIR;
            if(hit!=null){
                if(guess!=null&&guess.isAnswerItem(p.getUUID(),BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).getPath())){
                    floorNotice(p.getUUID(),"不能直接放置本轮答案，请用其他材料搭建");return;
                }
                var block=material(p.getMainHandItem());if(block==Blocks.TNT||block==null){decorate(p,hit);return;}
                var ctx=new BlockPlaceContext(p,InteractionHand.MAIN_HAND,new ItemStack(block.asItem()),hit);
                target=ctx.getClickedPos();
                if(!world.getBlockState(target).isAir()&&!world.getBlockState(target).canBeReplaced(ctx))return;
                BlockState placed=block.getStateForPlacement(ctx);
                if(placed==null||!safe(placed)){floorNotice(p.getUUID(),"此处不能放置该方块");return;}
                if(!placed.getCollisionShape(world,target).isEmpty()
                    &&net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(placed.getCollisionShape(world,target).move(target.getX(),target.getY(),target.getZ()),net.minecraft.world.phys.shapes.Shapes.create(p.getBoundingBox()),net.minecraft.world.phys.shapes.BooleanOp.AND))return;
                if(paired(p,target,placed,false))return;
                state=code(placed);
            }
            UUID id=p.getUUID();Plot plot=field.plot(id);
            var local=target.subtract(center(plot));
            var heard=hit==null?world.getBlockState(target):palette.get(state);
            if(field.edit(id,plot.seat(),new Pos(local.getX(),local.getY(),local.getZ()),state)){
                neighbors(id,target);
                editSound(p,target,heard,hit==null);
                removeOrnament(target,id);
            }else if(hit!=null)floorNotice(id,"请在自己的地皮内放置，底板需先挖空");
        }finally{
            p.connection.send(new ClientboundBlockUpdatePacket(world,pos));
            if(hit!=null)p.connection.send(new ClientboundBlockUpdatePacket(world,pos.relative(hit.getDirection())));
        }
    }

    public void floorNotice(UUID id,String message){
        var p=owner.player(id);if(p!=null)p.sendSystemMessage(Component.literal(message));
    }
    private static Component link(String text,String command){
        return Component.literal(" ["+text+"] ").withColor(0x65e6c2).withStyle(s->s.withClickEvent(new ClickEvent.RunCommand("/sgbuild "+command)));
    }
    private static Api.Button button(String label,String op,String icon){
        return new Api.Button(label,"contest "+op,"minecraft:"+icon);
    }
    private static void panel(ServerPlayer p,String name,String hint,List<Api.Button> buttons){
        var platform=SmallGame.live;
        if(!p.hasDisconnected()){
            buttons.add(new Api.Button("关闭","dismiss","minecraft:barrier"));
            var session=platform.session(p);
            var contest=SmallGame.contest(p);
            long end=contest==null?0:contest.menuEnd();
            session.contestView=new Api.View("","contest",name,
                List.of(new Api.Field("contest","提示",hint,"minecraft:bricks")),List.copyOf(buttons),platform.now,end,0);
            platform.open(p,"contest");
        }
    }
    private long menuEnd(){
        if(room.awards!=null)return 0;
        long ticks;
        if(guess!=null){
            var board=guess.board();
            if(board.frozen())return 0;
            ticks=board.remaining();
        }else ticks=game.screen(players.getFirst()).remaining();
        return ticks>0?owner.now+ticks:0;
    }
    private void dismiss(){
        each(p->{if(owner.session(p).page.equals("contest"))owner.close(p);});
    }
    private final Map<UUID,Integer> choices=new HashMap<>();
    private void ballot(ServerPlayer p){
        var s=game.screen(p.getUUID());
        var options=new ArrayList<Api.Button>();
        if(s.phase()!=VOTE)return;
        var icons=List.of("bricks","oak_planks","redstone","diamond","nether_star");
        for(int i=0;i<5;i++){
            String label=(choices.getOrDefault(p.getUUID(),-1)==i?"✓ ":"")+s.options().get(i)+" · "+s.votes().get(i)+" 票";
            options.add(button(label,token+" vote "+i,icons.get(i)));
        }
        panel(p,"选择建筑主题","五选一 · 截止前可改票 · /sgbuild 重开",options);
    }
    private void menu(ServerPlayer p,String category,String query,int page){
        var plot=field.plot(p.getUUID());
        if(!building(p)||p.distanceToSqr(vendors.get(plot.seat()))>36){owner.close(p);return;}
        var m=field.menu(p.getUUID(),plot.seat(),materials,category,query,page);
        var options=new ArrayList<Api.Button>();
        for(var item:m.items()){
            var key=item.state().split("\\[",2)[0].substring(10);
            options.add(button((m.current().equals(item.state())?"✓ ":"")+item.label(),token+" floor "+item.state(),key));
        }
        for(String name:List.of("全部","最近","常用","木材","彩色","石材"))
            options.add(button(name,token+" menu "+name+" 0",name.equals(category)?"lime_dye":"book"));
        options.add(button("恢复白陶瓦",token+" floor "+PlotField.BASE,"white_terracotta"));
        if(page>0)options.add(button("上一页",token+" menu "+category+" "+(page-1)+" "+query,"arrow"));
        if(page+1<m.pages())options.add(button("下一页",token+" menu "+category+" "+(page+1)+" "+query,"arrow"));
        var block=palette.get(m.current());
        panel(p,"换底 · "+category+"  "+(page+1)+"/"+m.pages(),
            "当前 "+(block==null?"白色陶瓦":block.getBlock().getName().getString())+" · 搜索 /sgbuild find 关键词",options);
    }

    boolean createdEntity(ServerPlayer p,int entity){
        var target=world.getEntity(entity);
        return target!=null&&p.getUUID().equals(creations.get(target))&&editable(p,target.blockPosition());
    }
    boolean merchant(ServerPlayer p,int entity){
        if(!building(p))return false;
        for(var e:vendors.entrySet())if(e.getValue().getId()==entity){
            if(p.distanceToSqr(e.getValue())>36)return true;
            UUID id=p.getUUID();
            if(field.plot(id).seat()!=e.getKey()){floorNotice(id,"只能更换自己的地皮底板");return true;}
            if(p.getMainHandItem().isEmpty())menu(p,"全部","",0);
            else{
                var block=material(p.getMainHandItem());
                if(block==null)floorNotice(id,"请手持完整建筑方块，或空手选择");
                else floor(p,code(block.defaultBlockState()));
            }
            return true;
        }
        return false;
    }
    private void floor(ServerPlayer p,String state){
        UUID id=p.getUUID();
        var vendor=vendors.get(field.plot(id).seat());
        if(vendor==null||p.distanceToSqr(vendor)>36){floorNotice(id,"请靠近自己的换底村民");return;}
        var material=palette.get(state);
        if(!wide&&guess!=null&&material!=null&&guess.isAnswerItem(id,BuiltInRegistries.BLOCK.getKey(material.getBlock()).getPath())){
            floorNotice(id,"不能用本轮答案换底，请选其他材料");return;
        }
        if(field.floor(id,field.plot(id).seat(),state))floorNotice(id,"正在更换底板");
        if(owner.session(p).page.equals("contest"))owner.close(p);
    }
    private void prompt(ServerPlayer p){
        if(guess!=null){if(current!=null){
                if(guess.canBuild(p.getUUID()))title(p,"你是建筑师 · 继续建造");
                guessPrompt(p);
            }return;}
        var s=game.screen(p.getUUID());
        if(s.phase()==VOTE){
            ballot(p);
            p.sendSystemMessage(Component.literal("主题投票 · 点击选择，截止前可改票"));
            for(int i=0;i<5;i++)p.sendSystemMessage(link(s.options().get(i),token+" vote "+i));
        }else if(s.phase()==REVIEW){
            if(!s.canRate()){p.sendSystemMessage(Component.literal("自己的作品 · 无需评分"));return;}
            p.sendSystemMessage(Component.literal("第 3–7 格右键染料评分 · 截止前可改票"));return;
        }else if(s.phase()==BUILD)p.sendSystemMessage(Component.literal("主题 · "+s.theme()+"  创造栏选方块，右键村民换底，至少建造 "+plan.minimumBlocks()+" 格"));
        p.sendSystemMessage(Component.literal("按 T 点击选项 · /sgbuild 重显").append(link("离开",token+" leave")));
    }
    static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher){
        dispatcher.register(literal("sgbuild").executes(c->handle(c.getSource(),""))
            .then(argument("args",com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                .executes(c->handle(c.getSource(),c.getArgument("args",String.class)))));
    }
    static int handle(CommandSourceStack src,String input){
        try{
            var p=src.getPlayerOrException();var platform=SmallGame.live;
            var a=input.split(" ",5);
            if(a[0].equals("points")){
                p.sendSystemMessage(Component.literal("建筑赛累计积分 · "+platform.career.stats(p.getUUID()).total.points));return 1;
            }
            if(a[0].equals("gallery")&&Routes.admin(src)&&!platform.seats.containsKey(p.getUUID())){
                var store=platform.gallery();
                var list=store.gallery(p.getUUID());
                if(a.length==1){
                    var buttons=new ArrayList<Api.Button>();
                    for(var e:list.stream().limit(12).toList()){
                        String key=e.match()+" "+e.rank();
                        String label=e.match().toString().substring(0,5)+" #"+e.rank();
                        if(!e.permanent())buttons.add(button("精选 "+label,"gallery pin "+key,"nether_star"));
                        buttons.add(button("导出 "+label,"gallery export "+key,"book"));
                    }
                    panel(p,"作品馆 · 共 "+list.size()+" 件","管理员 · 最新 12 件 · 导出至 smallgame/exports",buttons);
                    for(var e:list.stream().limit(30).toList()){
                        String key=e.match()+" "+e.rank();
                        p.sendSystemMessage(Component.literal(e.match().toString().substring(0,8)+" 第 "+e.rank()+" 名")
                            .append(link(e.permanent()?"已精选":"精选","gallery pin "+key)).append(link("导出","gallery export "+key)));
                    }
                }else if(a.length==4){
                    var entry=list.stream().filter(e->e.match().toString().equals(a[2])&&Integer.toString(e.rank()).equals(a[3])).findFirst().orElseThrow();
                    if(a[1].equals("pin"))store.pin(p.getUUID(),entry);
                    else if(a[1].equals("export")){
                        var path=Files.createDirectories(platform.root.resolve("exports")).resolve(entry.match()+"-"+entry.rank()+".litematic");
                        Files.write(path,store.export(p.getUUID(),entry),StandardOpenOption.CREATE_NEW);
                    }else return 0;
                    platform.close(p);p.sendSystemMessage(Component.literal("作品操作完成"));
                }
                return 1;
            }
            var room=platform.seats.get(p.getUUID());if(room==null||room.contest==null||room.guests.contains(p.getUUID()))return 0;
            var host=room.contest;
            if(input.isBlank()){host.prompt(p);return 1;}
            if(a[0].equals("find")&&host.building(p)){host.menu(p,"全部",input.substring(5),0);return 1;}
            if(!a[0].equals(host.token))return 0;
            if(host.guess!=null){
                if(a[1].equals("choose")){
                    int slot=Integer.parseInt(a[3]);
                    if(!host.guess.pick(p.getUUID(),Long.parseLong(a[2]),slot,platform.now))return 0;
                    if(host.guess.board().phase()==GuessRound.Phase.PICK)host.guessPrompt(p);else platform.close(p);
                    return 1;
                }
                if(a[1].equals("vote")||a[1].equals("rate"))return 0;
            }
            Boolean success=switch(a[1]){
                case "vote"->host.game.vote(p.getUUID(),Integer.parseInt(a[2]));
                case "rate"->false;
                case "leave"->{platform.act(p,"leave");yield null;}
                case "floor"->{if(host.building(p))host.floor(p,a[2]);yield null;}
                case "menu"->{if(host.building(p))host.menu(p,a[2],a.length==5?a[4]:"",Integer.parseInt(a[3]));yield null;}
                default->false;
            };
            if(success==null)return 1;
            if(success){
                host.choices.put(p.getUUID(),Integer.parseInt(a[a.length-1]));
                if(a[1].equals("vote"))host.each(q->{if(platform.session(q).page.equals("contest"))host.ballot(q);});
                else platform.close(p);
            }else if(platform.session(p).page.equals("contest"))platform.close(p);
            p.sendSystemMessage(Component.literal(success?"已记录，截止前可以改票":"本次投票无效"));
            return success?1:0;
        }catch(Exception ex){src.sendFailure(Component.literal("操作已失效或参数错误"));return 0;}
    }
    private void addProps(Plot plot){
        var c=center(plot);
        var npc=new Villager(EntityType.VILLAGER,world){
            @Override public boolean shouldBeSaved(){return false;}
            @Override public boolean isPushable(){return false;}
            @Override public boolean canUsePortal(boolean passengers){return false;}
        };
        npc.setNoAi(true);npc.setInvulnerable(true);npc.setNoGravity(true);npc.setSilent(true);
        npc.setCustomName(Component.literal("右键换底 · 空手浏览"));npc.setCustomNameVisible(true);
        npc.setPos(c.getX()+plot.vendor().x()+.5,c.getY()+(wide?0:1),c.getZ()+.5);
        vendors.put(plot.seat(),npc);
        if(!world.addFreshEntity(npc))throw new IllegalStateException("换底村民生成失败");
        var label=new Display.TextDisplay(EntityType.TEXT_DISPLAY,world){
            @Override public boolean shouldBeSaved(){return false;}
        };
        label.setPos(c.getX()+.5,c.getY()+10,c.getZ()+plot.screen().z());
        label.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        label.setTransformation(new com.mojang.math.Transformation(null,null,new org.joml.Vector3f(4f),null));
        displays.add(label);
        if(!world.addFreshEntity(label))throw new IllegalStateException("大屏生成失败");
    }
    private void title(ServerPlayer p,String text){
        p.connection.send(new ClientboundSetTitlesAnimationPacket(3,24,5));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text).withColor(0xffdc82)));
    }
    public void alert(int seconds,boolean title){
        each(p->{String text=seconds==0?"建造结束":"剩余 "+seconds+" 秒";if(title)title(p,text);p.sendSystemMessage(Component.literal(text));});
    }
    private void each(java.util.function.Consumer<ServerPlayer> f){
        for(var id:room.members.keySet()){
            var p=owner.player(id);
            if(p!=null&&!room.offline.containsKey(id))f.accept(p);
        }
    }

    private long lastShortcut=-1;
    private final Set<UUID> usedShortcuts=new HashSet<>();
    private static final List<Item> DYES=List.of(Items.RED_DYE,Items.ORANGE_DYE,Items.YELLOW_DYE,Items.LIME_DYE,Items.GREEN_DYE);
    private static final List<String> GRADES=List.of("糟糕 · 1 分","一般 · 4 分","不错 · 8 分","优秀 · 16 分","传奇 · 18 分");
    private void hideHand(ServerPlayer p,boolean hide){
        if(guess==null||p.hasDisconnected())return;
        var session=owner.session(p);
        if(session.hideGuessHand==hide)return;
        session.hideGuessHand=hide;
        var key=io.github.jiaotianjian67.smallgame.mixin.EntityFlags.smallgameFlags();
        p.connection.send(new ClientboundSetEntityDataPacket(p.getId(),List.of(
            net.minecraft.network.syncher.SynchedEntityData.DataValue.create(key,p.getEntityData().get(key)))));
        if(hide&&!Wire.enhanced(p)&&p.getInventory().getSelectedSlot()==0){
            p.getInventory().setSelectedSlot(1);p.connection.send(new ClientboundSetHeldSlotPacket(1));
        }
    }
    boolean guessing(){return guess!=null&&!closed;}
    private void tools(ServerPlayer p){
        if(building(p)||closed)return;
        if(guess!=null){
            p.setGameMode(GameType.SPECTATOR);p.setCamera(p);
            FollowRail.controls(p);
        }
        var inv=p.getInventory();
        var compass=new ItemStack(Items.COMPASS);
        compass.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal("§b控制面板 §7· 右键打开"));
        if(guess!=null)compass.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
            net.minecraft.world.item.component.CustomData.of(handMarker()));
        inv.setItem(0,compass);hideHand(p,guess!=null);
        boolean rate=game!=null&&game.screen(p.getUUID()).canRate();
        if(rate&&inv.getSelectedSlot()>=2&&inv.getSelectedSlot()<=6){
            inv.setSelectedSlot(1);p.connection.send(new ClientboundSetHeldSlotPacket(1));
        }
        for(int i=0;i<5;i++){
            var stack=rate?new ItemStack(DYES.get(i)):ItemStack.EMPTY;
            if(rate)stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal(GRADES.get(i)+" · 右键评分"));
            inv.setItem(2+i,stack);
        }
        p.inventoryMenu.broadcastChanges();
    }
    private static net.minecraft.nbt.CompoundTag handMarker(){
        var tag=new net.minecraft.nbt.CompoundTag();tag.putBoolean("sg_guess_view",true);return tag;
    }
    void shortcut(ServerPlayer p){
        if(room.guests.contains(p.getUUID()))return;
        if(building(p)||closed||p.containerMenu!=p.inventoryMenu)return;
        if(lastShortcut!=owner.now){lastShortcut=owner.now;usedShortcuts.clear();}
        if(!usedShortcuts.add(p.getUUID()))return;
        int slot=p.getInventory().getSelectedSlot();
        if(slot==0){
            if(phase==VOTE||guess!=null&&guess.prompt(p.getUUID())!=null){prompt(p);return;}
            var buttons=new ArrayList<Api.Button>();
            buttons.add(button("离开房间",token+" leave","oak_door"));
            panel(p,room.pack.name(),guess==null?"观察作品 · 评分阶段右键染料投票":"观察建筑 · 聊天输入答案",buttons);
        }else if(slot>=2&&slot<=6&&game!=null&&p.getMainHandItem().is(DYES.get(slot-2))){
            var s=game.screen(p.getUUID());
            if(s.canRate()&&game.rate(p.getUUID(),s.number(),slot-2)){
                choices.put(p.getUUID(),slot-2);floorNotice(p.getUUID(),"已评分 · "+GRADES.get(slot-2)+" · 截止前可改");
            }
        }
    }
    public boolean reviewReady(Plot target){

        current=target;
        each(p->{p.getAbilities().mayfly=p.getAbilities().flying=true;p.onUpdateAbilities();warp(p,target,true);if(game.phase()==TRANSFER)title(p,wide?"观摩评分 · 右键染料":"观察作品 · 10 秒后评分");});
        return true;
    }
    private void tab(ServerPlayer p,boolean hide){
        var session=owner.session(p);
        // Entity privacy is handled by SmallGame.concealed. TAB reveals no plot ownership.
        session.tabFull=true;
    }
    private BlockPos audienceOrigin(){
        return center(current!=null?current:guess==null?field.plot(players.getFirst()):initialPlot);
    }
    private void flyToPlot(ServerPlayer p){
        var c=audienceOrigin();
        Arenas.teleport(p,world,c.getX()+.5,c.getY()+10,c.getZ()+17.5,180,26);
    }
    void admitObserver(ServerPlayer p){
        owner.close(p);p.closeContainer();owner.session(p).bar.update(p,false,null);
        owner.session(p).vanilla.clearSide(p);empty(p);RoleRuntime.locator(p,true);
        owner.arenas.contestEnter(p);
        p.setGameMode(GameType.SPECTATOR);
        if(!p.isSpectator())throw new IllegalStateException("观战切换失败");
        p.setCamera(p);flyToPlot(p);tab(p,true);
        if(!Wire.enhanced(p))bar.addPlayer(p);
    }
    void leaveObserver(ServerPlayer p){p.setCamera(p);resetPlayer(p);}
    void observeGuests(){
        if(room.guests.isEmpty())return;
        var c=audienceOrigin();
        int dx=guess==null&&current==null?Math.min(7,players.size()-1)*plan.stride():0;
        int dz=guess==null&&current==null?(players.size()-1)/8*plan.stride():0;
        for(var id:room.guests){
            var p=owner.player(id);if(p==null)continue;
            if(p.getCamera()!=p)p.setCamera(p);
            if(p.level()!=world||p.getX()<c.getX()-EDGE||p.getX()>c.getX()+dx+EDGE||
                p.getZ()<c.getZ()-EDGE||p.getZ()>c.getZ()+dz+EDGE||p.getY()<c.getY()-1||p.getY()>c.getY()+ceiling+2)flyToPlot(p);
        }
    }
    void arrive(ServerPlayer p){
        owner.close(p);p.closeContainer();owner.session(p).bar.update(p,false,null);empty(p);owner.session(p).vanilla.clearSide(p);
        RoleRuntime.locator(p,true);owner.arenas.contestEnter(p);if(!Wire.enhanced(p))bar.addPlayer(p);
        if(phase==BUILD||current!=null)tab(p,true);
        if(current!=null){p.getAbilities().mayfly=p.getAbilities().flying=true;p.onUpdateAbilities();warp(p,current,true);}
        tools(p);prompt(p);
    }
    void detach(ServerPlayer p,boolean leave){
        if(room.awards!=null){resetPlayer(p);return;}
        UUID id=p.getUUID();
        if(building(p)){
            resumes.put(id,p.blockPosition());ItemStack[] items=new ItemStack[9];
            for(int i=0;i<9;i++)items[i]=p.getInventory().getItem(i).copy();bags.put(id,items);
        }
        if(guess==null)game.disconnect(id,leave);
        else {field.revoke(id);guess.disconnect(id,leave,owner.now);}
        resetPlayer(p);
    }
    private void resetPlayer(ServerPlayer p){
        owner.session(p).vanilla.clearSide(p);if(Wire.enhanced(p))Wire.clear(p);
        hideHand(p,false);bar.removePlayer(p);tab(p,false);RoleRuntime.locator(p,false);
        empty(p);p.setGameMode(GameType.ADVENTURE);
        p.getAbilities().mayfly=p.getAbilities().flying=false;p.onUpdateAbilities();InventoryLock.sync(p,true);
    }
    boolean resume(ServerPlayer p){
        if(guess!=null&&!guess.resume(p.getUUID(),owner.now))return false;
        arrive(p);boolean ok=guess!=null||game.reconnect(p.getUUID());
        if(ok&&game!=null&&!building(p)){tools(p);if(phase==REVIEW)prompt(p);}
        if(ok)each(q->tab(q,true));return ok;
    }
    void start(){
        room.matchLevel=world;
        each(this::arrive);
        var challenge=room.events.settings.pick(SpecialEvents.applicable(room.pack),new Random(room.match.getLeastSignificantBits()));
        if(challenge!=null){
            if(guess!=null)guess.challenge=challenge;else game.challenge=challenge;
            SpecialEvents.announce(room,"全场建筑挑战 · "+challenge.label);
        }
        if(guess!=null)return;
        phase=VOTE;
        owner.recentTopics.put(room.pack.id(),game.options.stream().map(ThemeBank.Topic::id).collect(java.util.stream.Collectors.toSet()));
    }
    private long podiumAt;
    private boolean celebrate(){
        var leaders=new ArrayList<UUID>();
        var total=new HashMap<UUID,Integer>();
        var first=new HashMap<UUID,Integer>();
        var second=new HashMap<UUID,Integer>();
        if(guess!=null){
            for(var r:guess.results()){
                if(r.rank()==1&&r.total()>0)leaders.add(r.id());
                total.put(r.id(),r.total());first.put(r.id(),r.first());second.put(r.id(),r.solvedBuilds());
            }
        }else for(var r:game.results()){
            if(r.rank()==1&&r.score()>0)leaders.add(r.owner());
            total.put(r.owner(),r.score());first.put(r.owner(),r.counts().getLast());second.put(r.owner(),r.raw());
        }
        leaders.removeIf(id->!room.members.containsKey(id)||room.offline.containsKey(id));
        var h=new Honors(room.members,leaders);
        if(guess!=null){
            for(var row:guess.results())if(row.total()>0)h.place(row.id(),row.rank());
        }else for(var row:game.results())if(row.score()>0)h.place(row.owner(),row.rank());
        h.best("本局 MVP",id->total.getOrDefault(id,0));
        h.best(guess==null?"好评如潮":"闪电抢答",id->first.getOrDefault(id,0));
        h.best(guess==null?"高分之作":"灵魂画手",id->second.getOrDefault(id,0));
        podiumAt=owner.now;
        room.awards=new AwardShow(room,h,podiumAt);
        dismiss();bar.removeAllPlayers();
        for(var id:room.viewers()){
            var p=owner.player(id);
            if(p==null||p.hasDisconnected())continue;
            p.setCamera(p);p.setGameMode(GameType.SPECTATOR);
            title(p,leaders.contains(id)?"胜利":"本局结束");
            Platform.tell(p,room.awards.summary);
        }
        return false;
    }
    private boolean showAwards(){
        long age=owner.now-podiumAt;
        room.awards.tick(owner,room,owner.now);
        return age>=SpectatorView.SETTLEMENT;
    }
    private long lastHud=-100;
    private String hudPhase="";
    private void raceHud(String phaseLabel,long remaining,int limit,GuessRound.Board round){
        if(phaseLabel.equals(hudPhase)&&owner.now-lastHud<10)return;
        lastHud=owner.now;hudPhase=phaseLabel;
        each(p->{
            var session=owner.session(p);
            if(session.page.equals("contest")||p.hasDisconnected())return;
            var id=p.getUUID();
            var rows=new ArrayList<Api.Field>();
            if(round==null){
                var s=game.screen(id);
                rows.add(new Api.Field("builder","身份",s.phase()==BUILD?"建筑师":"参赛者","minecraft:bricks"));
                if(!s.theme().isBlank())rows.add(new Api.Field("subject","建筑主题",s.theme(),"minecraft:oak_planks"));
                if(s.number()>0)rows.add(new Api.Field("progress","作品",s.number()+" / "+s.total(),"minecraft:paper"));
                if(s.revealed()!=null){
                    rows.add(Standings.title("作品得分"));
                    for(var entry:game.announced())rows.add(Standings.playerRow(id,entry.owner(),entry.rank(),names.get(entry.owner()),entry.score()));
                }
                else if(s.phase()==BUILD)rows.add(new Api.Field("points","计分","匿名评审后揭晓","minecraft:gold_ingot"));
            }else{
                rows.add(new Api.Field("builder","建筑师",round.builder()==null?"轮换中":names.getOrDefault(round.builder(),"轮换中"),"minecraft:bricks"));
                if(id.equals(round.builder())&&guess.canBuild(id)){
                    var q=guess.prompt(id);
                    if(q!=null&&!q.answer().isEmpty())rows.addFirst(new Api.Field("subject","§6本轮题目","§e"+q.answer(),"minecraft:oak_planks"));
                }else if(!round.hints().isEmpty())rows.add(new Api.Field("hint","提示",String.join(" · ",round.hints()),"minecraft:paper"));
                rows.add(Standings.title("猜题积分"));
                for(var row:round.scores()){
                    rows.add(Standings.playerRow(id,row.id(),row.rank(),names.get(row.id()),row.total()));
                }
            }
            var v=new Api.View("","hud",phaseLabel,List.copyOf(rows),List.of(),owner.now,
                remaining<=0?0:owner.now+remaining,0);
            v=RoomHud.decorate(owner,p,room,v);
            if(Wire.enhanced(p))Wire.show(p,v);else session.vanilla.sidebar(p,v);
        });
    }
    boolean tick(){
        if(room.awards!=null)return showAwards();
        if(closed)return true;
        if(!creations.isEmpty()){
            if(permitted.isEmpty())clearCreations();
            else creations.entrySet().removeIf(entry->{
                var entity=entry.getKey();
                if(entity.isRemoved())return true;
                if(entity.level()==world&&permitted.contains(entry.getValue())&&within(entry.getValue(),entity.blockPosition()))return false;
                entity.discard();return true;
            });
        }
        if(!ready()){if(wide)printPlots();else prepare();}
        if(guess!=null)return guessTick();
        game.tick();
        var s=game.screen(players.getFirst());
        if(s.phase()==END||s.phase()==CANCELLED){
            if(s.phase()==END&&!settled&&!room.practice){
                settled=true;
                game.settle();recordScores();
                if(!game.results().isEmpty())owner.archive(game);
            }
            return s.phase()!=END||celebrate();
        }
        if(phase!=s.phase()||phase==REVEAL&&s.remaining()==plan.revealTicks()){
            dismiss();choices.clear();phase=s.phase();
            if(phase!=BUILD&&phase!=OBSERVE)each(this::tools);
            if(phase==PREPARE){
                var history=owner.winningTopics.computeIfAbsent(room.pack.id(),k->new ArrayList<>());
                history.add(game.options.stream().filter(t->t.title().equals(game.theme())).findFirst().orElseThrow().id());
                if(history.size()>3)history.removeFirst();
                each(p->title(p,"主题 · "+game.theme()));
            }else if(phase==BUILD){
                for(var id:players)addProps(field.plot(id));
                each(p->{tab(p,true);prompt(p);title(p,game.theme());});
            }else if(phase==TRANSFER){vendors.values().forEach(Entity::discard);vendors.clear();}
            else if(phase==REVIEW)each(this::prompt);
            else if(phase==REVEAL){
                reviewReady(field.plot(s.revealed()));
                each(p->{title(p,"第 "+s.rank()+" 名 · "+names.get(s.revealed()));p.sendSystemMessage(Component.literal("作品 "+s.number()+" · "+names.get(s.revealed())));});
            }
        }
        game.pollDisplay().ifPresent(lines->{
            var text=Component.literal(String.join("\n",lines)).withColor(0xffde89);
            displays.forEach(d->d.setText(text));
            bar.setName(Component.literal(String.join(" · ",lines)));
        });
        if(phase==BUILD&&s.remaining()==1200)each(p->Platform.tell(p,"§e还剩 1 分钟 · 检查作品，准备提交"));
        int limit=switch(phase){case VOTE->plan.voteTicks();case BUILD->plan.buildTicks();case OBSERVE->200;case REVIEW->plan.reviewTicks();case REVEAL->plan.revealTicks();case STATS->plan.statsTicks();default->1;};
        raceHud(switch(phase){case BUILD->"自由建造";case VOTE->"选择主题";case OBSERVE->"观察作品";
            case REVIEW->"匿名评分";case REVEAL->"作品揭晓";default->"建筑赛准备";},s.remaining(),limit,null);
        bar.setProgress(Math.clamp(s.remaining()/(float)limit,0f,1f));

        each(p->{
            Plot plot=phase==BUILD?field.plot(p.getUUID()):current;
            if(plot==null)return;
            var c=center(plot);
            if(p.level()!=world||Math.abs(p.getX()-c.getX()-.5)>EDGE||Math.abs(p.getZ()-c.getZ()-.5)>EDGE||p.getY()<c.getY()-1||p.getY()>c.getY()+ceiling)
                warp(p,plot,phase!=BUILD);
            p.resetFallDistance();
        });
        // The vote still takes place on the waiting deck. Remove it only after transfer.
        if(phase==BUILD&&!deckRetired){
            owner.arenas.retireWaiting(room.pack.id(),room.slot);
            deckRetired=true;
        }
        return false;
    }
    private boolean deckRetired;
    void chat(ServerPlayer p,String raw){
        if(guess==null||closed||current==null)return;
        UUID id=p.getUUID();
        for(var d:guess.chat(id,guess.board().round(),raw,owner.now)){
            if("很接近".equals(d.message()))p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP),net.minecraft.sounds.SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.35f,1.35f,owner.now));
            String prefix=switch(d.channel()){
                case PRIVATE->"§e";
                case ROOM->"§b"+names.get(id)+" §7› §f";
                case SOLVED->"§a已猜中 · "+names.get(id)+" §7› §f";
            };
            for(var to:d.recipients()){
                var viewer=owner.player(to);
                if(viewer!=null&&owner.seats.get(to)==room)viewer.sendSystemMessage(Component.literal(prefix+d.message()));
            }
        }
    }
    private void guessPrompt(ServerPlayer p){
        var q=guess.prompt(p.getUUID());
        if(q==null){
            p.sendSystemMessage(Component.literal("观察建筑，在聊天栏输入答案 · 猜对后仅与已猜中者交流"));
        }else if(!q.titles().isEmpty()){
            String op=token+" choose "+q.token()+" ";
            var buttons=new ArrayList<Api.Button>();
            for(int i=0;i<q.titles().size();i++)buttons.add(button(q.titles().get(i),op+i,"bricks"));
            if(q.reroll())buttons.add(button("换一批",op+"-1","ender_pearl"));
            panel(p,"选择建筑主题","仅你可见 · 换题不重置倒计时 · /sgbuild 重开",buttons);
        }else p.sendSystemMessage(Component.literal("§e你的题目 · "+q.answer()+" §f使用创造栏建造，右键村民换底"));
    }
    private boolean guessTick(){
        if(!ready()){guess.waitForPlot();return false;}
        guess.advance(owner.now);
        var s=guess.board();
        if(s.phase()==GuessRound.Phase.CANCELLED)return true;
        if(s.phase()==GuessRound.Phase.DONE){
            if(!settled){settled=true;recordGuess();}
            return celebrate();
        }
        if(previous!=s.phase()){
            previous=s.phase();dismiss();hints=List.of();
            switch(previous){
                case PICK->{
                    if(s.round()==1)owner.guessFirst.put(room.key,s.builder());
                    else field=new PlotField(rotation.stride,rotation.template,List.of(s.builder()),this);
                    current=field.plot(s.builder());
                    if(displays.isEmpty())addProps(current);
                    each(p->{tab(p,true);p.getAbilities().mayfly=p.getAbilities().flying=true;p.onUpdateAbilities();
                        warp(p,current,true);tools(p);
                        p.sendSystemMessage(Component.literal("第 "+s.round()+" 轮 · 建筑师选题中").append(link("离开",token+" leave")));
                        if(p.getUUID().equals(s.builder())){title(p,"你是建筑师 · 请选题");guessPrompt(p);}});
                    if(s.round()==1)owner.arenas.retireWaiting(room.pack.id(),room.slot);
                }
                case BUILD->{
                    owner.guessHistory.put(s.builder(),owner.now);
                    each(p->{title(p,p.getUUID().equals(s.builder())?"你是建筑师 · 开始建造":"聊天输入答案");guessPrompt(p);});
                }
                case LOCK,REVEAL,CLEAN->{
                    field.freeze();each(this::tools);
                    if(previous==GuessRound.Phase.REVEAL){
                        String answer=s.revealed().isEmpty()?"本轮跳过":"答案 · "+s.revealed();
                        each(p->{title(p,answer);p.sendSystemMessage(Component.literal(answer+" · 建筑师 "+names.get(s.builder())
                            +" · 猜中 "+s.hits()+"/"+s.eligible()));});
                    }
                }
                default->{}
            }
        }
        if(s.phase()==GuessRound.Phase.BUILD&&!s.frozen()){
            field.grant(s.builder());field.tick();field.timeLeft((int)s.remaining());
            if(!hints.equals(s.hints())){
                hints=s.hints();each(p->p.sendSystemMessage(Component.literal("§e提示 · "+String.join(" · ",hints))));
            }
        }
        if(s.phase()==GuessRound.Phase.CLEAN&&field.resetBatch(256)){
            clearOrnaments();bags.clear();resumes.clear();guess.cleaned(s.round(),owner.now);
        }
        String label=s.frozen()?"等待建筑师重连":switch(s.phase()){
            case PICK->"建筑师选题";case BUILD->"猜中 "+s.hits()+"/"+s.eligible()+"  "+String.join(" · ",s.hints());
            case LOCK->"全部猜中";case REVEAL->"答案 "+s.revealed();case CLEAN->"恢复地皮";default->"准备轮换";};
        String line="第 "+s.round()+" 轮 · "+label+" · "+((s.remaining()+19)/20)+" 秒";
        if(!line.equals(lastLine)){
            lastLine=line;bar.setName(Component.literal(line));
            for(var d:displays)d.setText(Component.literal(line));
        }
        int limit=switch(s.phase()){case PICK->300;case BUILD->rotation.modes.get(room.modes.indexOf(room.selectedMode())).seconds()*20;
            case LOCK->60;case REVEAL->120;default->100;};
        raceHud(s.frozen()?"等待建筑师重连":"第 "+s.round()+" 轮 · "+switch(s.phase()){case PICK->"建筑师选题";case BUILD->"猜中 "+s.hits()+"/"+s.eligible();
            case REVEAL->"答案 "+s.revealed();default->"轮换中";},s.frozen()?0:s.remaining(),limit,s);
        bar.setProgress(Math.min(1,s.remaining()/(float)limit));
        if(current!=null)each(p->{
            var c=center(current);
            if(p.level()!=world||Math.abs(p.getX()-c.getX()-.5)>EDGE||Math.abs(p.getZ()-c.getZ()-.5)>EDGE
                ||p.getY()<c.getY()-1||p.getY()>c.getY()+ceiling)warp(p,current,!building(p));
            p.resetFallDistance();
        });
        return false;
    }
    private void recordGuess(){
        var entries=new ArrayList<Career.Entry>();
        for(var r:guess.results()){
            boolean left=!room.members.containsKey(r.id());
            String detail="第"+r.rank()+"名 · "+r.total()+"分 · 猜中"+r.hits()+"次 · 首猜"+r.first()+"次 · 建造得分 "+r.buildPoints();
            entries.add(new Career.Entry(r.id(),names.get(r.id()),left?"退出":r.rank()==1?"胜利":"失败",owner.now-started,detail,left?0:r.total()));
            if(!left)floorNotice(r.id(),detail);
            if(r.rank()<=3)each(p->p.sendSystemMessage(Component.literal(names.get(r.id())+" · "+detail)));
        }
        owner.career.record(new Career.Batch(room.match,System.currentTimeMillis(),room.pack.id(),room.pack.name(),room.modeLabel(),room.slot,List.copyOf(entries)));
    }
    void seriesScores(Map<UUID,Integer> scores){
        int count=players.size();
        if(room.awards!=null&&!room.awards.hasWinners){
            for(var id:room.members.keySet())scores.put(id,Series.outcome(false,true));
            return;
        }
        if(guess!=null){
            for(var row:guess.results())scores.put(row.id(),Series.rankPoints(row.rank(),count));
        }else for(var row:game.results())scores.put(row.owner(),Series.rankPoints(row.rank(),count));
    }
    boolean completed(){return guess==null?game.phase()==END:guess.board().phase()==GuessRound.Phase.DONE;}
    public void award(UUID match,String topic,int count,BuildRound.Result result){}
    private void recordScores(){
        var entries=new ArrayList<Career.Entry>();
        for(var r:game.results()){
            String detail=game.theme()+" · "+players.size()+"人 · 作品"+r.number()+" 第"+r.rank()+"名 · "+r.counts()+" 补票"+r.defaults()
                +" 原分"+r.raw()+(r.penalty()?" 扣15%":"")+" 得分"+r.score()+" 积分+"+r.points();
            entries.add(new Career.Entry(r.owner(),names.get(r.owner()),r.points()==0?"退出":r.rank()==1?"胜利":"失败",owner.now-started,detail,r.points()));
            if(room.members.containsKey(r.owner()))floorNotice(r.owner(),detail);
        }
        if(!entries.isEmpty())owner.career.record(new Career.Batch(room.match,System.currentTimeMillis(),room.pack.id(),room.pack.name(),room.pack.mode(),room.slot,List.copyOf(entries)));
    }
    public boolean restore(Plot plot,String template,int budget){return written.isEmpty();}
    boolean clean(int budget){
        var it=written.entrySet().iterator();
        while(budget-->0&&it.hasNext()){
            var e=it.next();
            if(world.getBlockState(e.getKey())!=e.getValue())throw new IllegalStateException("地皮存在外部修改");
            if(wide)install(e.getKey(),initial(e.getKey()));else Arenas.put(world,e.getKey(),Blocks.AIR.defaultBlockState(),Arenas.COPY_FLAGS);it.remove();
        }
        if(written.isEmpty())releaseTickets();
        return written.isEmpty();
    }
    void releaseTickets(){
        for(var chunk:pinned){
            if(wide)active.get(world).remove(chunk.pack(),this);else owner.arenas.contestChunk(world,chunk,false);
            world.getChunkSource().removeTicketWithRadius(tickets,chunk,0);
        }
        pinned.clear();
    }
    void close(){
        if(closed)return;
        closed=true;clearCreations();clearOrnaments();
        if(!completed()){if(guess==null)game.cancel();else guess.cancel();}
        if(guess!=null)field.freeze();
        each(this::resetPlayer);bar.removeAllPlayers();
        vendors.values().forEach(Entity::discard);displays.forEach(Entity::discard);
    }
}
