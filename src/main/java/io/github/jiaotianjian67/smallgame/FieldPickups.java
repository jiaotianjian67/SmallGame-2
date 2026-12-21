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
    record Tier(int from,int cap,int interval){}
    record Spec(int first,int interval,int min,int max,List<String> items,int beam,List<Tier> tiers){
        Spec(int first,int interval,int min,int max,List<String> items){this(first,interval,min,max,items,0,List.of());}
    }
    static Spec parse(JsonObject o){
        keys(o,"first interval min max items beam tiers");
        int min=exact(o,"min",1,5);
        var items=new LinkedHashSet<String>();
        check(o.has("items")&&o.get("items").isJsonArray(),"pickups.items 需要道具数组");
        for(var raw:o.getAsJsonArray("items")){
            var name=text(raw,20,"pickups.items");
            check(Set.of("double_jump","impact","guard").contains(name)&&items.add(name),"未知或重复的场地道具");
        }
        check(!items.isEmpty(),"pickups.items 不能为空");
        var tiers=new ArrayList<Tier>();
        if(o.has("tiers")){
            check(o.get("tiers").isJsonArray()&&o.getAsJsonArray("tiers").size()>=1&&o.getAsJsonArray("tiers").size()<=8,"道具人数表须有 1–8 档");
            int last=0;
            for(var raw:o.getAsJsonArray("tiers")){
                check(raw.isJsonObject(),"道具人数档须为对象");
                var t=raw.getAsJsonObject();
                keys(t,"from cap interval");
                last=exact(t,"from",last+1,last==0?1:128);
                tiers.add(new Tier(last,exact(t,"cap",1,10),exact(t,"interval",100,2400)));
            }
        }
        return new Spec(exact(o,"first",20,2400),exact(o,"interval",100,2400),min,
            exact(o,"max",min,5),List.copyOf(items),o.has("beam")?exact(o,"beam",2,12):0,List.copyOf(tiers));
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
    final int cap,interval;
    private final int ring;
    private final Map<Pos,FlightDisplay> beams=new HashMap<>();
    private final List<Pos> candidates;
    private final Random random;
    private long next;
    FieldPickups(Spec spec,Board board,int players,long seed){
        this.spec=spec;
        Tier choice=new Tier(1,Math.clamp(1+(players+3)/4,spec.min,spec.max),spec.interval);
        for(var tier:spec.tiers)if(players>=tier.from)choice=tier;
        cap=choice.cap;interval=choice.interval;
        next=spec.first;
        ring=board.size()/3;
        candidates=List.copyOf(board.cells().keySet());
        random=new Random(seed^0x52a0b1);
    }
    String item(UUID id){return held.getOrDefault(id,"");}
    void detach(UUID id){
        beams.values().forEach(b->b.detach(id));
        visuals.values().forEach(b->b.detach(id));
    }
    void remove(UUID id){detach(id);held.remove(id);shields.remove(id);}
    void clear(){
        visuals.values().forEach(FlightDisplay::clear);
        beams.values().forEach(FlightDisplay::clear);beams.clear();
        visuals.clear();held.clear();shields.clear();drops.clear();
    }
    void use(UUID id,long now){
        if("guard".equals(held.remove(id)))shields.put(id,now+60);
    }
    double scale(UUID id,long now){return shields.getOrDefault(id,0L)>now?.2:1;}
    private double floor(Cover c,Pos p){
        if(c.collapse!=null&&c.collapse.outside(p))return Double.NaN;
        if(c.layers(p)==0||c.ice(p)>0)return Double.NaN;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            var q=new Pos(p.x()+i,0,p.z()+j);
            if(c.collapse!=null&&c.collapse.outside(q)||c.layers(q)==0||c.ice(q)>0||Math.abs(c.layers(q)-c.layers(p))>8)return Double.NaN;
        }
        return c.targetY(p)+((c.layers(p)-1)%8)/8.0;
    }
    private void hide(Pos p){
        var beam=beams.remove(p);
        if(beam!=null)beam.clear();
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
        next=elapsed+interval;
        int bound=c.collapse==null?0:c.collapse.warningRadius;
        for(int i=0;i<(bound==0?96:256)&&drops.size()<cap;i++){
            Pos p=bound==0?candidates.get(random.nextInt(candidates.size())):
                new Pos(random.nextInt(-bound,bound+1),0,random.nextInt(-bound,bound+1));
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
            var at=new Vec3(room.centerX()+p.x()+.5,160+e.getValue().floor+.65,room.shiftZ+p.z()+.5);
            if(spec.beam>0){
                var base=at.add(0,-.65,0);
                var beam=beams.get(p);
                if(beam==null)beams.put(p,new FlightDisplay(room,base,e.getValue().kind,spec.beam));
                else if(now%20==0)beam.move(room,base);
            }
            var display=visuals.get(p);
            if(display==null)visuals.put(p,new FlightDisplay(room,at,icon(e.getValue().kind)));
            else if(now%20==0)display.move(room,at);
        }
        return changed;
    }
}
