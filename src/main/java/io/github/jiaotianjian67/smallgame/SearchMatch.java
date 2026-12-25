package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.*;

final class SearchMatch {
    static final Set<String> FIELDS=Set.of("role","status","clock","hidden","found","captureScore");
    final List<UUID> ids;
    final boolean freeLook,extendedShapes;
    final SearchRound round;
    final Map<Pos,Shape> decor;
    final List<Shape> pool;
    final EnclosedLayout town;
    Runnable input;
    String reveal="";
    static MapVote.Policy policy(Pack pack){
        var o=pack.data().getAsJsonObject("arena").getAsJsonObject("searchPool");
        keys(o,"pool voteTicks");
        return MapVote.Policy.full(str(o,"pool"),exact(o,"voteTicks",20,1200),List.of());
    }
    static boolean small(JsonObject o,int n){
        return o.has("compact")&&n<=exact(o.getAsJsonObject("compact"),"max",2,15);
    }
    static JsonObject smaller(JsonObject base,JsonObject o){
        var row=o.getAsJsonObject("compact");
        keys(row,"max size enclosure decor");
        var result=base.deepCopy();
        int size=exact(row,"size",9,base.get("size").getAsInt()-2);
        check(size%2==1,"紧凑布局需奇数边长");
        result.addProperty("size",size);
        result.add("enclosure",row.get("enclosure"));
        return result;
    }
    static void validate(JsonObject base,JsonObject spec,EnclosedLayout layout){
        keys(spec,"pool decor compact scoredCapture roleTools extendedShapes freeLook");
        parse(spec,layout,false);
        if(spec.has("compact")){
            int cap=exact(spec.getAsJsonObject("compact"),"max",2,15);
            parse(spec,Schema.enclosure(smaller(base,spec),cap,layout.expanded),true);
        }
    }
    record Plan(List<Shape> pool,Map<Pos,Shape> blocks){}
    static Plan parse(JsonObject o,EnclosedLayout layout,boolean compact){
        var pool=new ArrayList<Shape>();
        var blocks=new LinkedHashMap<Pos,Shape>();
        var domain=layout==null?Set.<Pos>of():new HashSet<>(layout.blocks);
        for(var item:o.getAsJsonArray("pool")){
            var m=item.getAsJsonObject();
            keys(m,"block facing");
            Shape s=new Shape(str(m,"block"),m.has("facing")?str(m,"facing"):"");
            check(!EXTRA.contains(s.block())||o.has("extendedShapes")&&o.get("extendedShapes").getAsBoolean(),"扩展外观需启用 extendedShapes");
            check(!pool.contains(s)&&pool.size()<64,"重复外观或超过64种");
            pool.add(s);
        }
        check(!pool.isEmpty(),"缺少外观");
        if(layout==null)return new Plan(List.copyOf(pool),Map.of());
        var decor=(compact?o.getAsJsonObject("compact"):o).getAsJsonArray("decor");
        check(decor.size()<=(layout.expanded?192:64),"装饰数量超限");
        int edge=layout.edge;
        for(var entry:decor){
            var b=entry.getAsJsonObject();
            keys(b,"x y z index");
            Pos p=new Pos(exact(b,"x",-edge,edge),exact(b,"y",1,6),exact(b,"z",-edge,edge));
            Shape shape=pool.get(exact(b,"index",0,pool.size()-1));
            check(domain.contains(p)&&blocks.putIfAbsent(p,shape)==null,"装饰须位于不同的已有障碍格");
            if(shape.block().equals("chest"))for(int d:List.of(-1,1)){
                for(Pos q:List.of(new Pos(p.x()+d,p.y(),p.z()),new Pos(p.x(),p.y(),p.z()+d)))
                    check(!blocks.containsKey(q)||!blocks.get(q).block().equals("chest"),"禁止相邻箱子");
            }
        }
        return new Plan(List.copyOf(pool),Collections.unmodifiableMap(blocks));
    }
    SearchMatch(JsonObject rules,String mode,List<UUID> players,long seed,EnclosedLayout layout){
        ids=List.copyOf(players);
        town=layout;
        var spec=rules.getAsJsonObject("search");
        extendedShapes=spec.has("extendedShapes")&&spec.get("extendedShapes").getAsBoolean();
        freeLook=spec.has("freeLook")&&spec.get("freeLook").getAsBoolean();
        var plan=parse(spec,layout,layout!=null&&small(spec,players.size()));
        decor=layout==null?Map.of():plan.blocks;
        pool=plan.pool;
        var row=rules.getAsJsonArray("modes").asList().stream().map(JsonElement::getAsJsonObject)
            .filter(m->str(m,"id").equals(mode)).findFirst().orElseThrow();
        round=new SearchRound(ids.size(),str(row,"caught").equals("convert"),seed,plan.pool,
            spec.has("scoredCapture")&&spec.get("scoredCapture").getAsBoolean(),
            spec.has("roleTools")&&spec.get("roleTools").getAsBoolean());
    }
    int index(UUID id){return ids.indexOf(id);}
    String value(String key,UUID id){
        Seat s=round.seats[index(id)];
        return switch(key){
            case "role" -> switch(s.role){
                case WAIT -> "等待放行";
                case SEEK -> "寻找";
                case HIDE -> "躲藏";
                default -> "观战";
            };
            case "status" -> s.role==Role.SEEK?"能量 "+s.energy+" · "+Math.max(0,s.nextCheck-round.tick)+" 刻":
                s.shape==null?"—":"生命 "+(int)Math.ceil(s.health)+"/20 · "+s.shape.block()+(s.fixed==null?"":" · 固定");
            case "clock" -> (round.tick<SearchRound.RELEASE?"躲藏 ":"寻找 ")+((round.tick<SearchRound.RELEASE?SearchRound.RELEASE:5500)-round.tick+19)/20+" 秒";
            case "hidden" -> ""+Arrays.stream(round.seats).filter(p->p.role==Role.HIDE).count();
            case "found" -> ""+s.found;
            case "captureScore" -> ""+s.points;
            default -> throw new IllegalArgumentException(key);
        };
    }
}
