package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Relative match ticks. Never consult player positions while sampling a warning. */
final class Zones {
    SpecialEvents randomEvents;
    record Stage(int from,String label,int interval,int warning,int descent,int percent,List<String> patterns){}
    record Config(int height,int heightTenths,String material,String reason,List<Stage> stages,List<String> pool){}
    record Batch(long start,long due,int descent,Set<Pos> cells){
        boolean red(long tick){return tick>=due-descent;}
    }
    interface Sink {
        // Return false before publishing a batch if the projections cannot be reserved.
        boolean reserve(Batch batch);
        void frame(long tick,List<Batch> active,Set<Pos> landed);
        boolean shown(UUID id,long start);
        void clear();
    }
    static boolean goal(JsonObject rules){
        return rules.get("end").isJsonObject()&&str(rules.getAsJsonObject("end"),"type").equals("survivalGoal");
    }
    private static String label(JsonObject o,String key){
        String s=text(o.get(key),16,key);
        check(!s.contains("§"),key+" 只允许纯文本");
        return s;
    }
    static Config parse(JsonElement value){
        String path="rules.zones";
        try{
            check(value.isJsonObject(),"须为对象");
            var o=value.getAsJsonObject();
            keys(o,"height heightTenths material materials reason stages terrain");
            if(o.has("terrain"))check(Set.of("raise","collapse").contains(str(o,"terrain")),"terrain 应为 raise 或 collapse");
            int height=o.has("height")?exact(o,"height",3,12):8;
            int reach=o.has("heightTenths")?exact(o,"heightTenths",1,20):0;
            String material=o.has("material")?str(o,"material"):"sand";
            var pool=new ArrayList<String>();
            if(o.has("materials")){
                check(!o.has("material"),"material 与 materials 互斥");
                var used=new HashSet<String>();
                for(var raw:o.getAsJsonArray("materials")){
                    var row=raw.getAsJsonObject();
                    keys(row,"material weight");
                    String name=str(row,"material");
                    check(Set.of("anvil","pointed_dripstone","stone","sand","gravel").contains(name)&&used.add(name),"撞击材质未知或重复");
                    pool.addAll(Collections.nCopies(exact(row,"weight",1,100),name));
                }
                check(pool.size()==100,"材质权重之和须为 100");
            }
            check(Set.of("sand","stone","gravel").contains(material),"material 不受支持");
            String reason=label(o,"reason");
            check(o.has("stages")&&o.get("stages").isJsonArray(),"stages 缺少数组");
            var stages=new ArrayList<Stage>();
            var array=o.getAsJsonArray("stages");
            check(array.size()>=1&&array.size()<=8,"stages 需要 1–8 个阶段");
            int last=-1;
            for(var item:array){
                path="rules.zones.stages["+stages.size()+"]";
                check(item.isJsonObject(),"须为对象");
                var s=item.getAsJsonObject();
                keys(s,"from label intervalTicks warningTicks descentTicks percent patterns");
                int from=exact(s,"from",0,72000);
                check(last<0?from==0:from>last,"from 从 0 严格递增");
                last=from;
                int warning=exact(s,"warningTicks",12,100);
                int descent=s.has("descentTicks")?exact(s,"descentTicks",6,40):12;
                check(descent<warning,"descentTicks 必须小于 warningTicks");
                check(s.has("patterns")&&s.get("patterns").isJsonArray(),"patterns 缺少数组");
                var patterns=new LinkedHashSet<String>();
                for(var p:s.getAsJsonArray("patterns")){
                    String name=text(p,16,"patterns");
                    check(Set.of("scatter","line","sweep","cross","rectangle").contains(name)
                        &&patterns.add(name),"patterns 未知或重复图案");
                }
                check(!patterns.isEmpty(),"patterns 不能为空");
                stages.add(new Stage(from,label(s,"label"),exact(s,"intervalTicks",6,200),warning,
                    descent,exact(s,"percent",1,100),List.copyOf(patterns)));
            }
            return new Config(height,reach,material,reason,List.copyOf(stages),List.copyOf(pool));
        }catch(IllegalArgumentException e){throw new IllegalArgumentException(path+" "+e.getMessage(),e);}
    }

