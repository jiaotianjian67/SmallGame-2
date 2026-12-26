package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonObject;
import static io.github.jiaotianjian67.smallgame.Schema.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** One capture session. Seat ids remain stable through disconnects and quits. */
final class TargetMatch {
    SpecialEvents randomEvents;
    record Status(String kind,int ticks,int damage,int slowPercent){
        static Status read(JsonObject cfg,String effect){
            keys(cfg,"kind ticks damage slowPercent");
            String kind=str(cfg,"kind");
            check(kind.equals("freeze")&&effect.equals("slow")||kind.equals("fire")&&effect.equals("blast"),"自身状态与效果不匹配");
            return new Status(kind,exact(cfg,"ticks",1,200),exact(cfg,"damage",0,20),exact(cfg,"slowPercent",0,80));
        }
    }
    record Template(String name,int weight,int life,int hits,int points,boolean baby,int speed,boolean rare,boolean perHit,int scale,String effect,String tag,boolean agile,int armorColor,String feedback,boolean luckyBoth,Status selfStatus){
        Template(String name,int weight,int life,int hits,int points,boolean baby,int speed,boolean rare,boolean perHit,int scale,String effect,String tag,boolean agile,int armorColor){
            this(name,weight,life,hits,points,baby,speed,rare,perHit,scale,effect,tag,agile,armorColor,"",false,null);
        }
        Template(String name,int weight,int life,int hits,int points,boolean baby,int speed,boolean rare,boolean perHit,int scale,String effect,String tag){
            this(name,weight,life,hits,points,baby,speed,rare,perHit,scale,effect,tag,false,-1);
        }
    }
    record Settings(int perSeat,int interval,int cooldown,int duration,List<Template> templates,String grouping,int rushTicks,int rushInterval,int eventInterval,int eventTicks,List<String> events,int reachTenths,int pickPercent,boolean wander,boolean terrainWalk){}
    static Settings parse(JsonObject rules){
        return parse(rules,rules.getAsJsonObject("targets"));
    }
    static JsonObject spec(JsonObject rules,String mode){
        if(mode!=null && rules.has("modes"))for(var item:rules.getAsJsonArray("modes")){
            var entry=item.getAsJsonObject();
            if(mode.equals(str(entry,"id")) && entry.has("targets"))return entry.getAsJsonObject("targets");
        }
        return rules.getAsJsonObject("targets");
    }
    private static boolean flag(JsonObject obj,String key){
        if(!obj.has(key))return false;
        check(obj.getAsJsonPrimitive(key).isBoolean(),"目标参数须为布尔值");
        return obj.get(key).getAsBoolean();
    }
    static Settings parse(JsonObject rules,JsonObject spec){
        keys(spec,"entity perSeat interval cooldown templates grouping rushTicks rushInterval eventInterval eventTicks events reachTenths pickPercent wander terrainWalk");
        check(!flag(spec,"terrainWalk")||flag(spec,"wander"),"地形移动需启用 wander");
        check(str(spec,"entity").equals("minecraft:wolf"),"仅支持受控狼");
        var end=rules.getAsJsonObject("end");
        check(str(end,"type").equals("survival"),"捕捉需设置比赛时限");
        int duration=exact(end,"timeout",1,1800);
        String group=spec.has("grouping")?str(spec,"grouping"):"individual";
        check(Set.of("individual","pairs","solo").contains(group),"计分分组无效");
        int rush=spec.has("rushTicks")?exact(spec,"rushTicks",1,duration):0;
        check((rush>0)==spec.has("rushInterval"),"末段时长与间隔须同时设置");
        var list=new ArrayList<Template>();
        for(var element:spec.getAsJsonArray("templates")){
            var obj=element.getAsJsonObject();
            keys(obj,"name weight life hits points baby speedPercent rare perHit scalePercent effect tag agile armorColor key feedback luckyBoth selfStatus");
            String name=text(obj.get("name"),32,"name");
            check(!name.contains("§") && obj.getAsJsonPrimitive("baby").isBoolean(),"目标名称或幼年选项无效");
            String effect=obj.has("effect")?str(obj,"effect"):"none";
            String tag=obj.has("tag")?str(obj,"tag"):"normal";
            check(Set.of("none","double","lucky","slow","blast").contains(effect),"不支持的目标效果");
            check(Set.of("normal","gold","baby","giant").contains(tag),"不支持的目标分组");
            int armor=-1;
            if(obj.has("armorColor")){
                var color=obj.get("armorColor");
                check(color.isJsonPrimitive()&&color.getAsJsonPrimitive().isString()&&color.getAsString().matches("[0-9a-fA-F]{6}"),
                    "targets.templates.armorColor 须为六位 RGB 十六进制字符串");
                armor=Integer.parseInt(color.getAsString(),16);
            }
            String feedback=obj.has("feedback")?str(obj,"feedback"):"";
            check(Set.of("","normal","baby","fast","gold","rainbow","lucky","ice","bomb","giant").contains(feedback),"未知捕捉反馈");
            check(!obj.has("luckyBoth")||effect.equals("lucky"),"luckyBoth 仅支持幸运效果");
            var status=obj.has("selfStatus")?Status.read(obj.getAsJsonObject("selfStatus"),effect):null;
            list.add(new Template(name,exact(obj,"weight",1,10000),exact(obj,"life",1,1800),
                    exact(obj,"hits",1,16),exact(obj,"points",feedback.isEmpty()?0:-100,100),obj.get("baby").getAsBoolean(),
                    obj.has("speedPercent")?exact(obj,"speedPercent",50,200):100,flag(obj,"rare"),flag(obj,"perHit"),
                    obj.has("scalePercent")?exact(obj,"scalePercent",50,200):100,effect,tag,flag(obj,"agile"),armor,feedback,flag(obj,"luckyBoth"),status));
        }
        check(!list.isEmpty() && list.size()<=16,"目标模板数量 1–16");
        var events=new ArrayList<String>();
        if(spec.has("events")){
            for(var e:spec.getAsJsonArray("events")){
                String key=text(e,12,"事件");
                check(Set.of("fast","gold","baby","double","gather","speed","giant").contains(key)&&!events.contains(key),"不支持或重复事件");
                if(Set.of("gold","baby","giant").contains(key))check(list.stream().anyMatch(t->t.tag.equals(key)),"事件缺目标");
                events.add(key);
            }
            check(!events.isEmpty(),"事件池不能为空");
        }
        check(spec.has("eventInterval")==!events.isEmpty()&&spec.has("eventTicks")==!events.isEmpty(),"事件参数不完整");
        check(list.stream().anyMatch(t->!t.tag.equals("giant")),"缺少常规目标");
        int interval=events.isEmpty()?0:exact(spec,"eventInterval",40,1800);
        return new Settings(exact(spec,"perSeat",1,64),exact(spec,"interval",5,200),
                exact(spec,"cooldown",0,40),duration,List.copyOf(list),group,rush,
                rush==0?0:exact(spec,"rushInterval",5,200),interval,
                events.isEmpty()?0:exact(spec,"eventTicks",1,interval),List.copyOf(events),
                spec.has("reachTenths")?exact(spec,"reachTenths",5,40):20,
                spec.has("pickPercent")?exact(spec,"pickPercent",100,300):100,flag(spec,"wander"),flag(spec,"terrainWalk"));
    }
    final Settings settings;
    private final Map<Template,TargetProfiles.Look> appearance=new IdentityHashMap<>();
    void profile(JsonObject spec,TargetProfiles.Profile selected){
        if(selected==null)return;
        int i=0;
        for(var raw:spec.getAsJsonArray("templates")){
            appearance.put(settings.templates.get(i++),selected.looks().get(str(raw.getAsJsonObject(),"key")));
        }
    }
    final EnclosedLayout layout;
    final List<UUID> seats;
    final EventScores scores;
    final int[] captures;
    private final List<Map<String,Integer>> categories=new ArrayList<>();
    private final int[] previous,chain,peak;
    List<String> breakdown(int seat){
        var lines=new ArrayList<String>();
        lines.add("最高连击 "+peak[seat]+" · 间隔不超过 2 秒");
        categories.get(seat).forEach((name,n)->lines.add(name+" × "+n));
        return List.copyOf(lines);
    }
    private final int capacity;
    private final CaptureRound round;
    private final Random random;
    private final List<Pos> roads;
    private final Map<UUID,Template> active=new HashMap<>();
    private final List<CaptureRound.Request> pending=new ArrayList<>();
    private int last=-1;
    private boolean filling=true;
    private final String[] feedback;
    private final int[] feedbackEnd;
    String feedback(UUID id,int tick){
        int seat=seats.indexOf(id);
        return seat>=0&&tick<feedbackEnd[seat]?feedback[seat]:"";
    }
    private final LinkedHashSet<String> notices=new LinkedHashSet<>();
    private int lastNotice=-40;
    final int[] personal;
    final int[] contributions;
    boolean teams(){return settings.grouping.equals("pairs");}
    int team(int seat){return teams()?seat%2:seat;}
    String notice(int tick){
        if(notices.isEmpty() || tick-lastNotice<40)return "";
        lastNotice=tick;
        String message=String.join(" · ",notices.stream().limit(3).toList());
        notices.clear();
        return message;
    }
    TargetMatch(Settings settings,EnclosedLayout layout,List<UUID> players,long seed){
        this.settings=settings;
        this.layout=layout;
        seats=List.copyOf(players);
        capacity=Math.min(64,seats.size()*settings.perSeat);
        random=new Random(seed);
        roads=layout.blocks.stream().filter(layout.roads::contains).toList();
        check(!teams() || seats.size()>=2,"两队模式至少需要两人");
        check(!settings.grouping.equals("solo") || seats.size()==1,"单人模式仅允许一人");
        scores=new EventScores(teams()?2:seats.size(),settings.duration);
        int count=seats.size();
        tools=new CaptureTools(count);
        previous=new int[count];
        chain=new int[count];
        peak=new int[count];
        feedback=new String[count];
        feedbackEnd=new int[count];
        personal=new int[count];
        contributions=new int[seats.size()];
        captures=new int[seats.size()];
        for(int i=0;i<seats.size();i++)categories.add(new LinkedHashMap<>());
        round=new CaptureRound(seats.size(),settings.duration,settings.cooldown,settings.reachTenths/10.0);
    }
    void offer(CaptureRound.Request r){
        if(r!=null && r.seat()>=0 && r.seat()<seats.size() && pending.size()<3*seats.size() && pending.stream().filter(x->x.seat()==r.seat()).count()<3)pending.add(r);
    }
    private String event="";
    private int until;
    final CaptureTools tools;
    private Template choose(boolean allowGiant){
        String desired=!allowGiant&&event.equals("giant")?"":event;
        if(desired.equals("giant")&&active.values().stream().anyMatch(t->t.tag.equals("giant")))desired="";
        for(var t:settings.templates)if(t.tag.equals(desired))return t;
        int pick=random.nextInt(settings.templates.stream().filter(t->!t.tag.equals("giant")).mapToInt(Template::weight).sum());
        for(var t:settings.templates)if(!t.tag.equals("giant")&&(pick-=t.weight)<0)return t;
        throw new IllegalStateException();
    }
    void tick(int tick,Set<Integer> online,CaptureRound.World world){
        if(tick<=last)return;
        last=tick;
        var specs=new IdentityHashMap<CaptureRound.Spawn,Template>();
        var batch=new ArrayList<CaptureRound.Spawn>();
        boolean rush=settings.rushTicks>0 && tick>=settings.duration-settings.rushTicks;
        if(tick>=until || rush || tick>=settings.duration)event="";
        if(!rush && tick>0 && tick<settings.duration && settings.eventInterval>0 && tick%settings.eventInterval==0){
            var enabled=randomEvents==null?settings.events:settings.events.stream().filter(k->randomEvents.settings.allowed(SpecialEvents.hunt(k))).toList();
            if(!enabled.isEmpty()){
                event=enabled.get(random.nextInt(enabled.size()));
                until=tick+settings.eventTicks;
                notices.add(CaptureTools.title(event));
                lastNotice=tick-40;
                filling=true;
            }
        }
        tools.event=event;
        if(rush && tick==settings.duration-settings.rushTicks){
            notices.add("末段狂欢");
            lastNotice=tick-40;
        }
        if(rush?(tick-settings.duration+settings.rushTicks)%settings.rushInterval==0:tick%(event.equals("gather")?Math.max(5,settings.interval/2):settings.interval)==0)filling=true;
        if(tick<settings.duration && (filling || event.equals("giant") && active.size()<capacity)){
            for(int i=0;i<4;i++){
                var t=choose(i==0);
                var look=appearance.get(t);
                var s=new CaptureRound.Spawn(roads.get(random.nextInt(roads.size())),look==null?t.name:look.name(),t.baby,
                    t.life,t.hits,t.speed,t.scale,t.agile,look==null||look.entity().equals("minecraft:wolf")?t.armorColor:-1,look);
                batch.add(s);
                specs.put(s,t);
            }
        }
        var combined=tools.inputs(tick,online,round,pending);
        var events=round.advance(tick,online,combined,new CaptureRound.World(){
            public void begin(int now){
                world.begin(now);
                active.keySet().removeIf(id->!world.present(id));
            }
            public boolean present(UUID id){return world.present(id);}
            public boolean remove(UUID id){return world.remove(id);}
            public UUID spawn(CaptureRound.Spawn s,int expiry){
                if(active.keySet().stream().filter(world::present).count()>=capacity)return null;
                UUID id=world.spawn(s,expiry);
                if(id!=null){
                    var template=specs.get(s);
                    active.put(id,template);
                    if(template.tag.equals("giant"))event="";
                    if(template.rare)notices.add("稀有目标出现 · "+s.name());
                }
                return id;
            }
        },batch);
        pending.clear();
        filling=round.count()<capacity && filling;
        var delta=new int[seats.size()];
        var visible=new BitSet();
        var completed=new ArrayList<CaptureRound.Contribution>();
        var visuals=new ArrayList<Template>();
        var penalties=new int[seats.size()];
        for(var e:events){
            var t=active.get(e.target());
            contributions[e.seat()]++;
            if(e.complete()){
                active.remove(e.target());
                int seat=e.seat();
                captures[seat]++;
                categories.get(seat).merge(appearance.containsKey(t)?appearance.get(t).name():t.name,1,Integer::sum);
                chain[seat]=tick-previous[seat]<=40?chain[seat]+1:1;
                peak[seat]=Math.max(peak[seat],chain[seat]);
                previous[seat]=tick;
            }
            if(!e.complete() && !t.perHit)continue;
            int amount=tools.reward(this,tick,e,t,online,penalties,random);
            delta[e.seat()]+=amount;
            if(!t.feedback.isEmpty()){
                visible.set(e.seat());
                if(e.complete()&&completed.size()<16){completed.add(e);visuals.add(t);}
            }
        }
        if(tick>=settings.duration)return;
        int[] totals=new int[teams()?2:seats.size()];
        for(int i=0;i<delta.length;i++){
            delta[i]-=penalties[i];
            totals[team(i)]+=delta[i];
        }
        if(!scores.stepTotals(tick,totals))throw new IllegalStateException("计分失败");
        for(int i=0;i<delta.length;i++){
            int old=personal[i];
            personal[i]=Math.clamp(old+delta[i],0,1_000_000);
            if(visible.get(i)){
                int actual=personal[i]-old;
                feedback[i]=actual>0?"§a+"+actual+" 分":actual<0?"§c"+actual+" 分":"§70 分";
                feedbackEnd[i]=tick+20;
            }
        }
        if(tools.area!=null)for(int i=0;i<completed.size();i++){
            var event=completed.get(i);
            tools.area.feedback(event.target(),event.seat(),visuals.get(i).feedback);
        }
    }
    boolean ahead(UUID a,UUID b){
        return scores.ahead(team(seats.indexOf(a)),team(seats.indexOf(b)));
    }
    boolean rare(UUID id){
        Template t=active.get(id);
        return t!=null && t.rare;
    }
    int combo(UUID id){return peak[seats.indexOf(id)];}
    int variety(UUID id){return categories.get(seats.indexOf(id)).size();}
    int points(UUID id){return scores.points(team(seats.indexOf(id)));}
    List<UUID> winners(Set<UUID> alive){
        var eligible=new HashSet<Integer>();
        for(int i=0;i<seats.size();i++)if(alive.contains(seats.get(i)))eligible.add(team(i));
        var winners=scores.winners(eligible);
        return seats.stream().filter(id->alive.contains(id)&&winners.contains(team(seats.indexOf(id)))).toList();
    }
}
