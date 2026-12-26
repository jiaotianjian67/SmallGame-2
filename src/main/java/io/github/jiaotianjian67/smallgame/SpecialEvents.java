package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import static io.github.jiaotianjian67.smallgame.Social.require;

/** Settings travel with the host's room. Active effects never cross a round boundary. */
final class SpecialEvents {
    enum Kind {
        SPEED("疾跑"),SLOW("减速"),LIGHT("低重力"),JUMP("弹跳"),TRUCE("停战"),
        GOLD("全员淘金"),ARROW("侦探补箭"),LOCK("武器管制"),STEP("假脚步"),
        TRIPLE("三倍物资"),HEAL("回血"),BRIDGE("建筑礼包"),SAVE("坠落救援"),
        AMMO("补充雪球"),HARVEST("双倍采雪"),SNOW("击退雪球"),FAST("快塌陷"),DELAY("慢塌陷"),DOUBLE_JUMP("二段跳"),
        RAIN("暴雨"),SWEEP("横扫"),CROSS("十字"),
        LONG("传递长臂"),PASS("快速传递"),HIDE("隐藏计时"),
        PAUSE("暂停捕捉"),FREEZE("锁色"),DOUBLE("落点双分"),RETRY("落空保护"),
        EARLY("提前提示"),BLIND("无提示"),SHORT("猜题限时"),EXTRA("猜题延时"),
        RUSH("极速建造"),LEISURE("延长建造"),
        BUILD("建筑补给"),SAME("全员同物"),GRAVITY("柱体低重力"),
        HUNT_FAST("目标暴走"),HUNT_GOLD("黄金时间"),HUNT_BABY("幼年时间"),HUNT_DOUBLE("双倍积分"),
        HUNT_GATHER("集中补充"),HUNT_SPEED("全员加速"),HUNT_GIANT("巨型目标");
        final String label;
        Kind(String label){this.label=label;}
        boolean nativeEvent(){return ordinal()>=BUILD.ordinal();}
    }
    enum Rate {
        OFF("关闭",0),NORMAL("标准",1200),FUN("欢乐",700),CHAOS("混乱",400);
        final String label;final int period;
        Rate(String label,int period){this.label=label;this.period=period;}
    }
    static EnumSet<Kind> applicable(Api.Pack p){
        if(p.ruleHas("guess"))return EnumSet.of(Kind.EARLY,Kind.BLIND,Kind.SHORT,Kind.EXTRA);
        if(p.arenaHas("plots"))return EnumSet.of(Kind.RUSH,Kind.LEISURE);
        if(p.ruleHas("pursuit"))return EnumSet.of(Kind.GOLD,Kind.ARROW,Kind.LOCK,Kind.STEP);
        if(p.ruleHas("targets")){
            var out=EnumSet.of(Kind.SPEED,Kind.SLOW);
            for(var e:p.data().getAsJsonObject("rules").getAsJsonArray("modes")){
                var m=e.getAsJsonObject();
                if(m.has("targets")&&m.getAsJsonObject("targets").has("events"))
                    for(var raw:m.getAsJsonObject("targets").getAsJsonArray("events"))out.add(hunt(raw.getAsString()));
            }
            return out;
        }
        if(p.ruleHas("search"))return EnumSet.of(Kind.SPEED,Kind.SLOW,Kind.PAUSE);
        if(p.arenaHas("landing"))return EnumSet.of(Kind.DOUBLE,Kind.RETRY);
        var out=EnumSet.of(Kind.SPEED,Kind.SLOW,Kind.JUMP);
        if(p.arenaHas("pillars"))out.addAll(EnumSet.of(Kind.TRIPLE,Kind.BRIDGE,Kind.SAVE,Kind.HEAL,Kind.TRUCE,Kind.BUILD,Kind.SAME,Kind.GRAVITY));
        else {
            out.add(Kind.LIGHT);
            if(p.arenaHas("materialStages"))out.addAll(EnumSet.of(Kind.SNOW,Kind.TRUCE));
            if(p.arenaHas("maxLayers"))out.addAll(EnumSet.of(Kind.FAST,Kind.DELAY,Kind.DOUBLE_JUMP));
            if(p.ruleHas("zones"))out.addAll(EnumSet.of(Kind.RAIN,Kind.SWEEP,Kind.CROSS));
            if(p.arenaHas("innerMargin"))out.addAll(EnumSet.of(Kind.LONG,Kind.PASS,Kind.HIDE));
            if(p.arenaHas("territory"))out.add(Kind.FREEZE);
            if(p.arenaHas("cover"))out.addAll(EnumSet.of(Kind.AMMO,Kind.HARVEST));
        }
        return out;
    }
    static Kind hunt(String name){return Kind.valueOf("HUNT_"+name.toUpperCase(Locale.ROOT));}
    static final class Settings {
        Rate rate=Rate.OFF;
        final EnumSet<Kind> disabled=EnumSet.noneOf(Kind.class);
        void copy(Settings from){
            rate=from.rate;disabled.clear();disabled.addAll(from.disabled);
        }
        boolean allowed(Kind event){return !disabled.contains(event);}
        Kind pick(Set<Kind> pool,Random random){
            if(rate==Rate.OFF)return null;
            var choices=pool.stream().filter(k->!k.nativeEvent()&&allowed(k)).toList();
            return choices.isEmpty()?null:choices.get(random.nextInt(choices.size()));
        }
        void change(String op,Set<Kind> pool,boolean editable){
            require(editable,"仅房主能在准备阶段或派对局间修改");
            switch(op){
                case "reset"->{disabled.clear();rate=Rate.OFF;}
                case "all"->{disabled.clear();if(rate==Rate.OFF)rate=Rate.NORMAL;}
                case "none"->{disabled.addAll(EnumSet.allOf(Kind.class));rate=Rate.OFF;}
                case "normal","off","fun","chaos"->rate=Rate.valueOf(op.toUpperCase(Locale.ROOT));
                default->{
                    var event=pool.stream().filter(k->k.name().equalsIgnoreCase(op)).findFirst()
                        .orElseThrow(()->new IllegalArgumentException("本房无此事件"));
                    if(!disabled.remove(event))disabled.add(event);
                }
            }
        }
        private static MutableComponent button(String text,String op,int page){
            return Component.literal("["+text+"] ").withStyle(s->s.withClickEvent(new ClickEvent.RunCommand("/sg events "+op+" "+page)));
        }
        void menu(ServerPlayer p,String[] args,EnumSet<Kind> pool,boolean editable){
            String op=args.length<2?"page":args[1];
            int pages=Math.max(1,(pool.size()+7)/8);
            int page=args.length<3?1:Integer.parseInt(args[2]);
            require(page>0&&page<=pages&&args.length<=3,"事件页码无效");
            if(!op.equals("page"))change(op,pool,editable);
            var head=Component.literal("§b随机事件 "+page+"/"+pages+" §7· 新增事件 "+rate.label+" · 星号为原玩法事件");
            p.sendSystemMessage(head);
            var modes=Component.empty();
            for(var r:Rate.values())modes.append(button((rate==r?"§a":"§7")+r.label,r.name().toLowerCase(Locale.ROOT),page));
            p.sendSystemMessage(modes);
            p.sendSystemMessage(Component.empty().append(button("§a全开","all",page)).append(button("§c全关","none",page)).append(button("§e恢复默认","reset",page)));
            var entries=pool.stream().skip((page-1)*8L).limit(8).toList();
            for(int i=0;i<entries.size();i+=2){
                var row=Component.empty();
                for(int j=i;j<Math.min(i+2,entries.size());j++){
                    var k=entries.get(j);
                    row.append(button((allowed(k)?"§a开 ":"§7关 ")+(k.nativeEvent()?"*":"")+k.label,k.name().toLowerCase(Locale.ROOT),page));
                }
                p.sendSystemMessage(row);
            }
            var nav=Component.empty();
            if(page>1)nav.append(button("上一页","page",page-1));
            if(page<pages)nav.append(button("下一页","page",page+1));
            if(pages>1)p.sendSystemMessage(nav);
        }
    }
    static boolean editable(Room r,UUID id){
        return r!=null&&id.equals(r.leader())&&!r.series&&r.game==null&&r.contest==null&&!r.building&&!r.finished&&r.countdown==0;
    }
    String status(Api.Pack pack){
        var pool=applicable(pack);
        long count=pool.stream().filter(settings::allowed).filter(k->k.nativeEvent()||settings.rate!=Rate.OFF).count();
        return "事件 "+(count==0?"关闭":(settings.rate==Rate.OFF?"原版":settings.rate.label)+" "+count+"项");
    }
    static int pages(Set<Kind> pool){return 1+(pool.size()+3)/4;}
    static void option(List<Api.Button> buttons,String text,String op,int page,String icon){
        buttons.add(new Api.Button(text,"eventmenu "+op+" "+page,"minecraft:"+icon));
    }
    void panel(Api.Pack pack,int page,List<Api.Field> fields,List<Api.Button> buttons){
        var pool=applicable(pack);
        fields.add(new Api.Field("events","第 "+(page+1)+"/"+pages(pool)+" 页",status(pack),"minecraft:bell"));
        fields.add(new Api.Field("eventhelp","说明",page==0?"频率只影响新增事件，全关也关闭原有事件":"星号为原有事件，其余需开启频率","minecraft:paper"));
        if(page==0){
            var rate=settings.rate;
            var next=Rate.values()[(rate.ordinal()+1)%Rate.values().length];
            option(buttons,"频率 · "+rate.label,next.name().toLowerCase(Locale.ROOT),0,"clock");
            option(buttons,"全部开启","all",0,"lime_dye");
            option(buttons,"全部关闭","none",0,"gray_dye");
            option(buttons,"恢复默认","reset",0,"repeater");
        }else for(var k:pool.stream().skip((page-1)*4L).limit(4).toList()){
            boolean on=settings.allowed(k);
            option(buttons,(on?"开 ":"关 ")+(k.nativeEvent()?"*":"")+k.label,k.name().toLowerCase(Locale.ROOT),page,on?"lime_dye":"gray_dye");
        }
        option(buttons,page==0?"逐项设置":page+1==pages(pool)?"事件总览":"下一页","page",(page+1)%pages(pool),"arrow");
        buttons.add(new Api.Button("返回房间","room","minecraft:oak_door"));
    }
    final Settings settings=new Settings();
    private static final Identifier MOD=Identifier.parse("smallgame:random_event");
    private final Random random=new Random();
    private Kind pending,active;
    private long next,expires;
    private final Map<UUID,ServerPlayer> affected=new HashMap<>();
    boolean is(Kind k){return active==k;}
    void release(UUID id){
        var p=affected.remove(id);
        if(p!=null){
            MatchItems.modifier(p.getAttribute(Attributes.MOVEMENT_SPEED),MOD,0);
            MatchItems.modifier(p.getAttribute(Attributes.GRAVITY),MOD,0);
            MatchItems.modifier(p.getAttribute(Attributes.JUMP_STRENGTH),MOD,0);
        }
    }
    void clear(){
        for(var id:List.copyOf(affected.keySet()))release(id);
        active=pending=null;
    }
    void tick(Room r,long now){
        if(settings.rate==Rate.OFF)return;
        if(active!=null){
            if(now>=expires)clear();
            else if(!affected.isEmpty()&&now%5==0)for(var id:List.copyOf(affected.keySet()))if(!r.game.alive(id))release(id);
        }
        if(next==0)next=r.start+Math.min(500,settings.rate.period-100);
        if(now<next)return;
        if(pending==null){
            var choices=applicable(r.pack);
            if(!r.pvp())choices.remove(Kind.TRUCE);
            if(!r.hasLoadout()){choices.remove(Kind.AMMO);choices.remove(Kind.HARVEST);}
            if(r.game.landing!=null&&r.game.landing.round.capture)choices.remove(Kind.DOUBLE);
            if(r.game.territory!=null&&!r.game.territory.steal)choices.remove(Kind.FREEZE);
            pending=settings.pick(choices,random);
            next=now+(pending==null?settings.rate.period:60);
            if(pending!=null)announce(r,"§e3 秒后 · "+pending.label);
            return;
        }
        active=pending;pending=null;expires=now+160;next=now+settings.rate.period-60;
        announce(r,"§b随机事件 · "+active.label);
        for(var id:r.members.keySet()){
            var p=SmallGame.live.player(id);
            if(p==null||!MatchItems.present(r,id)||p.level()!=r.matchLevel)continue;
            switch(active){
                case SPEED,SLOW,LIGHT,JUMP->{
                    var attr=switch(active){
                        case LIGHT->Attributes.GRAVITY;case JUMP->Attributes.JUMP_STRENGTH;default->Attributes.MOVEMENT_SPEED;
                    };
                    double amount=switch(active){case LIGHT->-.35;case SLOW->-.2;default->.25;};
                    MatchItems.modifier(p.getAttribute(attr),MOD,amount);affected.put(id,p);
                }
                case GOLD->{r.game.roles.collect(id);SmallGame.live.display(p);}
                case ARROW->{if(r.game.roles.detectiveBow(id)){r.game.roles.bonusArrow(id);SmallGame.live.display(p);}}
                case STEP->p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.STONE_STEP),net.minecraft.sounds.SoundSource.PLAYERS,
                    p.getX()+random.nextInt(-3,4),p.getY(),p.getZ()+random.nextInt(-3,4),.8f,1,random.nextLong()));
                case HEAL->p.heal(6);
                case AMMO->{var belt=r.belt(id);if(belt!=null){belt.harvest();belt.harvest();SmallGame.live.display(p);}}
                case BRIDGE,SAVE->{
                    if(r.supplies!=null)r.supplies.issue(id,List.of(active==Kind.BRIDGE?new MatchStorage.Stack("oak_planks",16):new MatchStorage.Stack("rescue",1)),-2);
                }
                case SNOW,DOUBLE_JUMP->r.eventItem(p,active==Kind.SNOW?"knockback_snowball":"double_jump_feather",now);
                default->{}
            }
        }
    }
    static void link(ServerPlayer p){
        p.sendSystemMessage(Component.literal("§b[随机事件设置] §7/sg events").withStyle(s->s.withClickEvent(new ClickEvent.RunCommand("/sg events"))));
    }
    static void announce(Room r,String msg){
        for(var id:r.members.keySet()){
            var p=SmallGame.live.player(id);if(p!=null)Platform.tell(p,msg);
        }
    }
}
