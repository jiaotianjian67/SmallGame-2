package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.mixin.EntityFlags;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.advancements.criterion.BlockPredicate;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;

/** Virtual items never enter inventory, saves, drops or the room snapshot. */
public final class Hotbar {
    private final ItemStack[] overlay=new ItemStack[9];
    private boolean locked, playing, spectating, preparing, ready;
    private net.minecraft.core.BlockPos pursuitTarget;
    private String target="";
    private ServerPlayer owner;
    private CaptureTools.Item shownReward;
    private ItemStack offhand;
    private String item="";
    private Loadout.Belt belt;
    private int revision;
    SupplyRuntime storage;
    long storageRevision=-1;
    private final MatchStorage.Stack[] shown=new MatchStorage.Stack[42];
    private boolean refreshStorage;
    private int awardState=-1;
    private final BitSet awardSlots=new BitSet();
    boolean compatibleClick(int state,int source){
        return state==awardState&&source>=0&&!awardSlots.get(source)&&!awardSlots.get(MatchStorage.CURSOR);
    }
    private void storageDelta(ServerPlayer p,boolean initial){
        var id=p.getUUID();
        var menu=p.inventoryMenu;
        awardState=-1;
        awardSlots.clear();
        for(int i=0;i<shown.length;i++){
            var stack=storage.bags.get(id,i);
            if(!Objects.equals(shown[i],stack))awardSlots.set(i);
            shown[i]=stack;
        }
        if(initial){menu.sendAllDataToRemote();return;}
        if(awardSlots.isEmpty())return;
        int state=menu.getStateId();
        // Only isolated incoming grants may rebase an in-flight pickup of an unrelated slot.
        if(storage.lastAward.getOrDefault(id,-1L)==storageRevision)awardState=state;
        if(awardSlots.nextSetBit(0)!=MatchStorage.CURSOR)state=menu.incrementStateId();
        for(int i=5;i<=45;i++){
            int slot=SupplyRuntime.slot(i);
            if(slot>=0&&awardSlots.get(slot))
                p.connection.send(new ClientboundContainerSetSlotPacket(0,state,i,storage.show(id,slot)));
        }
        if(awardSlots.get(MatchStorage.CURSOR))
            p.connection.send(new ClientboundSetCursorItemPacket(storage.show(id,MatchStorage.CURSOR)));
    }
    int opening=-1;
    private final Hands hands=new Hands();

    // Null means vanilla owns the slot. Overlay stacks are replaced, never mutated.
    static final class Hands {
        private ItemStack main,other;
        private static boolean same(ItemStack a,ItemStack b){
            return a==b || (a!=null && b!=null && ItemStack.matches(a,b));
        }
        int changes(ItemStack selected,ItemStack secondary){
            int mask=(same(main,selected)?0:1)|(same(other,secondary)?0:2);
            main=selected;
            other=secondary;
            return mask;
        }
    }

    static void startTracking(net.minecraft.world.entity.Entity entity,ServerPlayer viewer){
        if(!(entity instanceof ServerPlayer p) || SmallGame.live==null || p==viewer)return;
        var session=SmallGame.live.sessions.get(p.getUUID());
        if(session==null || session.bar.owner!=p || !session.bar.locked)return;
        var bar=session.bar;
        int mask=(bar.selected()==null?0:1)|(bar.offhand==null?0:2);
        if(mask!=0)viewer.connection.send(bar.equipment(mask));
    }

    private ItemStack selected(){
        int slot=owner.getInventory().getSelectedSlot();
        if(slot==4&&shownGold>0)return ItemStack.EMPTY; // observers must not see a private balance
        return slot>=0 && slot<overlay.length?overlay[slot]:null;
    }
    private ClientboundSetEquipmentPacket equipment(int mask){
        var slots=new ArrayList<Pair<EquipmentSlot,ItemStack>>(2);
        if((mask&1)!=0)slots.add(Pair.of(EquipmentSlot.MAINHAND,
            (selected()==null?owner.getMainHandItem():selected()).copy()));
        if((mask&2)!=0)slots.add(Pair.of(EquipmentSlot.OFFHAND,
            (offhand==null?owner.getOffhandItem():offhand).copy()));
        return new ClientboundSetEquipmentPacket(owner.getId(),slots);
    }

