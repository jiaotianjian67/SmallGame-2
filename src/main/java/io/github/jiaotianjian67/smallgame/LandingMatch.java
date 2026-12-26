package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.LandingRound.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** 桥接房间局部坐标与池面坐标。每席每刻只采一个服务端样本。 */
final class LandingMatch {
    static final Set<String> FIELDS=Set.of("points","lives","remaining","attempt","side","rank","streak","sequence","progress");
    final List<UUID> seats;
    final LandingRound round;
    final int size,height,half,width,rows;
    final String seal;
    final List<String> seatSeals;
    private final Set<Pos> decks=new HashSet<>();
    final Set<UUID> splashes=new LinkedHashSet<>();
    final Set<UUID> resets=new LinkedHashSet<>();
    private final Map<UUID,Feet> previous=new HashMap<>();
    private final Map<UUID,LandingArena.Side> turns=new HashMap<>();
    private final Set<Integer> changed=new TreeSet<>();
    record Settings(int window,int lives,int limit,int penalty,boolean keepLifeOnBadLanding,boolean mixedLanding,int health,int damage,boolean capture){}
    static Settings settings(JsonObject m){
        keys(m,"window lives limit penalty keepLifeOnBadLanding mixedLanding health damage capture");
        var capture=m.get("capture");
        check(capture==null||capture.isJsonPrimitive()&&capture.getAsJsonPrimitive().isBoolean(),"capture 须为布尔");
        var mixed=m.get("mixedLanding");
        check(mixed==null||mixed.isJsonPrimitive()&&mixed.getAsJsonPrimitive().isBoolean(),"mixedLanding 须为布尔");
        var keep=m.get("keepLifeOnBadLanding");
        check(keep==null||keep.isJsonPrimitive()&&keep.getAsJsonPrimitive().isBoolean(),"keepLifeOnBadLanding 须为布尔");
        int lives=exact(m,"lives",0,16);
        check(m.has("health")==m.has("damage")&&(!m.has("health")||lives==0&&keep==null),
            "landing.health 与 damage 须同时设置，仅限计时且不与保命选项叠加");
        int health=m.has("health")?exact(m,"health",1,100):0;
        boolean enabled=capture!=null&&capture.getAsBoolean();
        if(enabled)check(lives==0&&health==0&&keep==null&&mixed!=null&&mixed.getAsBoolean()
            &&m.has("penalty")&&exact(m,"penalty",0,100)==0,"覆盖需要计时、中心取格、零扣分且无血量或保命字段");
        return new Settings(exact(m,"window",20,600),lives,lives==0?exact(m,"limit",20,72000):exact(m,"limit",0,0),
            m.has("penalty")?exact(m,"penalty",0,100):lives==0?1:0,keep!=null&&keep.getAsBoolean(),mixed!=null&&mixed.getAsBoolean(),health,health==0?0:exact(m,"damage",1,health),enabled);
    }
    static void validate(JsonObject arena){
        int n=exact(arena,"size",9,15);
        check(n%2==1,"池面边长须为奇数");
        var l=arena.getAsJsonObject("landing");
        keys(l,"height pool platform seal seatSeals");
        if(l.has("seatSeals")){
            var colors=l.getAsJsonArray("seatSeals");
            check(!colors.isEmpty()&&colors.size()<=32,"seatSeals 需 1–32 项");
            var seen=new HashSet<String>();
            for(var color:colors){
                String key=text(color,32,"seatSeals");
                check(!str(l,"pool").equals(key)&&arena.getAsJsonObject("palette").has(key)&&seen.add(key),
                    "seatSeals 需为色板内不重复的非池面材质");
            }
        }
        exact(l,"height",30,50);
        for(String k:List.of("pool","platform","seal"))
            check(arena.getAsJsonObject("palette").has(str(l,k)),"跳台材质缺失 "+k);
        check(!str(l,"pool").equals(str(l,"seal")),"封格须与池面不同");
    }
    LandingMatch(JsonObject arena,JsonObject rules,String mode,List<UUID> ids,Map<Pos,String> floor){
        seats=List.copyOf(ids);
        var spec=arena.getAsJsonObject("landing");
        size=arena.get("size").getAsInt();
        height=spec.get("height").getAsInt();
        half=size/2;
        width=Math.min(size,Math.max(3,(ids.size()+1)/2));
        rows=Math.max(2,Math.ceilDiv(ids.size(),width));
        seal="minecraft:"+str(spec,"seal");
        seatSeals=spec.has("seatSeals")?spec.getAsJsonArray("seatSeals").asList().stream()
            .map(e->"minecraft:"+e.getAsString()).toList():List.of();
        check(seatSeals.isEmpty()||seatSeals.size()>=ids.size(),"封格材质不足");
        for(var p:LandingArena.geometry(size,height,width,rows)){
            if(p.y()!=-1)decks.add(new Pos(p.x()-half,height,p.z()-half));
            floor.put(new Pos(p.x()-half,p.y()+1,p.z()-half),"minecraft:"+str(spec,p.y()==-1?"pool":"platform"));
        }
        var m=rules.getAsJsonArray("modes").asList().stream().map(x->x.getAsJsonObject())
            .filter(x->str(x,"id").equals(mode)).findFirst().orElseThrow();
        Settings s=settings(m.getAsJsonObject("landing"));
        round=new LandingRound(size,height,ids.size(),s.window,s.lives,s.limit,changed::addAll,s.penalty,s.keepLifeOnBadLanding,s.mixedLanding,s.health,s.damage,s.capture);
        resets.addAll(ids);
    }
    Player player(UUID id){return round.player(seats.indexOf(id));}
    Pos spawn(int i){
        int depth=half+1+i/width,offset=(i+(width-1)/2)%width-(width-1)/2;
        return switch(round.player(i).side){
            case N -> new Pos(offset,height,-depth);
            case E -> new Pos(depth,height,offset);
            case S -> new Pos(offset,height,depth);
            case W -> new Pos(-depth,height,offset);
        };
    }
    void turn(UUID id,int side){
        if(seats.contains(id)&&!player(id).air&&side>=0&&side<4&&player(id).side.ordinal()!=side)turns.putIfAbsent(id,LandingArena.Side.values()[side]);
    }
    void step(Game game,int tick,Map<UUID,Foot> feet,Effects effects){
        var inputs=new ArrayList<Input>();
        for(int i=0;i<seats.size();i++){
            UUID id=seats.get(i);
            Player p=round.player(i);
            if(!game.alive(id)){
                if(p.lives!=0)round.departed.set(i);
                continue;
            }
            var f=feet.get(id);
            if(f==null){previous.remove(id);continue;}
            if(Math.abs(f.x())>100||Math.abs(f.z())>100||Math.abs(f.y())>150){
                inputs.add(new Input(i,p.attempt,p.air?new Miss():new Jump()));
                continue;
            }
            Feet b=new Feet(f.x()+half,f.y()-1,f.z()+half);
            Feet a=previous.put(id,b);
            Action event=null;
            // A hop over the deck is still the same timed attempt. A real
            // departure wins over a queued direction command on the same tick.
            boolean overDeck=false;
            if(b.y()>=height-.01){
                for(int x=(int)Math.floor(f.x()-.299999);x<=Math.floor(f.x()+.299999);x++)
                    for(int z=(int)Math.floor(f.z()-.299999);z<=Math.floor(f.z()+.299999);z++)
                        if(decks.contains(new Pos(x,height,z)))overDeck=true;
            }
            if(p.air&&overDeck&&f.grounded()){
                p.air=false;
                p.jumps--;
            }else if(p.air){
                if(a==null||b.y()<-3&&a.y()<=0)event=new Miss();
                else event=new Sample(a,b,false);
            }else if(!overDeck)event=new Jump();
            else if(f.grounded()&&Math.abs(b.y()-height)<=.01&&turns.containsKey(id)){
                event=new Turn(turns.get(id));
                resets.add(id);
            }
            if(event!=null)inputs.add(new Input(i,p.attempt,event));
        }
        turns.clear();
        splashes.clear();
        var results=round.step(tick,inputs);
        for(int cell:changed)effects.block(new Pos(cell%size-half,0,cell/size-half),
            seatSeals.isEmpty()?seal:seatSeals.get(round.owners.get(cell)));
        changed.clear();
        for(int i:results.keySet()){
            var id=seats.get(i);
            if(results.get(i)==LandingRound.Reason.SUCCESS)splashes.add(id);
            previous.remove(id);
            if(round.player(i).lives!=0)resets.add(id);
        }
    }
    String value(String key,UUID id,int tick){
        Player p=player(id);
        return switch(key){
            case "points" -> ""+p.points;
            case "lives" -> p.lives<0?"不限":""+p.lives;
            case "remaining" -> ""+round.remaining();
            case "attempt" -> p.air?"空中":Math.max(0,(p.due-tick+19)/20)+" 秒";
            case "progress" -> "第"+p.attempt+"次 · 连中"+p.streak+" · "+(p.air?"空中":Math.max(0,(p.due-tick+19)/20)+"秒");
            case "sequence" -> ""+p.attempt;
            case "streak" -> ""+p.streak;
            case "side" -> List.of("北","东","南","西").get(p.side.ordinal());
            default -> throw new IllegalArgumentException(key);
        };
    }
}
