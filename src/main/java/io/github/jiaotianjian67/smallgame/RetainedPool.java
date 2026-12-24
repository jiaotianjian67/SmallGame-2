package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** One match, eight virtual slots. Pending grants never replace an occupied slot. */
final class RetainedPool {
    enum Kind {
        double_jump_feather("二段跳羽毛"),knockback_snowball("击退雪球"),speed_sugar("疾跑糖"),
        slow_fall_membrane("缓降膜"),shield("护盾"),wind_charge("末影珍珠"),freeze_snowball("冰冻雪球"),
        ghost_boots("幽灵之靴"),blast_charge("爆破弹"),repair_block("修复方块");
        final String label;
        Kind(String name){label=name;}
        Item icon(){return switch(this){
            case double_jump_feather->Items.FEATHER;
            case knockback_snowball->Items.SNOWBALL;
            case speed_sugar->Items.SUGAR;
            case slow_fall_membrane->Items.PHANTOM_MEMBRANE;
            case shield->Items.SHIELD;
            case wind_charge->Items.ENDER_PEARL;
            case freeze_snowball->Items.BLUE_ICE;
            case ghost_boots->Items.CHAINMAIL_BOOTS;
            case blast_charge->Items.FIRE_CHARGE;
            case repair_block->Items.BRICKS;
        };}
    }
    record Plan(int grant,int drop,int expiry,int cap,List<Kind> draws){}
    static Plan parse(JsonObject o){
        keys(o,"grantTicks dropTicks expireTicks maxDrops items");
        var draws=new ArrayList<Kind>();
        check(o.has("items")&&o.get("items").isJsonArray(),"缺少道具池");
        for(var row:o.getAsJsonArray("items")){
            var v=row.getAsJsonObject();
            keys(v,"id weight");
            var kind=Kind.valueOf(str(v,"id"));
            check(!draws.contains(kind),"道具重复");
            draws.addAll(Collections.nCopies(exact(v,"weight",1,100),kind));
        }
        check(!draws.isEmpty(),"道具池为空");
        return new Plan(exact(o,"grantTicks",100,72000),exact(o,"dropTicks",40,72000),
            exact(o,"expireTicks",20,1200),exact(o,"maxDrops",1,8),List.copyOf(draws));
    }
    static RetainedPool create(JsonObject rules,Room.Mode mode,long seed){
        if(mode!=null&&rules.has("modes"))for(var row:rules.getAsJsonArray("modes")){
            var m=row.getAsJsonObject();
            if(m.has("itemPool")&&str(m,"id").equals(mode.id()))
                return new RetainedPool(parse(m.getAsJsonObject("itemPool")),seed);
        }
        return null;
    }
    static final class Bag {
        final Kind[] slots=new Kind[8];
        final ArrayDeque<Kind> pending=new ArrayDeque<>();
        long used=-1,fast,slow,fall,guard,ghost,until;
        int revision;
        String notice="";
        boolean give(Kind k,boolean auto,long now){
            int slot=Arrays.asList(slots).indexOf(null);
            if(slot<0&&!auto)return false;
            if(slot<0)pending.add(k);else slots[slot]=k;
            notice=(slot<0?"暂存 · ":"获得 · ")+k.label;
            until=now+40;
            revision++;
            return true;
        }
        void spend(int slot,long now){
            var k=slots[slot];
            switch(k){
                case speed_sugar->fast=now+100;
                case slow_fall_membrane->fall=now+80;
                case shield->guard=now+100;
                case ghost_boots->ghost=now+80;
            }
            slots[slot]=pending.poll();
            used=now;
            revision++;
            notice="使用 · "+k.label+(slots[slot]==null?"":" · 补入 "+slots[slot].label);
            until=now+40;
        }
    }
    record Drop(Kind kind,long expires){}
    final Plan plan;
    final Random random;
    final Map<UUID,Bag> bags=new LinkedHashMap<>();
    final Map<Pos,Drop> drops=new LinkedHashMap<>();
    private final Map<Pos,FlightDisplay> displays=new HashMap<>();
    long last=-1;
    RetainedPool(Plan plan,long seed){this.plan=plan;random=new Random(seed);}
    Kind draw(){return plan.draws.get(random.nextInt(plan.draws.size()));}
    boolean ghost(UUID id,long now){var b=bags.get(id);return b!=null&&now<b.ghost;}
    boolean advance(Game game,long start,long now,Map<UUID,Foot> feet){
        if(now<=last||now<start)return false;
        last=now;
        long elapsed=now-start;
        boolean changed=false;
        drops.entrySet().removeIf(e->now>=e.getValue().expires||!game.solid(e.getKey()));
        var levels=new ArrayList<Integer>();
        for(var e:feet.entrySet()){
            var id=e.getKey();
            if(!game.alive(id))continue;
            var b=bags.computeIfAbsent(id,key->new Bag());
            if(elapsed>0&&elapsed%plan.grant==0)changed|=b.give(draw(),true,now);
            var f=e.getValue();
            var cell=game.support(f);
            if(cell!=null)levels.add(cell.y());
            for(var it=drops.entrySet().iterator();it.hasNext();){
                var entry=it.next();
                var p=entry.getKey();
                if(Math.abs(f.x()-p.x()-.5)<=.65&&Math.abs(f.z()-p.z()-.5)<=.65&&Math.abs(f.y()-p.y()-1)<=.8
                    &&b.give(entry.getValue().kind,false,now)){it.remove();changed=true;break;}
            }
        }
        if(elapsed>0&&elapsed%plan.drop==0&&drops.size()<plan.cap&&!levels.isEmpty()){
            int n=game.board().size();
            for(int i=0;i<96;i++){
                var p=new Pos(random.nextInt(n)-n/2,levels.get(random.nextInt(levels.size())),random.nextInt(n)-n/2);
                if(game.safeDrop(p)&&!drops.containsKey(p)){drops.put(p,new Drop(draw(),now+plan.expiry));break;}
            }
        }
        return changed;
    }
    boolean tick(Room r,long now,Map<UUID,Foot> feet){
        boolean changed=advance(r.game,r.start,now,feet);
        displays.entrySet().removeIf(e->{
            if(drops.containsKey(e.getKey()))return false;
            e.getValue().clear();return true;
        });
        drops.forEach((p,d)->{
            var at=new Vec3(r.centerX()+p.x()+.5,161.5+p.y(),r.shiftZ+p.z()+.5);
            var display=displays.get(p);
            if(display==null)displays.put(p,new FlightDisplay(r,at,d.kind.icon()));
            else if(now%20==0)display.move(r,at);
        });
        return changed;
    }
    void clear(){displays.values().forEach(FlightDisplay::clear);displays.clear();drops.clear();bags.clear();}
}
