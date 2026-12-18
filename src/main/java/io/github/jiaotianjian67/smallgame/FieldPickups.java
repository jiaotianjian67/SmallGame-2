package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** One bounded, room-local pool. Tokens never enter a player inventory. */
final class FieldPickups {
    record Spec(int first,int interval,int min,int max,List<String> items){}
    static Spec parse(JsonObject o){
        keys(o,"first interval min max items");
        int min=exact(o,"min",1,5);
        var items=new LinkedHashSet<String>();
        check(o.has("items")&&o.get("items").isJsonArray(),"pickups.items 需要道具数组");
        for(var raw:o.getAsJsonArray("items")){
            var name=text(raw,20,"pickups.items");
            check(Set.of("double_jump","impact","guard").contains(name)&&items.add(name),"未知或重复的场地道具");
        }
        check(!items.isEmpty(),"pickups.items 不能为空");
        return new Spec(exact(o,"first",20,2400),exact(o,"interval",100,2400),min,
            exact(o,"max",min,5),List.copyOf(items));
    }
    static FieldPickups create(JsonObject rules,Room.Mode mode,Board board,int players,long seed){
        if(mode==null||mode.loadout()==null)return null;
        for(var raw:rules.getAsJsonArray("modes")){
            var m=raw.getAsJsonObject();
            if(str(m,"id").equals(mode.id())&&m.has("pickups"))
                return new FieldPickups(parse(m.getAsJsonObject("pickups")),board,players,seed);
        }
        return null;
    }
    static Item icon(String kind){
        return switch(kind){
            case "double_jump" -> Items.FEATHER;
            case "guard" -> Items.SHIELD;
            default -> Items.SNOWBALL;
        };
    }
    static String label(String kind){
        return switch(kind){
            case "double_jump" -> "二段跳羽毛";
            case "guard" -> "抗击退盾";
            default -> "冲击雪球";
        };
    }
    record Drop(String kind,double floor){}
    final Map<Pos,Drop> drops=new LinkedHashMap<>();
    private final Map<UUID,String> held=new HashMap<>();
    private final Map<UUID,Long> shields=new HashMap<>();
    private final Map<Pos,FlightDisplay> visuals=new HashMap<>();
    private final Spec spec;
    private final int cap,ring;
    private final List<Pos> candidates;
    private final Random random;
    private long next;
    FieldPickups(Spec spec,Board board,int players,long seed){
        this.spec=spec;
        cap=Math.clamp(1+(players+3)/4,spec.min,spec.max);
        next=spec.first;
        ring=board.size()/3;
        candidates=List.copyOf(board.cells().keySet());
        random=new Random(seed^0x52a0b1);
    }
    String item(UUID id){return held.getOrDefault(id,"");}
    void remove(UUID id){held.remove(id);shields.remove(id);}
    void clear(){
        visuals.values().forEach(FlightDisplay::clear);
        visuals.clear();held.clear();shields.clear();drops.clear();
    }
    void use(UUID id,long now){
        if("guard".equals(held.remove(id)))shields.put(id,now+60);
    }
    double scale(UUID id,long now){return shields.getOrDefault(id,0L)>now?.2:1;}
    private double floor(Cover c,Pos p){
        if(c.layers(p)==0||c.ice(p)>0)return Double.NaN;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            var q=new Pos(p.x()+i,0,p.z()+j);
            if(c.layers(q)==0||c.ice(q)>0||Math.abs(c.layers(q)-c.layers(p))>8)return Double.NaN;
        }
        return c.targetY(p)+((c.layers(p)-1)%8)/8.0;
    }
    private void hide(Pos p){
        var display=visuals.remove(p);
        if(display!=null)display.clear();
    }
    void advance(Cover c,long elapsed){
        for(var it=drops.entrySet().iterator();it.hasNext();){
            var e=it.next();
            var p=e.getKey();
            double y=floor(c,p);
            if(!Double.isFinite(y)){hide(p);it.remove();}
            else if(y!=e.getValue().floor){hide(p);e.setValue(new Drop(e.getValue().kind,y));}
        }
        if(elapsed<next)return;
        next=elapsed+spec.interval;
        for(int i=0;i<96&&drops.size()<cap;i++){
            Pos p=candidates.get(random.nextInt(candidates.size()));
            if(Math.abs(Math.hypot(p.x(),p.z())-ring)<4)continue;
            if(drops.keySet().stream().anyMatch(q->Math.hypot(q.x()-p.x(),q.z()-p.z())<5))continue;
            double y=floor(c,p);
            if(Double.isFinite(y))drops.put(p,new Drop(spec.items.get(random.nextInt(spec.items.size())),y));
        }
    }
    boolean take(UUID id,Foot f){
        if(held.containsKey(id))return false;
        for(var it=drops.entrySet().iterator();it.hasNext();){
            var e=it.next();
            var p=e.getKey();
            if(Math.abs(f.x()-p.x()-.5)>.65||Math.abs(f.z()-p.z()-.5)>.65||Math.abs(f.y()-e.getValue().floor)>.8)continue;
            held.put(id,e.getValue().kind);
            hide(p);it.remove();return true;
        }
        return false;
    }
    boolean tick(Room room,long now,Map<UUID,Foot> feet){
        advance(room.game.cover(),now-room.start);
        boolean changed=false;
        for(var e:feet.entrySet())if(MatchItems.present(room,e.getKey()))changed|=take(e.getKey(),e.getValue());
        for(var e:drops.entrySet()){
            var p=e.getKey();
            var at=new Vec3(room.slot*512+p.x()+.5,160+e.getValue().floor+.65,p.z()+.5);
            var display=visuals.get(p);
            if(display==null)visuals.put(p,new FlightDisplay(room,at,icon(e.getValue().kind)));
            else if(now%20==0)display.move(room,at);
        }
        return changed;
    }
}