    final Config config;
    private final Board board;
    private final long materialSeed;
    String material(long due,Pos p){
        if(config.pool.isEmpty())return config.material;
        long key=materialSeed^(due*0x9e3779b97f4a7c15L)^(p.x()*0xbf58476d1ce4e5b9L)^(p.z()*0x94d049bb133111ebL);
        return config.pool.get(new SplittableRandom(key).nextInt(config.pool.size()));
    }
    private final Random random;
    private final List<Pos> floor=new ArrayList<>();
    private final Map<Pos,List<Pos>> exits=new HashMap<>();
    private final Map<Pos,Integer> visits=new HashMap<>();
    private final List<Batch> active=new ArrayList<>();
    private long next,previous=-100;
    private int stage,sweep;
    int skipped;
    Zones(Config config,Board board,long seed){
        this.config=config;this.board=board;materialSeed=seed;random=new Random(seed);
        for(Pos p:board.cells().keySet()){
            if(board.radius()>0&&Math.hypot(Math.max(0,Math.abs(p.x())-.5),Math.max(0,Math.abs(p.z())-.5))
                    >(board.innerMargin()>0?ArenaGeometry.playRadius(board):ArenaGeometry.limit(board)))continue;
            floor.add(p);
            var near=new ArrayList<Pos>();
            for(int d:new int[]{-1,1}){
                near.add(new Pos(p.x()+d,0,p.z()));
                near.add(new Pos(p.x(),0,p.z()+d));
            }
            near.removeIf(q->!board.cells().containsKey(q)||!ArenaGeometry.supported(board,q.x()+.5,q.z()+.5));
            exits.put(p,near);
        }
    }
    String terrain="";
    private final Set<Pos> changed=new HashSet<>();
    private Set<Pos> impacts=Set.of();
    int height(Pos p){return terrain.equals("raise")&&changed.contains(p)?1:0;}
    private boolean connectedWithout(Pos skip){
        if(floor.size()<=2)return false;
        var todo=new ArrayDeque<Pos>();
        var seen=new HashSet<Pos>();
        for(Pos p:floor)if(!p.equals(skip)&&ArenaGeometry.supported(board,p.x()+.5,p.z()+.5)){todo.add(p);break;}
        while(!todo.isEmpty()){
            var p=todo.removeFirst();
            if(!seen.add(p))continue;
            for(Pos q:exits.get(p))if(!q.equals(skip)&&exits.containsKey(q))todo.addLast(q);
        }
        for(Pos p:floor)if(!p.equals(skip)&&!seen.contains(p)&&exits.get(p).stream().noneMatch(seen::contains))return false;
        return !seen.isEmpty();
    }
    void applyTerrain(Map<UUID,Foot> feet,Effects effects){
        if(terrain.isEmpty()||effects==null)return;
        var reserved=new HashSet<Pos>();
        for(var b:active)for(Pos p:b.cells){
            reserved.add(p);
            reserved.addAll(exits.get(p));
        }
        int checks=0;
        boolean raise=terrain.equals("raise");
        for(Pos p:impacts){
            if(changed.contains(p)||reserved.contains(p)||!exits.containsKey(p))continue;
            if(++checks>16)break;
            if(feet.values().stream().anyMatch(f->f.maxX()>p.x()&&f.minX()<p.x()+1
                &&f.maxZ()>p.z()&&f.minZ()<p.z()+1))continue;
            if(!raise&&!connectedWithout(p))continue;
            if(!effects.terrain(p,raise))continue;
            changed.add(p);
            if(!raise){
                floor.remove(p);
                exits.remove(p);
                exits.values().forEach(list->list.remove(p));
            }
        }
        impacts=Set.of();
    }
    String phase(){return config.stages.get(stage).label;}
    private Set<Pos> sample(Stage s,int budget){
        var order=new ArrayList<>(floor);
        Collections.shuffle(order,random);
        order.sort(Comparator.comparingInt(p->visits.getOrDefault(p,0)));
        Pos origin=order.getFirst();
        String pattern=s.patterns.get(random.nextInt(s.patterns.size()));
        if(randomEvents!=null){
            if(randomEvents.is(SpecialEvents.Kind.CROSS))pattern="cross";
            if(randomEvents.is(SpecialEvents.Kind.SWEEP))pattern="sweep";
        }
        boolean rotate=random.nextBoolean();
        int stripe=sweep%board.size()-board.size()/2;
        if(pattern.equals("sweep"))sweep++;
        var cells=new LinkedHashSet<Pos>();
        for(var p:order){
            int dx=Math.abs(p.x()-origin.x()),dz=Math.abs(p.z()-origin.z());
            boolean include=switch(pattern){
                case "line" -> rotate?dx==0:dz==0;
                case "sweep" -> p.x()==stripe;
                case "cross" -> dx+dz==1;
                case "rectangle" -> p.x()>=origin.x()&&p.z()>=origin.z()&&dx<=1&&dz<=1;
                default -> true;
            };
            if(include)cells.add(p);
            if(cells.size()>=budget)break;
        }
        // Visit balancing can keep selecting the same trapped cluster forever.
        // Remove surrounded cells before validation so rejected waves cannot starve the clock.
        if(pattern.equals("scatter"))for(var it=cells.iterator();it.hasNext();){
            var p=it.next();
            if(exits.get(p).stream().allMatch(cells::contains))it.remove();
        }
        return Collections.unmodifiableSet(cells);
    }
    // One reaction window, then one cardinal step after the preceding impact.
    boolean safe(List<Batch> batches,long prior){
        var groups=new TreeMap<Long,Set<Pos>>();
        var starts=new HashMap<Long,Long>();
        for(var b:batches){
            groups.computeIfAbsent(b.due,k->new HashSet<>()).addAll(b.cells);
            starts.merge(b.due,b.start,Math::max);
        }
        for(var e:groups.entrySet()){
            long due=e.getKey();
            if(due-Math.max(prior,starts.get(due)+8)<8)return false;
            for(Pos p:e.getValue())if(exits.get(p).stream().allMatch(e.getValue()::contains))return false;
            prior=due;
        }
        return true;
    }
    private boolean schedule(long t,Stage s,Sink sink){
        // Dense static waves overlap at most twice. Keep terrain-editing waves on the original budget.
        int cap=terrain.isEmpty()&&s.percent>=25&&s.warning<=2*s.interval?Math.min(56,s.percent+8):32;
        int budget=Math.min(cap,2*cap-active.stream().mapToInt(b->b.cells.size()).sum());
        if(active.size()>=8||budget<=0||floor.isEmpty())return false;
        budget=Math.min(budget,(floor.size()*s.percent+99)/100);
        for(int attempt=0;attempt<8;attempt++){
            var cells=sample(s,budget);
            if(cells.isEmpty())continue;
            var b=new Batch(t,t+Math.max(16,s.warning),s.descent,cells);
            var plan=new ArrayList<>(active);
            plan.add(b);
            if(!safe(plan,previous))continue;
            if(!sink.reserve(b))return false;
            active.add(b);
            for(Pos p:cells)visits.merge(p,1,Integer::sum);
            return true;
        }
        return false;
    }
    static boolean exposed(double feetY,double topY,int tenths){
        return tenths==0||feetY<topY+tenths/10.0;
    }
    static Pos cell(double x,double z){
        return new Pos((int)Math.floor(x),0,(int)Math.floor(z));
    }
    Set<UUID> tick(long t,Map<UUID,Foot> feet,Sink sink,boolean allowNew){
        while(stage+1<config.stages.size()&&config.stages.get(stage+1).from<=t){
            stage++;next=t;
        }
        var landed=new LinkedHashMap<Pos,Long>();
        for(var it=active.iterator();it.hasNext();){
            var b=it.next();
            if(b.due>t)continue;
            for(Pos p:b.cells)landed.merge(p,b.start,Math::max);
            previous=Math.max(previous,b.due);
            it.remove();
        }
        if(allowNew&&t>=next){
            Stage s=config.stages.get(stage);
            next=t+Math.max(6,randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.RAIN)?s.interval*2/3:Math.max(8,s.interval));
            if(sink==null||!schedule(t,s,sink))skipped++;
        }
        if(sink==null)return Set.of();
        sink.frame(t,List.copyOf(active),landed.keySet());
        if(!terrain.isEmpty())impacts=landed.keySet();
        var hits=new HashSet<UUID>();
        if(!landed.isEmpty())feet.forEach((id,f)->{
            if(!ArenaGeometry.supported(board,f.x(),f.z())||!exposed(f.y(),1+height(cell(f.x(),f.z())),config.heightTenths))return;
            Long start=landed.get(cell(f.x(),f.z()));
            if(start!=null&&sink.shown(id,start))hits.add(id);
        });
        return hits;
    }
    void clear(){active.clear();}
}
