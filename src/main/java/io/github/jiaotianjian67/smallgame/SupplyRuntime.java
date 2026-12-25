package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

/** One room owns the ledgers. No transferable entity, real cursor or real inventory mutation. */
final class SupplyRuntime implements SupplyClock.Sink {
    final MatchStorage bags;
    final PillarPlay pillars;
    static boolean nativePlay(ServerPlayer p){
        var s=active(p);
        return s!=null&&s.pillars!=null&&p.level()==s.room.matchLevel;
    }
    Stack token(ServerPlayer p,int slot){return pillars==null?bags.get(p.getUUID(),slot):PillarPlay.token(p,slot);}
    boolean spend(ServerPlayer p,int slot,Stack s,java.util.function.BooleanSupplier action){
        if(pillars==null)return bags.spend(p.getUUID(),slot,s,action);
        if(!s.equals(token(p,slot))||!action.getAsBoolean())return false;
        p.getInventory().getItem(slot==36?40:slot).shrink(1);
        p.inventoryMenu.broadcastChanges();return true;
    }
    final SupplyClock clock;
    final Map<UUID,SupplyClock> clocks=new LinkedHashMap<>();
    final List<UUID> seats;
    final SupplyRewards rewards;
    final SupplyActions actions=new SupplyActions(this);
    private static final Identifier GRAVITY=Identifier.parse("smallgame:supply_gravity");
    private long gravityEnd=-1;
    private static void gravity(ServerPlayer p,boolean enable){
        var attr=p.getAttribute(Attributes.GRAVITY);
        if(attr==null||enable==(attr.getModifier(GRAVITY)!=null))return;
        if(enable)attr.addTransientModifier(new AttributeModifier(GRAVITY,-.5,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else attr.removeModifier(GRAVITY);
    }
    public void event(SupplyClock.Event event,long tick){
        String label=switch(event){
            case BUILD -> "本轮事件 · 建筑补给";
            case SAME -> "本轮事件 · 全员同物";
            case GRAVITY -> {gravityEnd=tick+100;yield "本轮事件 · 低重力 5 秒";}
        };
        for(var p:present.values())Platform.tell(p,label);
    }
    private int particles;
    boolean particle(){return particles++<16;}
    void count(UUID id,int index){room.game.supplyStats.computeIfAbsent(id,x->new int[11])[index]++;}
    SupplyClock clock(UUID id){return clocks.getOrDefault(id,clock);}
    boolean attract(ServerPlayer p,long now){
        if(pillars!=null)return pillars.attract(p);
        int taken=0;
        for(var it=ground.entrySet().iterator();it.hasNext()&&taken<8;){
            var e=it.next();
            var g=e.getValue();
            if(now>=g.ready&&g.entity.isAlive()&&p.distanceToSqr(g.entity)<=64&&bags.pickup(p.getUUID(),e.getKey(),now)){
                g.entity.discard();it.remove();taken++;
            }
        }
        return taken>0;
    }
    final Room room;
    final BuildLedger build;
    final SurvivalPlan survival;
    private final LavaDisplay lava;
    private final Map<UUID,Float> disconnectedHP=new HashMap<>();
    void disconnect(ServerPlayer player){
        UUID id=player.getUUID();
        if(survival!=null&&survival.gradualBorder()&&room.pvp())disconnectedHP.put(id,player.getHealth());
        if(pillars!=null)pillars.detach(player,true);
        gravity(player,false);
        present.remove(id);
        if(lava!=null)lava.detach(id);mining.remove(id);drags.remove(id);
    }
    void resume(ServerPlayer player){
        if(pillars!=null)pillars.enter(player,SmallGame.live.now);
        Float hp=disconnectedHP.remove(player.getUUID());
        if(hp!=null&&hp>0){player.setHealth(hp);present.put(player.getUUID(),player);}
    }
    private long pulse=Long.MIN_VALUE;
    final Map<UUID,Integer> health=new HashMap<>();
    final Map<UUID,Double> peaks=new HashMap<>();
    final Map<UUID,Long> guard=new HashMap<>();
    record Dig(Api.Pos cell,long since,int slot,Stack tool,BuildLedger.Cell original){
        static Dig start(Dig prior,Api.Pos cell,long tick,int slot,Stack tool,BuildLedger.Cell original){
            if(slot==MatchStorage.MENU||original==null)return null;
            if(prior!=null&&prior.cell.equals(cell)&&prior.slot==slot&&prior.original==original
                    &&MatchStorage.sameTool(prior.tool,tool))return prior;
            return new Dig(cell,tick,slot,tool,original);
        }
    }
    private final Map<UUID,Dig> mining=new HashMap<>();
    final Map<UUID,ServerPlayer> present=new LinkedHashMap<>();
    private record Ground(RoomDrop entity,long ready){}
    private final Map<UUID,Ground> ground=new LinkedHashMap<>();
    final Map<UUID,Long> lastAward=new HashMap<>();
    private long serial;
    record Notice(String text,long until){
        static Notice merge(Notice old,String next,long tick){
            String value=old!=null&&old.until==tick+40?old.text+" · "+next:next;
            if(value.codePointCount(0,value.length())>96){
                int end=value.offsetByCodePoints(0,92);
                if(value.charAt(end-1)=='§')end--;
                value=value.substring(0,end)+"§r…";
            }
            return new Notice(value,tick+40);
        }
    }
    private final Map<UUID,Notice> notices=new HashMap<>();
    String notice(UUID id,long now){
        var n=notices.get(id);
        return n!=null&&n.until>now?n.text:"";
    }
    private static final List<String> colors=List.of("§f普通","§a优秀","§9稀有","§5史诗","§6传说");
    SupplyRuntime(Room r,Arenas arenas){
        room=r;
        var plan=r.game.supply;
        survival=plan.survival;
        lava=survival!=null&&survival.risingLava()?new LavaDisplay(r):null;
        build=plan.building?new BuildLedger(r.game.board().islandBoundary(),r.game.board().cells().keySet(),
            (BuildLedger.World)arenas.effects(r.pack.id(),r.slot),r.game.board().pillars()):null;
        seats=List.copyOf(r.members.keySet());
        clock=new SupplyClock(plan,seats,r.game.supplySeed);
        if(!plan.shared&&plan.eventInterval==0){
            var rng=new Random(r.game.supplySeed);
            for(UUID id:seats)clocks.put(id,new SupplyClock(plan,List.of(id),rng.nextLong()));
        }
        if(r.game.board().pillars()){
            clock.interval=r.supplySeconds*20;
            for(var c:clocks.values())c.interval=clock.interval;
            if(build!=null&&r.platformFloor==Room.Floor.GLASS)for(var pos:r.game.board().cells().keySet())
                if(pos.y()==-25)build.platform(pos);
        }
        rewards=plan.rewards?new SupplyRewards(this):null;
        var allowed=new HashMap<>(plan.allowed);
        if(build!=null){
            allowed.put("bucket",new MatchStorage.Item(1,0));
            for(String key:List.of("apple","stick","oak_sapling","cherry_sapling","string","cobblestone","snowball"))
                allowed.putIfAbsent(key,new MatchStorage.Item(key.equals("snowball")?16:64,0));
        }
        bags=new MatchStorage(allowed,new MatchStorage.Backup(){
            public boolean save(UUID id){return arenas.supplyBackup(id);}
            // The original snapshot stays owned by Arenas until the player exits the lobby.
            public boolean restore(UUID id){return true;}
        });
        for(UUID id:r.members.keySet())if(!bags.enter(id))throw new IllegalStateException("比赛背包快照未就绪");
        pillars=r.game.board().pillars()&&survival!=null?new PillarPlay(r):null;
    }
    static SupplyRuntime active(ServerPlayer p){
        if(SmallGame.live==null)return null;
        var id=p.getUUID();
        var r=SmallGame.live.seats.get(id);
        return r!=null&&r.returnAt==0&&r.supplies!=null&&r.supplies.present.get(id)==p&&r.game.alive(id)?r.supplies:null;
    }
    static int slot(int index){
        if(index>=5&&index<=8)return MatchStorage.HEAD+index-5;
        if(index>=9&&index<36)return index;
        if(index>=36&&index<44)return index-36;
        return index==45?MatchStorage.OFFHAND:-1;
    }
    ItemStack show(UUID id,int slot){
        var stack=bags.get(id,slot);
        if(stack==null)return ItemStack.EMPTY;
        var result=render(stack);
        if(stack.wear()>0)result.setDamageValue(stack.wear());
        return result;
    }
    ItemStack render(Stack stack){
        String key=stack.key();
        String icon=SupplyPlan.powers.contains(key)?"nether_star":SupplyPlan.effects.contains(key)?"feather":key;
        var item=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(icon)),stack.count());
        String name=room.game.supply.labels.get(key);
        if(name!=null)item.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal(name));
        if(pillars!=null&&PillarPlay.special(key))PillarPlay.mark(item,key);
        return item;
    }
    private record Drag(int type,long revision,Set<Integer> slots){}
    private final Map<UUID,Drag> drags=new HashMap<>();
    boolean dragging(UUID id){return drags.containsKey(id);}
    void click(ServerPlayer p,ServerboundContainerClickPacket packet,long tick){
        var id=p.getUUID();
        var bar=SmallGame.live.sessions.get(id).bar;
        var drag=drags.remove(id);
        int from=slot(packet.slotNum()),button=packet.buttonNum();
        if(packet.containerId()!=0||packet.stateId()!=p.inventoryMenu.getStateId()
            &&!(packet.containerInput()==net.minecraft.world.inventory.ContainerInput.PICKUP&&bar.compatibleClick(packet.stateId(),from)
                &&((packet.stateId()+1)&32767)==p.inventoryMenu.getStateId())
            ||bar.storage!=this||bar.storageRevision!=bags.revision(id))return;
        if(packet.containerInput()==net.minecraft.world.inventory.ContainerInput.QUICK_CRAFT){
            int type=button>>>2,phase=button&3;
            if(type>1||bags.get(id,MatchStorage.CURSOR)==null)return;
            if(phase==0&&packet.slotNum()==-999)drags.put(id,new Drag(type,bags.revision(id),new LinkedHashSet<>()));
            else if(drag!=null&&drag.type==type&&drag.revision==bags.revision(id)){
                if(phase==1&&from>=0&&from<MatchStorage.HEAD&&drag.slots.size()<36){
                    drag.slots.add(from);drags.put(id,drag);
                }else if(phase==2&&packet.slotNum()==-999)bags.distribute(id,drag.slots,type==1,tick,drag.revision);
            }
            return;
        }
        if(packet.slotNum()==-999&&packet.containerInput()==net.minecraft.world.inventory.ContainerInput.PICKUP&&(button==0||button==1))
            drop(p,MatchStorage.CURSOR,tick,button==0);
        if(from<0)return;
        if(survival!=null&&!survival.damage()&&from>=37)return;
        long rev=bags.revision(id);
        switch(packet.containerInput()){
            case PICKUP -> {if(button==0||button==1)bags.click(id,from,button==1,tick,rev);}
            case QUICK_MOVE -> {if(button==0||button==1)bags.quickMove(id,from,tick,rev);}
            case SWAP -> {if(button>=0&&button<8||button==40)bags.swap(id,from,button==40?36:button,tick,rev);}
            case THROW -> {if((button==0||button==1)&&bags.get(id,41)==null)drop(p,from,tick,button==1);}
            default -> {}
        }
    }
    void drop(ServerPlayer p,int slot,long tick,boolean whole){
        var id=p.getUUID();
        var old=bags.get(id,slot);
        if(old==null||ground.size()>=64||slot==MatchStorage.MENU)return;
        var item=show(id,slot);
        if(!whole)item.setCount(1);
        var entity=new RoomDrop(room.matchLevel,p.getEyePosition().add(0,-.3,0),item,p.getLookAngle().scale(.3).add(0,.1,0));
        if(!room.matchLevel.addFreshEntity(entity))return;
        bags.drop(id,slot,tick,whole).ifPresentOrElse(key->ground.put(key,new Ground(entity,tick+40)),entity::discard);
    }
    public void issue(UUID id,List<Stack> groups,int tier){
        long number=++serial;
        var p=present.get(id);
        var result=pillars==null?bags.issue(id,number,groups,-1):MatchStorage.Result.APPLIED;
        if(pillars!=null){
            if(p==null)return;
            for(var stack:groups){
                var item=render(stack);
                if(PillarPlay.special(stack.key()))Platform.tell(p,"§6"+item.getHoverName().getString()+" §f"+PillarPlay.help(stack.key()));
                p.getInventory().add(item);
                if(!item.isEmpty())p.drop(item,false);
            }
            p.inventoryMenu.broadcastChanges();
        }
        if(result==MatchStorage.Result.NOTICE_REQUIRED){
            Platform.tell(p,"暂存已满，将移除最早一份补给");
            result=bags.issue(id,number,groups,bags.oldest(id));
        }
        if(result==MatchStorage.Result.REJECTED||result==MatchStorage.Result.NOTICE_REQUIRED)
            throw new IllegalStateException("补给事务失败");
        if(result==MatchStorage.Result.QUEUED)Platform.tell(p,bags.get(id,41)==null?"背包已满，补给已整份暂存":"正在整理，放下手中物品后补发");
        if(result==MatchStorage.Result.APPLIED)lastAward.put(id,bags.revision(id));
        if(tier==-1)return;
        if(tier>=0)room.game.previewTier.remove(id);
        var plan=room.game.supply;
        var parts=new ArrayList<String>();
        for(var stack:groups){
            var entry=plan.entries.stream().filter(x->x.key().equals(stack.key())).findFirst().orElse(null);
            int level=tier>=0?tier:entry==null?0:entry.tier();
            if(tier>=0)count(id,level); // Only scheduled draws, not relic or centre prize stacks.
            String name=plan.labels.getOrDefault(stack.key(),render(stack).getHoverName().getString());
            String hint=stack.key().equals("rescue")?"自动":stack.key().equals("dice")?"重抽副手":
                solid(stack.key())?"搭建":SupplyPlan.powers.contains(stack.key())||SupplyPlan.effects.contains(stack.key())?"右键":"";
            parts.add(colors.get(level)+" "+name+"×"+stack.count()+" "+hint+"§r");
            if(level==4)for(var viewer:present.values())Platform.tell(viewer,p.getScoreboardName()+" 获得传说物资 · "+name);
        }
        String label=result==MatchStorage.Result.QUEUED?"暂存 ":"获得 ";
        notices.put(id,Notice.merge(notices.get(id),label+String.join(" · ",parts),SmallGame.live.now));
    }
    public void preview(UUID id,int tier,long due){
        room.game.previewTier.put(id,colors.get(tier));
    }
    boolean protectedAt(UUID id,long now){
        return now-room.start<(survival==null?0:survival.protection())||guard.getOrDefault(id,0L)>now;
    }
    boolean attack(ServerPlayer attacker,ServerPlayer victim,long tick){
        var id=attacker.getUUID();var target=victim.getUUID();
        if(protectedAt(id,tick)||protectedAt(target,tick)||actions.blocks(target,tick))return false;
        // Pack-specific combat when vanilla room PvP is off.
        int slot=attacker.getInventory().getSelectedSlot();
        var weapon=bags.get(id,slot);
        int strength=weapon==null?0:switch(weapon.key()){
            case "wooden_sword"->4;case "stone_sword"->5;case "iron_sword"->6;default->0;
        };
        if(strength>0&&survival!=null&&survival.damage()){
            bags.damage(id,slot,show(id,slot).getMaxDamage());
            hurt(target,strength,tick,"对抗");
            return true;
        }
        return survival!=null&&survival.push();
    }
    void hurt(UUID id,int amount,long tick,String reason){
        if(survival==null||!survival.damage()||amount<=0||protectedAt(id,tick)||!room.game.alive(id))return;
        int armor=0;
        for(int i=37;i<=40;i++){
            var part=bags.get(id,i);
            if(part==null)continue;
            armor+=part.key().startsWith("iron_")?3:part.key().startsWith("chainmail_")?2:1;
            bags.damage(id,i,show(id,i).getMaxDamage());
        }
        var player=present.get(id);
        float left=(room.pvp()&&player!=null?player.getHealth():health.getOrDefault(id,20))-Math.max(1,amount*(25-armor)/25);
        if(room.pvp()&&player!=null&&left>0)player.setHealth(left);
        health.put(id,Math.max(0,(int)Math.ceil(left)));
        if(left<=0)room.game.eliminate(id,tick,reason);
    }
    void before(long tick,Map<UUID,Api.Foot> feet){
        if(survival==null)return;
        long time=tick-room.start;
        build.limit=survival.radius(time,room.game.board().islandBoundary());
        build.advance(tick,survival.bottom(time));
        for(var e:feet.entrySet()){
            var id=e.getKey();var f=e.getValue();
            if(rewards!=null){
                var p=present.get(id);
                if((pillars!=null||!survival.gradualBorder())&&p!=null&&f.y()<build.bottom&&rewards.rescue(p,tick)){
                    var v=p.position();
                    e.setValue(new Api.Foot(v.x-room.centerX(),v.y-160,v.z-room.shiftZ,true));continue;
                }
                if(p!=null)rewards.remember(p,tick);
            }
            if(pillars!=null)continue;
            double peak=peaks.merge(id,f.y(),Math::max);
            if(f.grounded()){
                peaks.put(id,f.y());
                hurt(id,(int)Math.ceil(peak-f.y()-3),tick,"跌落");
            }
        }
        room.suspended.forEach((id,foot)->{if(room.game.alive(id))feet.putIfAbsent(id,foot);});
        if(survival.gradualBorder()&&tick>pulse&&time%20==0){
            pulse=tick;
            for(var e:feet.entrySet()){
                UUID id=e.getKey();
                int amount=survival.exposure(time,e.getValue(),room.game.board().islandBoundary());
                if(amount==0||!room.game.alive(id))continue;
                var player=present.get(id);
                float hp=(pillars!=null||room.pvp())?(player!=null?player.getHealth():disconnectedHP.getOrDefault(id,20f)):health.getOrDefault(id,20);
                float left=hp-amount;
                if(disconnectedHP.containsKey(id))disconnectedHP.put(id,left);
                health.put(id,Math.max(0,(int)Math.ceil(left)));
                if(left<=0)room.game.eliminate(id,tick,amount==4?"岩浆":"圈外");
                else if((pillars!=null||room.pvp())&&player!=null){
                    player.setHealth(left);
                    player.sendOverlayMessage(Component.literal("§c已在边界外 · 每秒扣 2 点生命，请向中心移动"));
                }
            }
        }
    }
    private final Map<UUID,ServerPlayer> bordered=new HashMap<>();
    private double lastRadius=-1;
    private void restoreBorder(UUID id){
        var p=bordered.remove(id);
        if(p!=null&&!p.hasDisconnected())p.connection.send(new net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket(p.level().getWorldBorder()));
    }
    private void border(double radius){
        var boundary=new net.minecraft.world.level.border.WorldBorder();
        boundary.setCenter(room.centerX()+.5,room.shiftZ+.5);boundary.setSize(2*radius);
        boundary.setWarningBlocks(2);boundary.setWarningTime(0);
        double target=survival.radius(SmallGame.live.now-room.start+10,room.game.board().islandBoundary());
        if(target<radius)boundary.lerpSizeBetween(2*radius,2*target,10,0);
        for(var p:present.values())if(p.level()==room.matchLevel&&!p.isChangingDimension()&&p.connection.hasClientLoaded()){
            if(bordered.put(p.getUUID(),p)!=p)p.connection.send(new net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket(boundary));
            else if(target<radius)p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetBorderLerpSizePacket(boundary));
            else if(lastRadius!=radius)p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetBorderSizePacket(boundary));
        }
        for(var id:List.copyOf(bordered.keySet()))if(!present.containsKey(id))restoreBorder(id);
        lastRadius=radius;
    }
    void close(){
        if(pillars!=null)pillars.close();
        for(var id:List.copyOf(bordered.keySet()))restoreBorder(id);
        if(lava!=null)lava.close();
        for(var g:ground.values())g.entity.discard();
        ground.clear();
        for(var p:present.values())gravity(p,false);
    }
    void leave(UUID id){
        if(pillars!=null&&present.containsKey(id))pillars.detach(present.get(id),false);
        restoreBorder(id);
        mining.remove(id);drags.remove(id);
        if(lava!=null)lava.detach(id);
        if(present.containsKey(id)){gravity(present.get(id),false);}
        present.remove(id);
        bags.leave(id);
    }
    Api.Pos local(net.minecraft.core.BlockPos b){
        return new Api.Pos(b.getX()-room.centerX(),b.getY()-160,b.getZ()-room.shiftZ);
    }
    net.minecraft.world.phys.BlockHitResult ray(ServerPlayer p){
        var eye=p.getEyePosition();
        return p.level().clip(new net.minecraft.world.level.ClipContext(eye,eye.add(p.getLookAngle().scale(4.5)),
            net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
    }
    static boolean solid(String key){
        return key.endsWith("_wool")||key.endsWith("_concrete")||key.endsWith("_planks")||
            Set.of("stone","cobblestone","dirt","glass","snow_block","stone_bricks","polished_andesite",
                "quartz_block","bricks","calcite","hay_block","moss_block","pumpkin","slime_block","honey_block","packed_ice","ice","oak_leaves","cherry_leaves","ladder","cobweb","water_bucket").contains(key);
    }
    // Native survival predicts bucket and placement sounds for the actor. The ledger
    // replaces vanilla's world broadcast, so supply it only to nearby room members.
    private void feedback(ServerPlayer actor,net.minecraft.core.BlockPos at,net.minecraft.sounds.SoundEvent sound,long tick){
        for(var viewer:present.values()){
            if(viewer!=actor&&viewer.level()==room.matchLevel&&!viewer.hasDisconnected()
                &&!room.offline.containsKey(viewer.getUUID())&&at.closerToCenterThan(viewer.position(),16))
                room.sounds.action(viewer,at,sound,tick);
        }
    }
    boolean scoop(ServerPlayer p,long tick){
        if(build==null||p.containerMenu!=p.inventoryMenu)return false;
        var id=p.getUUID();int slot=p.getInventory().getSelectedSlot();var stack=bags.get(id,slot);
        if(stack==null||!stack.key().equals("bucket"))return false;
        var eye=p.getEyePosition();
        var hit=p.level().clip(new net.minecraft.world.level.ClipContext(eye,eye.add(p.getLookAngle().scale(4.5)),
            net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY,p));
        var target=local(hit.getBlockPos());
        if(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&build.water.contains(target)
                &&p.level().getFluidState(hit.getBlockPos()).isSource())
            if(bags.exchange(id,slot,stack,new Stack("water_bucket",1),()->build.dismantle(id,target,tick)))
                feedback(p,hit.getBlockPos(),net.minecraft.sounds.SoundEvents.BUCKET_FILL,tick);
        return true;
    }
    void place(ServerPlayer p,net.minecraft.world.phys.BlockHitResult hit,long tick){
        if(build==null||p.level()!=room.matchLevel||p.containerMenu!=p.inventoryMenu)return;
        if(scoop(p,tick))return;
        var actual=ray(p);
        if(actual.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK||
            !hit.getBlockPos().equals(actual.getBlockPos())||hit.getDirection()!=actual.getDirection())return;
        var base=local(actual.getBlockPos());
        if(!build.cells.containsKey(base)&&!room.game.board().cells().containsKey(base)||base.y()<build.bottom)return;
        int slot=p.getInventory().getSelectedSlot();
        var id=p.getUUID();var stack=bags.get(id,slot);
        if(stack==null||!solid(stack.key()))return;
        var target=local(actual.getBlockPos().relative(actual.getDirection()));
        if(stack.key().equals("water_bucket")){
            if(bags.exchange(id,slot,stack,new Stack("bucket",1),()->build.flow(id,target,tick))){
                count(id,5);feedback(p,actual.getBlockPos().relative(actual.getDirection()),net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,tick);
            }
            return;
        }
        if(stack.key().equals("ladder")&&(!actual.getDirection().getAxis().isHorizontal()||
            !p.level().getBlockState(hit.getBlockPos()).isFaceSturdy(p.level(),hit.getBlockPos(),hit.getDirection())))return;
        String material=switch(stack.key()){
            case "ice"->"packed_ice"; // never melt into uncontrolled fluid
            case "ladder"->"ladder:"+actual.getDirection().name();
            default->stack.key();
        };
        if(bags.spend(id,slot,stack,()->build.place(id,Map.of(target,material),tick,0))){
            count(id,5);
            var at=actual.getBlockPos().relative(actual.getDirection());
            feedback(p,at,p.level().getBlockState(at).getSoundType().getPlaceSound(),tick);
        }
    }
    void dig(ServerPlayer p,net.minecraft.core.BlockPos pos,boolean start,long tick){
        UUID id=p.getUUID();
        if(!start){
            var old=mining.get(id);
            if(old!=null&&old.cell.equals(local(pos)))mining.remove(id);
            return;
        }
        var cell=local(pos);
        int slot=p.getInventory().getSelectedSlot();
        if(build==null||slot==MatchStorage.MENU||build.water.contains(cell)||p.level()!=room.matchLevel
                ||p.containerMenu!=p.inventoryMenu||p.isSpectator()){
            mining.remove(id);
            return;
        }
        mining.compute(id,(key,prior)->Dig.start(prior,cell,tick,slot,bags.get(id,slot),build.cells.get(cell)));
    }
    private void mine(long now){
        mining.entrySet().removeIf(e->{
            var p=present.get(e.getKey());
            if(p==null||p.isSpectator()||p.level()!=room.matchLevel||p.containerMenu!=p.inventoryMenu)return true;
            var hit=ray(p);var dig=e.getValue();
            if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK||!local(hit.getBlockPos()).equals(dig.cell))return true;
            var id=e.getKey();
            if(p.getInventory().getSelectedSlot()!=dig.slot||!MatchStorage.sameTool(dig.tool,bags.get(id,dig.slot))
                ||dig.original!=build.cells.get(dig.cell)||!dig.original.owner().equals(id)&&protectedAt(id,now))return true;
            var pos=hit.getBlockPos();
            var state=p.level().getBlockState(pos);
            var tool=show(id,dig.slot);
            boolean harvest=!state.requiresCorrectToolForDrops()||tool.isCorrectToolForDrops(state);
            float hardness=state.getDestroySpeed(p.level(),pos);
            if(hardness<0)return true;
            float speed=tool.getDestroySpeed(state)*p.getDestroySpeed(state);
            if((now-dig.since+1)*speed<hardness*(harvest?30:100))return false;
            var loot=harvest?net.minecraft.world.level.block.Block.getDrops(state,room.matchLevel,pos,null,p,tool)
                    :List.<ItemStack>of();
            if(!breakWithDrops(id,dig.cell,pos,loot,now)){
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(p.level(),pos));
                return true;
            }
            count(id,6);
            if(hardness>0&&tool.isDamageableItem()){
                var stats=tool.get(net.minecraft.core.component.DataComponents.TOOL);
                int cost=stats==null?0:stats.damagePerBlock();
                for(int i=0;i<cost&&bags.get(id,dig.slot)!=null;i++)bags.damage(id,dig.slot,tool.getMaxDamage());
            }
            return true;
        });
    }
    // Reserve every ledger entry and entity before committing the world change.
    private boolean breakWithDrops(UUID id,Api.Pos cell,net.minecraft.core.BlockPos pos,List<ItemStack> loot,long now){
        var staged=new HashMap<UUID,Ground>();
        boolean committed=false;
        try{
            for(var result:loot){
                if(result.isEmpty())continue;
                var stack=new Stack(BuiltInRegistries.ITEM.getKey(result.getItem()).getPath(),result.getCount());
                var entity=new RoomDrop(room.matchLevel,Vec3.atCenterOf(pos),result,new Vec3(0,.2,0));
                var key=bags.loot(stack,now);
                if(key.isEmpty())return false;
                staged.put(key.get(),new Ground(entity,now+10));
                if(!room.matchLevel.addFreshEntity(entity))return false;
            }
            var broken=room.matchLevel.getBlockState(pos);
            if(!build.dismantle(id,cell,now))return false;
            ground.putAll(staged);
            committed=true;
            var actor=SmallGame.live.player(id);
            if(actor!=null&&actor.level()==room.matchLevel)room.sounds.block(actor,pos,broken,true,now);
            return true;
        }finally{
            if(!committed)staged.forEach((key,g)->{bags.cancelLoot(key);g.entity.discard();});
        }
    }
    void tick(long now,Collection<ServerPlayer> online){
        particles=0;
        for(var id:seats)if(bags.active(id)&&!room.game.alive(id)){
            if(rewards!=null)rewards.relic(id,now);
            leave(id);
        }
        present.clear();
        for(var p:online)if(room.game.alive(p.getUUID())&&bags.active(p.getUUID()))present.put(p.getUUID(),p);
        if(pillars!=null)pillars.tick(present.values(),now-room.start);
        if(build!=null){if(survival==null)build.advance(now,-24);mine(now);}
        if(build!=null)for(var p:present.values()){
            if(p.isInWater())peaks.put(p.getUUID(),p.getY()-160);
        }
        if(lava!=null)lava.frame(now-room.start,present,survival);
        else if(survival!=null&&survival.shrinkOnly()&&(now-room.start)%10==0){
            double radius=survival.radius(now-room.start,room.game.board().islandBoundary());
            border(radius);
        }
        if(survival!=null)for(var p:present.values()){
            int hp=health.getOrDefault(p.getUUID(),20);
            if(pillars==null&&!room.pvp()&&p.getHealth()!=hp)p.setHealth(hp);
            if(pillars!=null&&now-room.start==survival.duration()/2)Platform.tell(p,"§e世界边界开始持续缩小，圈外每秒扣 2 点生命");
            if(survival.warning(now-room.start))Platform.tell(p,survival.warningText());
        }
        if(gravityEnd>=0&&now-room.start>=gravityEnd){
            gravityEnd=-1;
            for(var p:present.values()){gravity(p,false);Platform.tell(p,"低重力结束");}
        }
        if(clocks.isEmpty())clock.tick(now-room.start,present.keySet(),this);
        else for(var c:clocks.values())c.tick(now-room.start,present.keySet(),this,seats);
        if(gravityEnd>=0)for(var p:present.values())gravity(p,true);
        if(rewards!=null){
            rewards.tick(now);
            actions.tick(now);
            room.game.nextCenter=rewards.next<rewards.stop?rewards.next:-1;
            if(now-room.start==rewards.stop-100)for(var p:present.values())Platform.tell(p,"中央礼物将在 5 秒后停止");
        }
        bags.expire(now);

        for(var it=ground.entrySet().iterator();it.hasNext();){
            var e=it.next();var g=e.getValue();
            var entity=g.entity;
            if(!entity.isAlive()||!bags.onGround(e.getKey())||entity.getY()<130
                    ||Math.hypot(entity.getX()-room.centerX()-.5,entity.getZ()-room.shiftZ-.5)>room.game.board().islandBoundary()+1){
                entity.discard();it.remove();continue;
            }
            if(now<g.ready)continue;
            for(var p:present.values()){
                if(!p.getBoundingBox().inflate(1,.5,1).intersects(entity.getBoundingBox()))continue;
                if(bags.pickup(p.getUUID(),e.getKey(),now)){
                    p.take(entity,entity.getItem().getCount());
                    entity.discard();it.remove();break;
                }
            }
        }
    }
}
