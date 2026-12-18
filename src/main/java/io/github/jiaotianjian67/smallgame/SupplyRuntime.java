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

/** One room owns the ledgers. No ItemEntity, real cursor or real inventory mutation. */
final class SupplyRuntime implements SupplyClock.Sink {
    final MatchStorage bags;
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
        int taken=0;
        for(var it=ground.entrySet().iterator();it.hasNext()&&taken<8;){
            var e=it.next();
            if(p.position().distanceToSqr(e.getValue().pos)<=64&&bags.pickup(p.getUUID(),e.getKey(),now)){it.remove();taken++;}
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
        if(lava!=null&&room.pvp())disconnectedHP.put(id,player.getHealth());
        gravity(player,false);
        present.remove(id);
        waterViewsOnDisconnect(id);
    }
    void resume(ServerPlayer player){
        Float hp=disconnectedHP.remove(player.getUUID());
        if(hp!=null&&hp>0){player.setHealth(hp);present.put(player.getUUID(),player);}
    }
    private long pulse=Long.MIN_VALUE;
    final Map<UUID,Integer> health=new HashMap<>();
    final Map<UUID,Double> peaks=new HashMap<>();
    final Map<UUID,Long> guard=new HashMap<>();
    private record Dig(Api.Pos cell,long since){}
    private final Map<UUID,Dig> mining=new HashMap<>();
    final Map<UUID,ServerPlayer> present=new LinkedHashMap<>();
    private record Ground(Vec3 pos,long born,UUID owner){}
    private final Map<UUID,Ground> ground=new LinkedHashMap<>();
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
        rewards=plan.rewards?new SupplyRewards(this):null;
        bags=new MatchStorage(plan.allowed,new MatchStorage.Backup(){
            public boolean save(UUID id){return arenas.supplyBackup(id);}
            // The original snapshot stays owned by Arenas until the player exits the lobby.
            public boolean restore(UUID id){return true;}
        });
        for(UUID id:r.members.keySet())if(!bags.enter(id))throw new IllegalStateException("比赛背包快照未就绪");
    }
    static SupplyRuntime active(ServerPlayer p){
        if(SmallGame.live==null)return null;
        var id=p.getUUID();
        var r=SmallGame.live.seats.get(id);
        return r!=null&&r.supplies!=null&&r.supplies.present.get(id)==p&&r.game.alive(id)?r.supplies:null;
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
        return item;
    }
    void click(ServerPlayer p,ServerboundContainerClickPacket packet,long tick){
        var id=p.getUUID();
        var bar=SmallGame.live.sessions.get(id).bar;
        int from=slot(packet.slotNum()),button=packet.buttonNum();
        if(packet.containerId()!=0||packet.stateId()!=p.inventoryMenu.getStateId()
            ||bar.storage!=this||bar.storageRevision!=bags.revision(id)||from<0)return;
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
        bags.drop(id,slot,tick,whole).ifPresent(key->ground.put(key,new Ground(p.position(),tick,id)));
    }
    public void issue(UUID id,List<Stack> groups,int tier){
        long number=++serial;
        var result=bags.issue(id,number,groups,-1);
        var p=present.get(id);
        if(result==MatchStorage.Result.NOTICE_REQUIRED){
            Platform.tell(p,"暂存已满，将移除最早一份补给");
            result=bags.issue(id,number,groups,bags.oldest(id));
        }
        if(result==MatchStorage.Result.REJECTED||result==MatchStorage.Result.NOTICE_REQUIRED)
            throw new IllegalStateException("补给事务失败");
        if(result==MatchStorage.Result.QUEUED)Platform.tell(p,bags.get(id,41)==null?"背包已满，补给已整份暂存":"正在整理，放下手中物品后补发");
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
                if(lava==null&&p!=null&&f.y()<build.bottom&&rewards.rescue(p,tick)){
                    var v=p.position();
                    e.setValue(new Api.Foot(v.x-room.centerX(),v.y-160,v.z-room.shiftZ,true));continue;
                }
                if(p!=null)rewards.remember(p,tick);
            }
            double peak=peaks.merge(id,f.y(),Math::max);
            if(f.grounded()){
                peaks.put(id,f.y());
                hurt(id,(int)Math.ceil(peak-f.y()-3),tick,"跌落");
            }
        }
        room.suspended.forEach((id,foot)->{if(room.game.alive(id))feet.putIfAbsent(id,foot);});
        if(lava!=null&&tick>pulse&&time%20==0){
            pulse=tick;
            for(var e:feet.entrySet()){
                UUID id=e.getKey();
                int amount=survival.exposure(time,e.getValue(),room.game.board().islandBoundary());
                if(amount==0||!room.game.alive(id))continue;
                var player=present.get(id);
                float hp=room.pvp()?(player!=null?player.getHealth():disconnectedHP.getOrDefault(id,20f)):health.getOrDefault(id,20);
                float left=hp-amount;
                if(disconnectedHP.containsKey(id))disconnectedHP.put(id,left);
                health.put(id,Math.max(0,(int)Math.ceil(left)));
                if(left<=0)room.game.eliminate(id,tick,amount==4?"岩浆":"圈外");
                else if(room.pvp()&&player!=null)player.setHealth(left);
            }
        }
    }
    private final Map<UUID,Set<Api.Pos>> waterViews=new HashMap<>();
    // No fluid is written to the world. Send only changed cells and bound motion on the server.
    void water(ServerPlayer p,boolean clear){
        if(build==null)return;
        var next=clear?Set.<Api.Pos>of():build.water;
        var old=waterViews.getOrDefault(p.getUUID(),Set.of());
        if(old.equals(next))return;
        var all=new HashSet<>(old);all.addAll(next);
        for(var pos:all){
            if(old.contains(pos)==next.contains(pos))continue;
            var b=Arenas.center(room.slot).offset(pos.x()+room.shiftX,pos.y(),pos.z()+room.shiftZ);
            if(p.level()==room.matchLevel)p.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(b,
                next.contains(pos)?net.minecraft.world.level.block.Blocks.WATER.defaultBlockState():p.level().getBlockState(b)));
        }
        if(clear)waterViews.remove(p.getUUID());else waterViews.put(p.getUUID(),Set.copyOf(next));
    }
    void waterViewsOnDisconnect(UUID id){if(lava!=null)lava.detach(id);waterViews.remove(id);mining.remove(id);}
    void close(){if(lava!=null)lava.close();for(var p:present.values()){gravity(p,false);water(p,true);}}
    void leave(UUID id){
        if(lava!=null)lava.detach(id);
        if(present.containsKey(id)){gravity(present.get(id),false);water(present.get(id),true);}
        present.remove(id);
        bags.leave(id);
    }
    Api.Pos local(net.minecraft.core.BlockPos b){
        return new Api.Pos(b.getX()-room.centerX(),b.getY()-160,b.getZ()-room.shiftZ);
    }
    private net.minecraft.world.phys.BlockHitResult ray(ServerPlayer p){
        var eye=p.getEyePosition();
        return p.level().clip(new net.minecraft.world.level.ClipContext(eye,eye.add(p.getLookAngle().scale(4.5)),
            net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
    }
    static boolean solid(String key){
        return key.endsWith("_wool")||key.endsWith("_concrete")||key.endsWith("_planks")||
            Set.of("stone","cobblestone","dirt","glass","snow_block","stone_bricks","polished_andesite",
                "quartz_block","bricks","calcite","hay_block","moss_block","pumpkin","slime_block","honey_block","packed_ice","ice","oak_leaves","cherry_leaves","ladder","cobweb","water_bucket").contains(key);
    }
    void place(ServerPlayer p,net.minecraft.world.phys.BlockHitResult hit,long tick){
        if(build==null||p.level()!=room.matchLevel||p.containerMenu!=p.inventoryMenu)return;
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
            if(bags.spend(id,slot,stack,()->build.flow(id,target,tick)))count(id,5);
            return;
        }
        if(stack.key().equals("ladder")&&(!actual.getDirection().getAxis().isHorizontal()||
            !p.level().getBlockState(hit.getBlockPos()).isFaceSturdy(p.level(),hit.getBlockPos(),hit.getDirection())))return;
        String material=switch(stack.key()){
            case "ice"->"packed_ice"; // never melt into uncontrolled fluid
            case "ladder"->"ladder:"+actual.getDirection().name();
            default->stack.key();
        };
        if(bags.spend(id,slot,stack,()->build.place(id,Map.of(target,material),tick,0)))count(id,5);
    }
    void dig(ServerPlayer p,net.minecraft.core.BlockPos pos,boolean start,long tick){
        UUID id=p.getUUID();mining.remove(id);
        if(build==null||!start||!build.cells.containsKey(local(pos)))return;
        mining.put(id,new Dig(local(pos),tick));
    }
    private void mine(long now){
        mining.entrySet().removeIf(e->{
            var p=present.get(e.getKey());
            if(p==null||p.level()!=room.matchLevel||p.containerMenu!=p.inventoryMenu)return true;
            var hit=ray(p);var dig=e.getValue();
            if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK||!local(hit.getBlockPos()).equals(dig.cell))return true;
            if(now-dig.since<10)return false;
            var cell=build.cells.get(dig.cell);
            if(cell!=null&&(cell.owner().equals(e.getKey())||!protectedAt(e.getKey(),now)))
                if(build.dismantle(e.getKey(),dig.cell,now))count(e.getKey(),6);
            return true;
        });
    }
    void tick(long now,Collection<ServerPlayer> online){
        particles=0;
        for(var id:seats)if(bags.active(id)&&!room.game.alive(id)){
            if(rewards!=null)rewards.relic(id,now);
            leave(id);
        }
        for(var old:present.values())if(!room.game.alive(old.getUUID()))water(old,true);
        present.clear();
        for(var p:online)if(room.game.alive(p.getUUID())&&bags.active(p.getUUID()))present.put(p.getUUID(),p);
        if(build!=null){if(survival==null)build.advance(now,-24);mine(now);}
        if(build!=null)for(var p:present.values()){
            water(p,false);
            if(build.water.contains(local(p.blockPosition()))){
                peaks.put(p.getUUID(),p.getY()-160);
                var v=p.getDeltaMovement();
                if(v.y<-.1){p.setDeltaMovement(v.x,-.1,v.z);p.hurtMarked=true;}
            }
        }
        if(lava!=null)lava.frame(now-room.start,present,survival);
        if(survival!=null)for(var p:present.values()){
            int hp=health.getOrDefault(p.getUUID(),20);
            if(!room.pvp()&&p.getHealth()!=hp)p.setHealth(hp);
            if(survival.warning(now-room.start))Platform.tell(p,lava!=null?"岩浆即将上涨或安全区缩小，请向中心高处移动":"虚空或边界即将收缩，请向中心高处移动");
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
            if(now-g.born>=300){it.remove();continue;}
            boolean emit=now%10==0;
            for(var p:present.values()){
                double dist=p.position().distanceToSqr(g.pos);
                if(emit&&dist<256&&particle())p.level().sendParticles(p,ParticleTypes.HAPPY_VILLAGER,false,false,
                    g.pos.x,g.pos.y+.3,g.pos.z,1,0,0,0,0);
                if(dist>1.5||g.owner.equals(p.getUUID())&&now-g.born<20)continue;
                if(bags.pickup(p.getUUID(),e.getKey(),now)){it.remove();break;}
            }
        }
    }
}
