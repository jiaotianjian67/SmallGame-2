package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** Live survival inventory, bounded world edits and short-lived entities for one pillar lease. */
final class PillarPlay {
    static final int COUNT=100;
    private static final Map<ServerLevel,List<PillarPlay>> live=new IdentityHashMap<>();
    final Room room;
    final ServerLevel level;
    final int radius;
    final Map<BlockPos,BlockState> original=new LinkedHashMap<>();
    final Set<BlockPos> glass=new HashSet<>();
    final Set<Entity> entities=new HashSet<>();
    final Map<UUID,List<ItemStack>> saved=new HashMap<>();
    final Set<UUID> entered=new HashSet<>();
    private final PillarFinale finale;
    private final Random rng;
    private final Map<UUID,Integer> dry=new HashMap<>();
    private long sharedAt=-1;
    boolean internal,closed;
    PillarPlay(Room room){
        this.room=room;level=room.matchLevel;radius=room.game.board().islandBoundary();
        rng=new Random(room.game.supplySeed^0x4914);
        finale=room.game.supply.survival.shrinkOnly()?new PillarFinale(this):null;
        live.computeIfAbsent(level,key->new ArrayList<>()).add(this);
    }
    static PillarPlay at(ServerLevel level,BlockPos at){
        if(!level.getServer().isSameThread())return null;
        var plots=live.get(level);
        if(plots!=null)for(var plot:plots)
            if(plot.horizontal(at)<=plot.radius+12)return plot;
        return null;
    }
    int horizontal(BlockPos p){return Math.max(Math.abs(p.getX()-room.centerX()),Math.abs(p.getZ()-room.shiftZ));}
    boolean inside(BlockPos p){return horizontal(p)<=radius&&p.getY()>=135&&p.getY()<225;}
    static boolean guard(ServerLevel level,BlockPos pos){
        var plot=at(level,pos);
        if(plot==null||plot.internal)return false;
        if(!plot.inside(pos)||plot.glass.contains(pos)||plot.finale!=null&&plot.finale.wall.containsKey(pos))return true;
        if(plot.original.containsKey(pos))return false;
        if(plot.original.size()>=16384||level.getBlockState(pos).hasBlockEntity())return true;
        plot.original.put(pos.immutable(),level.getBlockState(pos));
        return false;
    }
    static boolean track(ServerLevel level,Entity e){
        if(e instanceof ServerPlayer||e instanceof net.minecraft.world.entity.Display||e instanceof RoomDrop)return true;
        var plot=at(level,e.blockPosition());
        if(plot==null)return true;
        if(plot.closed||plot.entities.size()>=512&&!(e instanceof PillarFinale.Dragon))return false;
        if(e instanceof net.minecraft.world.entity.Mob&&!(e instanceof PillarFinale.Dragon)
                &&plot.entities.stream().filter(x->x instanceof net.minecraft.world.entity.Mob).limit(32).count()>=32)return false;
        plot.entities.add(e);return true;
    }
    void enter(ServerPlayer p,long now){
        if(!entered.add(p.getUUID()))return;
        p.closeContainer();p.getInventory().clearContent();
        p.setGameMode(GameType.SURVIVAL);
        p.getAbilities().invulnerable=false;p.onUpdateAbilities();
        var items=saved.remove(p.getUUID());
        if(items!=null)for(int i=0;i<items.size();i++)p.getInventory().setItem(i,items.get(i));
        else p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(0);
        InventoryLock.sync(p,false);
        p.inventoryMenu.broadcastFullState();
        if(now-room.start>=COUNT)return;
        var feet=p.blockPosition();
        internal=true;
        try{
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0)
                for(int y=0;y<=1;y++){
                    var q=feet.offset(x,y,z);
                    if(level.getBlockState(q).isAir()&&level.setBlock(q,Blocks.GLASS.defaultBlockState(),2))glass.add(q);
                }
        }finally{internal=false;}
    }
    private void open(){
        internal=true;
        try{for(var q:glass)if(level.getBlockState(q).is(Blocks.GLASS))level.setBlock(q,Blocks.AIR.defaultBlockState(),2);}
        finally{internal=false;glass.clear();}
    }
    void tick(Collection<ServerPlayer> players,long time){
        entities.removeIf(e->{
            if(e.isRemoved())return true;
            if(horizontal(e.blockPosition())>radius+4||e.getY()<126){e.discard();return true;}
            return false;
        });
        if(time>=COUNT&&!glass.isEmpty())open();
        if(finale!=null)finale.tick(players,time);
        for(var p:players){
            enter(p,room.start+time);
            if(p.getFoodData().getSaturationLevel()>0)p.getFoodData().setSaturation(0);
            if(time<=COUNT&&time%20==0)RoleRuntime.title(p,time==COUNT?"§a开始！":"§e"+(COUNT-time)/20,
                time==COUNT?"玻璃已移除":"倒计时结束后玻璃消失");
        }
    }
    void detach(ServerPlayer p,boolean reconnect){
        if(!entered.remove(p.getUUID()))return;
        p.stopUsingItem();p.closeContainer();
        if(reconnect){
            var items=new ArrayList<ItemStack>();
            for(int i=0;i<p.getInventory().getContainerSize();i++)items.add(p.getInventory().getItem(i).copy());
            saved.put(p.getUUID(),items);
        }
        p.inventoryMenu.setCarried(ItemStack.EMPTY);p.getInventory().clearContent();
        p.removeAllEffects();p.clearFire();p.resetFallDistance();
        p.inventoryMenu.broadcastFullState();
    }
    void close(){
        if(closed)return;
        closed=true;
        for(var id:List.copyOf(entered)){
            var player=level.getServer().getPlayerList().getPlayer(id);
            if(player!=null)detach(player,false);
        }
        open();internal=true;
        if(finale!=null)finale.close();
        try{
            for(var entry:original.entrySet()){
                var pos=entry.getKey();
                if(level.getBlockState(pos).hasBlockEntity())level.removeBlockEntity(pos);
                level.setBlock(pos,entry.getValue(),2|16|32);
            }
            for(var entity:entities)entity.discard();
        }finally{
            var list=live.get(level);list.remove(this);if(list.isEmpty())live.remove(level);
            original.clear();entities.clear();saved.clear();
        }
    }
    private static final class Catalogue {
        static final Set<String> excluded=Set.of("air","barrier","light","bedrock","structure_block","structure_void","jigsaw","debug_stick",
            "test_block","test_instance_block","knowledge_book","spawner","trial_spawner","vault","end_portal_frame","end_crystal",
            "dragon_egg","reinforced_deepslate","nether_portal","nether_star","elytra","chorus_fruit","ender_pearl","ominous_bottle",
            "filled_map","map","writable_book","written_book","sculk_catalyst","sculk_shrieker","respawn_anchor","fire_charge",
            "flint_and_steel","lava_bucket","tnt","tnt_minecart","firework_rocket","piston","sticky_piston","moving_piston");
        static final List<String> pool=BuiltInRegistries.ITEM.keySet().stream()
            .filter(k->k.getNamespace().equals("minecraft")).map(k->k.getPath())
            .filter(k->!excluded.contains(k)&&!special(k)&&!k.contains("command_block")&&!k.endsWith("_bed")
                &&!k.matches("(ender_dragon|wither|warden|ghast|happy_ghast|evoker|ravager|vex|creaking|breeze|blaze|phantom|enderman|shulker|allay|villager|pillager|vindicator|iron_golem|zombie_villager)_spawn_egg"))
            .sorted().toList();
    }
    static List<String> catalogue(){return Catalogue.pool;}
    static boolean guarantee(int misses,int roll){return misses>=9||roll<3;}
    void recordAward(UUID id,String name){
        if(room.game.supply.shared){
            if(sharedAt==SmallGame.live.now)return;
            sharedAt=SmallGame.live.now;id=null;
        }
        dry.put(id,special(name)?0:dry.getOrDefault(id,0)+1);
    }
    SupplyPlan.Award draw(UUID id,SupplyPlan.Award rolled,long due,SupplyClock.Event event){
        var plan=room.game.supply;
        var key=plan.shared?null:id;
        int misses=dry.getOrDefault(key,0);
        if(event==SupplyClock.Event.SAME||event==SupplyClock.Event.BUILD){
            if(misses<9)return rolled;
        }
        if(guarantee(misses,rng.nextInt(100))){
            var choices=plan.entries.stream().filter(e->special(e.key())&&e.after()<=due&&due<e.until()).toList();
            if(!choices.isEmpty()){
                var e=choices.get(rng.nextInt(choices.size()));
                rolled=new SupplyPlan.Award(new Stack(e.key(),1),e.tier());
            }
        }else if(special(rolled.stack().key())||!SupplyRuntime.solid(rolled.stack().key())&&rng.nextBoolean()){
            var pool=catalogue();
            rolled=new SupplyPlan.Award(new Stack(pool.get(rng.nextInt(pool.size())),1),0);
        }
        return rolled;
    }
    static boolean special(String key){return SupplyPlan.powers.contains(key)||SupplyPlan.effects.contains(key);}
    static void mark(ItemStack item,String key){
        var tag=new net.minecraft.nbt.CompoundTag();tag.putString("sg_supply",key);
        item.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        String tip=help(key);
        if(!tip.isEmpty())item.set(DataComponents.LORE,new net.minecraft.world.item.component.ItemLore(List.of(Component.literal(tip))));
    }
    static String key(ItemStack item){
        var tag=item.get(DataComponents.CUSTOM_DATA);
        return tag==null?"":tag.copyTag().getString("sg_supply").orElse("");
    }
    static String help(String key){
        return switch(key){
            case "coin"->"右键再抽一份普通或优秀物资";case "kit"->"右键领取 16 个同种方块";
            case "box"->"右键抽取三件物品";case "dice"->"副手放入物品，主手右键重抽";
            case "star"->"右键提升下次抽取品质";case "hourglass"->"右键提前补给";
            case "guard"->"右键获得 3 秒保护";case "rewind"->"右键回到 5 秒前的位置";
            case "swap"->"右键和随机对手换位";case "rescue"->"保留在背包，坠落时自动救援一次";
            case "magnet"->"右键吸取附近掉落物";case "wand"->"右键向前架临时玻璃桥";
            case "cloud","miracle"->"右键在脚下生成临时玻璃平台";
            case "slow","repel"->"右键减速或推开 6 格内最近的对手";
            case "dash","sprint"->"右键向前冲刺";case "glide","drift"->"右键滑翔";
            case "spring","feather","air_step"->"空中右键向上跳跃";
            default->"";
        };
    }
    static Stack token(ServerPlayer p,int slot){
        var item=p.getInventory().getItem(slot==36?40:slot);
        if(item.isEmpty())return null;
        var name=key(item);
        if(name.isEmpty())name=BuiltInRegistries.ITEM.getKey(item.getItem()).getPath();
        return new Stack(name,item.getCount());
    }
    boolean attract(ServerPlayer p){
        int found=0;
        for(var entity:entities)if(entity instanceof ItemEntity item&&p.distanceToSqr(item)<64){
            item.setNoPickUpDelay();item.setPos(p.position());if(++found>=8)break;
        }
        return found>0;
    }
}