    private static ItemStack tool(boolean sustained,boolean spires){
        var stack=new ItemStack(Items.WOODEN_SHOVEL);
        // Keep the vanilla client in its mining state until release or target change.
        if(sustained)stack.set(DataComponents.TOOL,new net.minecraft.world.item.component.Tool(List.of(),.001f,0,false));
        var snow=BlockPredicate.Builder.block().of(BuiltInRegistries.BLOCK,Blocks.SNOW).build();
        var allowed=spires?List.of(snow,BlockPredicate.Builder.block().of(BuiltInRegistries.BLOCK,Blocks.BLUE_ICE).build()):List.of(snow);
        stack.set(DataComponents.CAN_BREAK,new AdventureModePredicate(allowed));
        stack.set(DataComponents.UNBREAKABLE,net.minecraft.util.Unit.INSTANCE);
        stack.set(DataComponents.TOOLTIP_DISPLAY,TooltipDisplay.DEFAULT
            .withHidden(DataComponents.CAN_BREAK,true).withHidden(DataComponents.UNBREAKABLE,true)
            .withHidden(DataComponents.ATTRIBUTE_MODIFIERS,true));
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(sustained?"§b木铲 · 按住左键逐层采集":"§b木铲 · 左键采集一层"));
        return stack;
    }

    boolean projected(ServerPlayer p,int slot){
        return locked&&owner==p&&slot>=0&&slot<overlay.length&&overlay[slot]!=null;
    }

    void resendSelected(ServerPlayer p){
        if(!locked||p!=owner)return;
        int slot=p.getInventory().getSelectedSlot();
        if(slot<0||slot>=overlay.length)return;
        p.connection.send(new ClientboundSetPlayerInventoryPacket(slot,
            overlay[slot]!=null?overlay[slot]:p.getInventory().getItem(slot)));
    }

    void update(ServerPlayer p,boolean active,Room room){
        if(owner!=p)hands.changes(null,null);
        var current=active?SupplyRuntime.active(p):null;
        boolean changed=current!=storage||current!=null&&(owner!=p||storageRevision!=current.bags.revision(p.getUUID()));
        boolean initial=current!=storage||owner!=p;
        refreshStorage=changed&&!initial;
        if(changed){
            storage=current;storageRevision=current==null?-1:current.bags.revision(p.getUUID());
            if(initial){owner=null;offhand=null;item="";}
        }
        updateOverlay(p,active,room);
        if(changed){
            InventoryLock.sync(p,active&&current==null);
            if(current!=null)storageDelta(p,initial);else p.inventoryMenu.sendAllDataToRemote();
        }
        // Selection can change without a new belt revision or target.
        int mask=hands.changes(selected(),offhand);
        if(mask==0)return;
        var packet=equipment(mask);
        for(var viewer:PlayerLookup.tracking(p))viewer.connection.send(packet);
    }

    private int maskedSlot=-1;
    private boolean settlement;
    private RetainedPool.Bag shownBag;
    private int bagRevision;
    private int spentTools;
    private SearchRound.Role shownRole;
    private int shownGold,shownArrows;
    private List<RoleShop.Good> shownGoods=List.of();
    boolean currentGoods(List<RoleShop.Good> goods){return shownGoods.equals(goods);}
    private AreaTools.Tool shownArea;
    private static final Identifier AREA_SPEED=Identifier.parse("smallgame:area_speed");
    private void updateOverlay(ServerPlayer p,boolean active,Room room){
        boolean hovering=room!=null&&room.opening!=null&&room.opening.hovering();
        boolean watching=room!=null && ((room.opening!=null&&!hovering)||room.spectators.containsKey(p.getUUID()));
        boolean match=!watching && room!=null && room.game!=null && !room.building;
        String next=match?room.game.hotbarTarget():"";
        CaptureTools.Item reward=null;
        if(active&&match&&room.game.targets!=null){
            var targets=room.game.targets;
            int index=targets.seats.indexOf(p.getUUID());
            if(index>=0)reward=targets.tools.held[index];
        }
        boolean fresh=owner!=p;
        var nextBelt=active&&match?room.belt(p.getUUID()):null;
        var area=active&&match&&room.game.territory!=null&&room.game.alive(p.getUUID())?room.game.territory.tools:null;
        var rewardArea=area==null?null:area.held.get(p.getUUID());
        var speed=p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        var search=active&&match&&!room.game.done()?room.game.search:null;
        int index=search==null?-1:search.index(p.getUUID());
        var seat=index<0?null:search.round.seats[index];
        var role=seat==null?null:seat.role;
        boolean boosted=area!=null&&area.fast(p.getUUID())||seat!=null&&seat.boostUntil>search.round.tick;
        MatchItems.modifier(speed,AREA_SPEED,!boosted?0:role==SearchRound.Role.SEEK?.2:.3);
        int spent=seat==null?0:(seat.sprint?1:0)|(seat.detected?2:0)|(seat.silenced?4:0)|(seat.smoked?8:0);
        boolean hidden=role==SearchRound.Role.HIDE;
        int maskSlot=hidden&&!Wire.enhanced(p)?p.getInventory().getSelectedSlot():-1;
        var bag=active&&match&&room.game.retained!=null&&MatchItems.present(room,p.getUUID())?room.game.retained.bags.get(p.getUUID()):null;
        boolean sameBelt=spent==spentTools&&bag==shownBag&&(bag==null||bag.revision==bagRevision)&&maskSlot==maskedSlot&&role==shownRole&&shownArea==rewardArea&&reward==shownReward && nextBelt==belt && (belt==null || belt.revision()==revision);
        String kind=active&&match?room.item(p.getUUID()):"";
        int gold=0,arrows=0;
        List<RoleShop.Good> goods=List.of();
        net.minecraft.core.BlockPos destination=null;
        if(match&&room.game.roles!=null&&!watching){
            var roles=room.game.roles;
            if(roles.alive(p.getUUID())){gold=roles.gold(p.getUUID());arrows=roles.arrows(p.getUUID());goods=roles.bag(p.getUUID());}
            kind=roles.sword(p.getUUID())?"blade":roles.bow(p.getUUID())?"bow":"civilian";
            if(room.roleRuntime!=null&&roles.tracking(p.getUUID()))destination=room.roleRuntime.pursuitTarget(p);
        }
        if(match&&room.game.ownership()!=null&&room.game.ownership().holds(p.getUUID()))kind=room.game.ownership().item();
        boolean waiting=active&&room!=null&&!match&&!watching&&!room.building;
        boolean ending=active&&watching&&room.observerBar(p.getUUID());
        boolean marked=waiting&&room.ready.contains(p.getUUID());
        if(!refreshStorage&&!fresh && settlement==ending && waiting==preparing && ready==marked && sameBelt && active==locked && match==playing && watching==spectating && next.equals(target) && kind.equals(item)
            && currentGoods(goods) && gold==shownGold && arrows==shownArrows && Objects.equals(destination,pursuitTarget))return;
        shownGold=gold;shownArrows=arrows;shownGoods=goods;
        pursuitTarget=destination;
        boolean changeVisibility=(hidden||ending)!=(shownRole==SearchRound.Role.HIDE||settlement)||fresh&&(hidden||ending);
        spentTools=spent;
        shownBag=bag;bagRevision=bag==null?0:bag.revision;
        settlement=ending;
        maskedSlot=maskSlot;
        shownRole=role;shownArea=rewardArea;shownReward=reward;preparing=waiting;ready=marked;
        spectating=watching;
        if(fresh || locked!=active)InventoryLock.sync(p,active&&storage==null);
        belt=nextBelt;revision=belt==null?0:belt.revision();
        owner=p;locked=active;playing=match;target=next;
        if(changeVisibility){
            var flags=EntityFlags.smallgameFlags();
            p.connection.send(new ClientboundSetEntityDataPacket(p.getId(),
                List.of(DataValue.create(flags,p.getEntityData().get(flags)))));
        }
        if(!kind.equals(item)||fresh&&!kind.isEmpty()){
            item=kind;
            boolean feather=kind.equals("double_jump_feather");
            boolean marker=kind.startsWith("minecraft:");
            offhand=kind.isEmpty()||match&&room.game.roles!=null?null:new ItemStack(marker?BuiltInRegistries.ITEM.getValue(Identifier.parse(kind)):feather?Items.FEATHER:Items.SNOWBALL);
            if(!kind.isEmpty()&&room.game!=null&&room.game.pickups!=null){
                offhand=new ItemStack(FieldPickups.icon(kind));
                offhand.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+FieldPickups.label(kind)+" · 交换副手键使用"));
            }else if(offhand!=null)offhand.set(DataComponents.CUSTOM_NAME,Component.literal(
                marker?"§c持有标记 · 左键点人传出":feather?"§b二段跳羽毛 · 空中选第 1–8 格右键":"§b击退雪球 · 选第 1–8 格右键"));
            p.connection.send(new ClientboundSetPlayerInventoryPacket(40,offhand==null?p.getInventory().getItem(40):offhand));
        }
        if(storage!=null)offhand=storage.show(p.getUUID(),36);
        ItemStack compass=new ItemStack(Items.COMPASS);
        compass.set(DataComponents.CUSTOM_NAME,Component.literal("§b控制面板 §7· 右键打开"));
        ItemStack preview=next.isEmpty()?null:new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(next)));
        for(int slot=0;slot<9;slot++){
            ItemStack before=overlay[slot];
            ItemStack after=ending?(slot==0?compass:ItemStack.EMPTY):!active||watching?null:slot==((match||hovering)?8:0)?compass:preview;
            if(active&&match&&!watching&&room.game.territory!=null&&slot==0){
                after=new ItemStack(Items.WOODEN_HOE);
                after.set(DataComponents.CUSTOM_NAME,Component.literal("§b木锄 · 右键涂色"));
            }
            if(active&&match&&!watching&&room.game.landing!=null&&slot<4){
                after=new ItemStack(Items.ARROW);
                after.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+("北东南西".charAt(slot))+"侧跳台 · 右键换边"));
            }
            if(role!=null&&slot<8){
                after=ItemStack.EMPTY;
                String label=switch(role){
                    case HIDE -> switch(slot){case 1->"诱饵";case 2->"加速";case 3->"响铃";default->"";};
                    case SEEK -> slot==1?"罗盘":slot==2?"末段探测":"";
                    default -> "";
                };
                if(search.round.scored&&role==SearchRound.Role.SEEK&&slot==0){
                    after=new ItemStack(Items.GOLDEN_SWORD);
                    after.set(DataComponents.CUSTOM_NAME,Component.literal("§6捕捉 · 3 格左键 · +5 / −2"));
                }
                if(search.round.extra){
                    if(role==SearchRound.Role.SEEK){
                        if(slot==3&&!seat.sprint)label="冲刺 ×1";
                        if(slot==4&&!seat.detected)label="定向探测 ×1";
                    }else if(role==SearchRound.Role.HIDE){
                        if(slot==4&&!seat.silenced)label="消音铃 ×1";
                        if(slot==5&&!seat.smoked)label="烟雾弹 ×1";
                    }
                }
                if(!label.isEmpty()){
                    after=new ItemStack(slot==1?Items.COMPASS:slot==2?Items.FEATHER:
                        slot==3&&role==SearchRound.Role.SEEK?Items.SUGAR:
                        slot==4?(hidden?Items.AMETHYST_SHARD:Items.SPYGLASS):slot==5?Items.GUNPOWDER:Items.BELL);
                    after.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+label+" · 右键使用"));
                }
            }
            if(shownArea!=null&&slot==1){
                after=new ItemStack(switch(shownArea){
                    case BRUSH->Items.BRUSH;
                    case BUCKET->Items.BUCKET;
                    case SPEED->Items.SUGAR;
                    case SHIELD->Items.SHIELD;
                    case ERASE->Items.SPONGE;
                    case RAINBOW->Items.GLOW_INK_SAC;
                    case GIFT->Items.CHEST;
                    case STAR->Items.NETHER_STAR;
                    case SHOT->Items.SNOWBALL;
                    case DASH->Items.FEATHER;
                });
                after.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+shownArea.label+" · 右键使用"));
            }
            if(reward!=null&&slot==7){
                after=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(reward.icon)));
                after.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+reward.label+" · 右键使用"));
            }
            if((waiting||ending)&&(slot==4||slot==8)){
                after=new ItemStack(slot==8?Items.BARRIER:ending?Items.REPEATER:marked?Items.ORANGE_DYE:Items.LIME_DYE);
                after.set(DataComponents.CUSTOM_NAME,Component.literal(slot==8?"§c退出游戏":ending?"§e切换旁观视角 §7· 右键":marked?"§6取消准备":"§a准备"));
            }
            if(belt!=null&&slot<8){
                int count=belt.count(slot);
                after=slot==belt.spec.toolSlot()-1?tool(room.game.cover().segmented(),room.game.cover().hasIce()):count>0?new ItemStack(Items.SNOWBALL,count):null;
            }
            if(bag!=null&&slot<8){
                var k=bag.slots[slot];
                after=k==null?ItemStack.EMPTY:new ItemStack(k.icon());
                if(k!=null)after.set(DataComponents.CUSTOM_NAME,Component.literal("§b"+k.label+" · 右键使用"));
            }
            if(match&&room.game.roles!=null&&!watching&&slot<8){
                after=ItemStack.EMPTY;
                int shopIndex=switch(slot){case 2->0;case 3->1;case 5->2;default->-1;};
                if(shopIndex>=0&&shopIndex<goods.size()){
                    var good=goods.get(shopIndex);
                    after=RoleMarket.icon(good,good==RoleShop.Good.CHARM?"自动生效":"右键使用");
                }
                if(slot==4&&gold>0){
                    after=new ItemStack(Items.GOLD_INGOT,Math.min(64,gold));
                    after.set(DataComponents.CUSTOM_NAME,Component.literal("§6金锭 · 余额 "+gold));
                }
                if(slot==7&&destination!=null){
                    after=new ItemStack(Items.COMPASS);
                    after.set(DataComponents.CUSTOM_NAME,Component.literal("§c追踪指南针 · 最近目标"));
                    after.set(DataComponents.LODESTONE_TRACKER,new net.minecraft.world.item.component.LodestoneTracker(
                        Optional.of(net.minecraft.core.GlobalPos.of(p.level().dimension(),destination)),false));
                    after.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,false);
                }
                if(slot==0&&kind.equals("blade"))after=new ItemStack(Items.IRON_SWORD);
                if(kind.equals("bow")&&slot==0)after=new ItemStack(Items.BOW);
                if(kind.equals("bow")&&slot==1){
                    after=arrows==0?ItemStack.EMPTY:new ItemStack(Items.ARROW,Math.min(64,arrows));
                    if(arrows>64)after.set(DataComponents.CUSTOM_NAME,Component.literal("箭矢 · 共 "+arrows+" 支"));
                }
            }
            if(storage!=null&&!ending&&slot<8)after=storage.show(p.getUUID(),slot);
            // GUI-only models on enhanced clients. Vanilla has one model for both
            // hand and GUI, so mask only the selected item and keep it usable.
            if(hidden&&after!=null&&!after.isEmpty()){
                if(slot==maskedSlot)after.set(DataComponents.ITEM_MODEL,Identifier.withDefaultNamespace("air"));
                else if(maskedSlot<0)after.set(DataComponents.ITEM_MODEL,Identifier.parse("smallgame:tool_"+slot));
            }
            overlay[slot]=after;
            if(refreshStorage)continue;
            if(before==null && after==null)continue;
            if(!fresh && before!=null && after!=null && ItemStack.matches(before,after))continue;
            p.connection.send(new ClientboundSetPlayerInventoryPacket(slot,after==null?p.getInventory().getItem(slot):after));
        }
    }

    // Vanilla resends all slots after menu interaction, teleport and rejected inventory actions.
    public static Packet<?> project(ServerPlayer p,Packet<?> packet){
        if(packet instanceof ClientboundSetEntityDataPacket data&&data.id()!=p.getId()
                &&SmallGame.live!=null&&p.level().getServer().isSameThread()){
            var room=SmallGame.live.seats.get(p.getUUID());
            if(room!=null&&room.roleRuntime!=null&&room.roleRuntime.market!=null
                    &&p.level().getEntity(data.id()) instanceof ServerPlayer targetPlayer){
                int extra=room.roleRuntime.market.flags(p,targetPlayer);
                if(extra!=0){
                    var key=EntityFlags.smallgameFlags();
                    for(int i=0;i<data.packedItems().size();i++){
                        var entry=data.packedItems().get(i);
                        if(entry.id()!=key.id()||!(entry.value() instanceof Byte bits))continue;
                        var copy=new ArrayList<>(data.packedItems());
                        copy.set(i,DataValue.create(key,(byte)(bits|extra)));
                        return new ClientboundSetEntityDataPacket(data.id(),copy);
                    }
                }
            }
        }
        // Project invisibility only to the owner. Preserve crouching, sprinting and
        // all other flags, including changes sent after the initial transition.
        if(packet instanceof ClientboundSetEntityDataPacket data&&data.id()==p.getId()
                &&SmallGame.live!=null&&p.level().getServer().isSameThread()){
            var session=SmallGame.live.sessions.get(p.getUUID());
            if(session!=null&&session.bar.owner==p&&(session.bar.settlement||session.bar.shownRole==SearchRound.Role.HIDE)){
                var flags=EntityFlags.smallgameFlags();
                for(int i=0;i<data.packedItems().size();i++){
                    var value=data.packedItems().get(i);
                    if(value.id()!=flags.id()||!(value.value() instanceof Byte bits))continue;
                    var values=new ArrayList<>(data.packedItems());
                    values.set(i,DataValue.create(flags,(byte)(bits|0x20)));
                    return new ClientboundSetEntityDataPacket(p.getId(),values);
                }
            }
        }
        // Vanilla can also announce real equipment while a virtual hand is active.
        if(packet instanceof ClientboundSetEquipmentPacket gear){
            var platform=SmallGame.live;
            if(platform==null || !p.level().getServer().isSameThread() ||
                !(p.level().getEntity(gear.getEntity()) instanceof ServerPlayer subject) || subject==p)return packet;
            var session=platform.sessions.get(subject.getUUID());
            if(session==null || session.bar.owner!=subject || !session.bar.locked)return packet;
            var slots=gear.getSlots();
            List<Pair<EquipmentSlot,ItemStack>> corrected=null;
            for(int i=0;i<slots.size();i++){
                var entry=slots.get(i);
                ItemStack shown=switch(entry.getFirst()){
                    case MAINHAND -> session.bar.selected();
                    case OFFHAND -> session.bar.offhand;
                    default -> null;
                };
                if(shown==null || ItemStack.matches(shown,entry.getSecond()))continue;
                if(corrected==null)corrected=new ArrayList<>(slots);
                corrected.set(i,Pair.of(entry.getFirst(),shown.copy()));
            }
            return corrected==null?packet:new ClientboundSetEquipmentPacket(gear.getEntity(),corrected);
        }
        if(!(packet instanceof ClientboundContainerSetContentPacket || packet instanceof ClientboundContainerSetSlotPacket
                || packet instanceof ClientboundSetPlayerInventoryPacket))return packet;
        Platform platform=SmallGame.live;
        if(platform==null || !p.level().getServer().isSameThread())return packet;
        Platform.Session s=platform.sessions.get(p.getUUID());
        if(s==null || !s.bar.locked || s.bar.owner!=p)return packet;
        var storage=s.bar.storage;
        if(storage!=null&&storage==SupplyRuntime.active(p)){
            var id=p.getUUID();
            if(packet instanceof ClientboundContainerSetContentPacket full&&full.containerId()==0&&full.items().size()==46){
                var items=new ArrayList<>(full.items());
                for(int i=5;i<=45;i++)items.set(i,i==44?s.bar.overlay[8]:storage.show(id,SupplyRuntime.slot(i)));
                return new ClientboundContainerSetContentPacket(0,full.stateId(),items,storage.show(id,41));
            }
            if(packet instanceof ClientboundContainerSetSlotPacket one&&one.getContainerId()==0&&SupplyRuntime.slot(one.getSlot())>=0)
                return new ClientboundContainerSetSlotPacket(0,one.getStateId(),one.getSlot(),storage.show(id,SupplyRuntime.slot(one.getSlot())));
        }
        ItemStack[] slots=s.bar.overlay;
        ItemStack held=s.bar.offhand;
        if(packet instanceof ClientboundSetPlayerInventoryPacket one){
            int i=one.slot();
            if(i==40 && held!=null)return new ClientboundSetPlayerInventoryPacket(i,held);
            if(i>=0 && i<9 && slots[i]!=null)return new ClientboundSetPlayerInventoryPacket(i,slots[i]);
        }else if(packet instanceof ClientboundContainerSetContentPacket all){
            // ServerPlayer.initMenu sends the first snapshot before assigning containerMenu.
            int base=all.containerId()==s.bar.opening?all.items().size()-9:offset(p,all.containerId());
            if(base<0 || base+9>all.items().size())return packet;
            var copy=new ArrayList<>(all.items());
            if(all.containerId()==0 && copy.size()>45 && held!=null)copy.set(45,held);
            for(int i=0;i<9;i++)if(slots[i]!=null)copy.set(base+i,slots[i]);
            return new ClientboundContainerSetContentPacket(all.containerId(),all.stateId(),copy,all.carriedItem());
        }else if(packet instanceof ClientboundContainerSetSlotPacket one){
            if(one.getContainerId()==0 && one.getSlot()==45 && held!=null)
                return new ClientboundContainerSetSlotPacket(0,one.getStateId(),45,held);
            int base=offset(p,one.getContainerId()), i=one.getSlot()-base;
            if(base>=0 && i>=0 && i<9 && slots[i]!=null)
                return new ClientboundContainerSetSlotPacket(one.getContainerId(),one.getStateId(),one.getSlot(),slots[i]);
        }
        return packet;
    }
    private static int offset(ServerPlayer p,int container){
        if(container==0)return 36;
        if(p.containerMenu instanceof RoleMarket.Menu shop&&shop.containerId==container)return shop.slots.size()-9;
        if(p.containerMenu instanceof Vanilla.Menu m && m.containerId==container)return m.slots.size()-9;
        return -1;
    }
}
