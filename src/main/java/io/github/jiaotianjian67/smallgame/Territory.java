package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** 房间私有。一次命中只消耗一席的本刻输入额度。 */
final class Territory {
    SpecialEvents randomEvents;
    record Hit(UUID seat,Pos cell,double distance){}
    record Change(Pos cell,int before,int after){}
    final List<UUID> seats;
    final List<String> colors;
    final String base;
    final int teams,size,radius,duration,fade;
    final boolean steal,full,expansion;
    final Set<Pos> cells;
    final Map<Pos,Integer> owners=new HashMap<>();
    final Map<Pos,Integer> until=new HashMap<>();
    final NavigableMap<Integer,Set<Pos>> expiry=new TreeMap<>();
    final Map<UUID,Hit> inputs=new LinkedHashMap<>();
    private final Map<Pos,UUID> feedback=new HashMap<>();
    final Map<Pos,String> pending=new LinkedHashMap<>();
    final AreaTools tools;
    final int[] scores;
    final int[] contributions;
    final Set<UUID> gone=new HashSet<>();
    List<UUID> winners=List.of();
    boolean ended;
    int now;

    static int side(JsonObject spec,int n){
        int side=0;
        for(var raw:spec.getAsJsonArray("steps")){
            var step=raw.getAsJsonObject();
            if(step.get("from").getAsInt()<=n)side=step.get("size").getAsInt();
        }
        return side;
    }
    static void validate(JsonObject a,int max){
        var spec=a.getAsJsonObject("territory");
        keys(spec,"shape steps base colors");
        boolean circle=str(spec,"shape").equals("circle");
        check(circle||str(spec,"shape").equals("square"),"领地形状非法");
        var steps=spec.getAsJsonArray("steps");
        check(steps.size()>=1&&steps.size()<=16,"领地档位数量非法");
        int last=0,previous=0;
        for(var raw:steps){
            var step=raw.getAsJsonObject();
            keys(step,"from size");
            last=exact(step,"from",last+1,last==0?1:32);
            previous=exact(step,"size",Math.max(11,previous+2),circle?51:45);
            check(previous%2==1,"领地边长或直径必须为奇数");
        }
        var palette=a.getAsJsonObject("palette");
        var set=new HashSet<String>();
        set.add(str(spec,"base"));
        for(var raw:spec.getAsJsonArray("colors"))check(set.add(raw.getAsString()),"领地材质重复");
        check(set.size()>max&&set.size()<=33&&palette.keySet().containsAll(set),"缺少领地色板");
    }
    static void validateMode(JsonObject spec){
        keys(spec,"policy teams duration festival expandFromSpawn");
        if(spec.has("expandFromSpawn")){
            var value=spec.get("expandFromSpawn");
            check(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isBoolean(),"expandFromSpawn 必须为布尔值");
            if(value.getAsBoolean())check(str(spec,"policy").equals("neutral")&&exact(spec,"teams",0,0)==0,"扩张仅限中立个人模式");
        }
        if(spec.has("festival"))check(Set.of("party","winter").contains(str(spec,"festival"))&&str(spec,"policy").equals("steal"),"活动需争夺规则");
        check(Set.of("neutral","steal","fade").contains(str(spec,"policy")),"领地归属策略非法");
        exact(spec,"duration",20,72000);
        check(exact(spec,"teams",-1,4)!=1,"队伍数用0表示个人，-1自动");
    }
    Territory(JsonObject arena,JsonObject rules,String mode,List<UUID> players,Map<Pos,String> floor,long seed){
        var spec=arena.getAsJsonObject("territory");
        seats=List.copyOf(players);
        colors=spec.getAsJsonArray("colors").asList().stream().map(c->"minecraft:"+c.getAsString()).toList();
        check(seats.size()<=colors.size(),"席位超过色板数量");
        base="minecraft:"+str(spec,"base");
        size=side(spec,seats.size());
        radius=str(spec,"shape").equals("circle")?size/2:0;
        int h=size/2;
        for(int x=-h;x<=h;x++)for(int z=-h;z<=h;z++)
            if(radius==0||ArenaGeometry.tile(x,z,radius))floor.put(new Pos(x,0,z),base);
        cells=Set.copyOf(floor.keySet());
        var settings=rules.getAsJsonArray("modes").asList().stream().map(JsonElement::getAsJsonObject)
            .filter(m->str(m,"id").equals(mode)).findFirst().orElseThrow().getAsJsonObject("territory");
        teams=teamCount(settings.get("teams").getAsInt(),seats.size());
        duration=settings.get("duration").getAsInt();
        String policy=str(settings,"policy");
        steal=policy.equals("steal");
        fade=policy.equals("fade")?300:0;
        full=policy.equals("neutral");
        expansion=settings.has("expandFromSpawn")&&settings.get("expandFromSpawn").getAsBoolean();
        tools=settings.has("festival")?new AreaTools(this,str(settings,"festival").equals("winter"),seed):null;
        scores=new int[teams==0?seats.size():teams];
        contributions=new int[seats.size()];
    }
    List<Pos> starts(){
        List<Pos> list=new ArrayList<>();
        for(int i=0;i<seats.size();i++){
            double angle=2*Math.PI*i/seats.size(),x=Math.sin(angle),z=-Math.cos(angle);
            double r=(size/2-1)/(radius==0?Math.max(Math.abs(x),Math.abs(z)):1);
            var pos=new Pos((int)Math.round(r*x),0,(int)Math.round(r*z));
            check(cells.contains(pos)&&!list.contains(pos),"领地出生点冲突");
            list.add(pos);
        }
        return List.copyOf(list);
    }
    void seed(List<Pos> starts,Map<Pos,String> floor){
        check(owners.isEmpty()&&starts.size()==seats.size()&&new HashSet<>(starts).size()==seats.size()
            &&cells.containsAll(starts),"领地出生点不可用");
        for(int i=0;i<starts.size();i++){
            Pos cell=starts.get(i);
            owners.put(cell,i);
            floor.put(cell,colors.get(i));
            scores[i]=contributions[i]=1;
        }
    }
    private boolean adjacent(Pos p,int seat){
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
            if((x!=0||z!=0)&&owners.getOrDefault(new Pos(p.x()+x,p.y(),p.z()+z),-1)==seat)return true;
        return false;
    }
    static int teamCount(int configured,int n){
        return configured==-1?(n<=5?2:n<=8?3:4):Math.min(n,configured);
    }
    String share(UUID id){
        return String.format(Locale.ROOT,"%.1f%%",100.0*points(id)/cells.size());
    }
    int lead(UUID id){
        int best=0;
        for(UUID other:seats)if(!gone.contains(other)&&owner(other)!=owner(id))
            best=Math.max(best,points(other));
        return points(id)-best;
    }
    int owner(UUID id){int i=seats.indexOf(id);return teams==0?i:i%teams;}
    int points(UUID id){return scores[owner(id)];}
    Pos localHit(net.minecraft.core.BlockPos hit,int originX,int originZ){
        var p=new Pos(hit.getX()-originX,hit.getY()-160,hit.getZ()-originZ);
        return cells.contains(p)?p:null;
    }
    boolean offer(UUID id,Pos p,double distance){
        if(ended||tools!=null&&tools.queued.containsKey(id)||!seats.contains(id)||gone.contains(id)||!cells.contains(p)||distance<0||!Double.isFinite(distance))return false;
        return inputs.putIfAbsent(id,new Hit(id,p,distance))==null;
    }
    List<Change> step(int tick,Set<UUID> active,Effects effects){
        return step(tick,active,effects,Map.of());
    }
    List<Change> step(int tick,Set<UUID> active,Effects effects,Map<UUID,Foot> feet){
        if(ended||tick<=now)return List.of();
        now=tick;
        var touched=new LinkedHashSet<Pos>();
        while(!expiry.isEmpty()&&expiry.firstKey()<=tick){
            int due=expiry.firstKey();
            for(Pos cell:expiry.remove(due))if(until.getOrDefault(cell,0)==due)touched.add(cell);
        }
        for(UUID id:seats)if(!active.contains(id)&&gone.add(id)&&teams==0)
            owners.forEach((cell,who)->{if(who==owner(id))touched.add(cell);});
        var nearest=new HashMap<Pos,Hit>();
        var tied=new HashSet<Pos>();
        for(Hit hit:tools==null?inputs.values():tools.expand(tick,active,feet,touched)){
            if(!active.contains(hit.seat))continue;
            Pos cell=hit.cell;
            int prior=owners.getOrDefault(cell,-1);
            if(expansion&&(prior!=-1||!adjacent(cell,owner(hit.seat))))continue;
            if(prior!=-1&&tools!=null&&tools.protectedAt(cell)&&!touched.contains(cell))continue;
            if(prior!=-1&&(!steal||randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.FREEZE))&&!touched.contains(cell)&&prior!=owner(hit.seat))continue;
            Hit best=nearest.get(cell);
            if(best==null||hit.distance<best.distance){
                nearest.put(cell,hit);
                tied.remove(cell);
            }else if(hit.distance==best.distance&&owner(hit.seat)!=owner(best.seat))tied.add(cell);
        }
        var direct=Map.copyOf(inputs);
        inputs.clear();
        var expired=new HashSet<>(touched);
        touched.addAll(nearest.keySet());
        var changes=new ArrayList<Change>();
        for(Pos p:touched){
            int old=owners.getOrDefault(p,-1);
            Hit best=tied.contains(p)?null:nearest.get(p);
            int next=best!=null?owner(best.seat):expired.contains(p)?-1:old;
            if(expired.contains(p))until.remove(p);
            if(fade>0&&best!=null){
                until.put(p,tick+fade);
                expiry.computeIfAbsent(tick+fade,k->new HashSet<>()).add(p);
            }
            if(next==old)continue;
            if(tools!=null){
                tools.locks.remove(p);
                if(best!=null&&tools.shield.getOrDefault(best.seat,0)>tick)tools.locks.put(p,tick+100);
            }
            if(old>=0)scores[old]--;
            if(next>=0){
                scores[next]++;
                contributions[seats.indexOf(best.seat)]++;
                owners.put(p,next);
            }else owners.remove(p);
            feedback.remove(p);
            if(best!=null&&direct.containsKey(best.seat)&&direct.get(best.seat).cell.equals(p))feedback.put(p,best.seat);
            pending.put(p,next<0?base:colors.get(next));
            changes.add(new Change(p,old,next));
        }
        var it=pending.entrySet().iterator();
        for(int i=0;i<128&&it.hasNext();i++){
            var e=it.next();
            effects.block(e.getKey(),e.getValue());
            var seat=feedback.remove(e.getKey());
            if(seat!=null&&active.contains(seat))effects.till(seat,e.getKey());
            it.remove();
        }
        ended=tick>=duration||full&&owners.size()==cells.size()||active.size()<2;
        if(ended){
            if(tools!=null)tools.clear();
            int top=active.stream().mapToInt(this::points).max().orElse(-1);
            winners=seats.stream().filter(id->active.contains(id)&&points(id)==top).toList();
        }
        return changes;
    }
}
