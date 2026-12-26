package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Single-match interpreter. All mutable state belongs to this instance. */
public final class Game {
    private final Map<UUID,Long> eliminated = new HashMap<>();
    private final Set<UUID> roster;
    int participants(){return roster.size();}
    private final Map<String,Integer> variables = new HashMap<>();
    private final Map<String,JsonObject> events = new HashMap<>();
    private final Map<Pos,Long> scheduled = new HashMap<>();
    private final Set<Pos> missing = new HashSet<>();
    private final Random random;
    private Board board;
    int graceTicks;
    private int timeBonus,suddenRound;
    private final Cover cover;
    private final int reference;
    Cover cover(){return cover;}
    private final JsonObject views;
    private final List<Button> buttons;
    private final RoundMaterials materials;
    Set<String> variants(){return territory!=null?Set.copyOf(territory.colors):landing!=null?(landing.seatSeals.isEmpty()?Set.of(landing.seal):Set.copyOf(landing.seatSeals)):materials==null?Set.of():Set.copyOf(materials.names.keySet());}
    private final Map<String,String> names = new LinkedHashMap<>();
    private long start,limit;
    private long now, due, deadline;
    private String timer, target;
    private boolean done;
    private UUID winner;
    final TargetMatch targets;
    final LandingMatch landing;
    SpecialEvents eventsRuntime;
    RoleRound roles;
    MapLibrary.Copy copy;
    boolean waterHazard;
    Game(Room room,long tick){
        var ids=List.copyOf(room.members.keySet());
        roster=Set.copyOf(ids);random=new java.security.SecureRandom();
        copy=Objects.requireNonNull(room.copy);
        waterHazard=!room.rolePlan.waterDeath().isEmpty();
        if(!copy.entry().accepts(ids.size()))throw new IllegalArgumentException("地图人数已变化");
        roles=new RoleRound(room.rolePlan,room.selectedMode().id(),ids,random,room.weights);
        start=now=tick;limit=tick+roles.end();
        views=room.pack.data().getAsJsonObject("views");
        buttons=views.getAsJsonArray("buttons").asList().stream().map(JsonElement::getAsJsonObject)
            .map(o->new Button(str(o,"label"),str(o,"action"),str(o,"icon"))).toList();
        var starts=copy.assignment(ids.size(),random).stream().map(p->new Pos(p.getX(),p.getY(),p.getZ())).toList();
        board=new Board(253,1,4,Map.of(),"",0,0,0,starts,0,false,"template");
        cover=null;reference=0;materials=null;targets=null;landing=null;territory=null;search=null;
        pickups=null;retained=null;supply=null;supplySeed=0;ownership=null;zones=null;mask=null;
        goal=false;finishOnLastAlive=false;stages=List.of();distanceOrder=List.of();distanceRandom=null;
    }
    final Territory territory;
    final SearchMatch search;
    final FieldPickups pickups;
    final RetainedPool retained;
    private final Map<Pos,Boolean> edits=new LinkedHashMap<>();
    boolean solid(Pos p){return board.cells().containsKey(p)&&!missing.contains(p);}
    boolean safeDrop(Pos p){return solid(p)&&!scheduled.containsKey(p);}
    boolean patch(Pos center,boolean erase){
        if(retained==null||!board.cells().containsKey(center)||edits.size()>450)return false;
        boolean changed=false;
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var p=new Pos(center.x()+x,center.y(),center.z()+z);
            if(board.cells().containsKey(p)&&(solid(p)==erase||!erase&&scheduled.containsKey(p))
                    &&edits.putIfAbsent(p,erase)==null)changed=true;
        }
        return changed;
    }
    private void applyEdits(Map<UUID,Foot> feet,Effects effects){
        for(var e:edits.entrySet()){
            var p=e.getKey();
            boolean erase=e.getValue();
            if(!erase&&missing.contains(p)&&feet.values().stream().anyMatch(f->
                f.minX()<p.x()+1&&f.maxX()>p.x()&&f.minZ()<p.z()+1&&f.maxZ()>p.z()
                &&f.y()<p.y()+1&&f.y()+1.8>p.y()-1))continue;
            scheduled.remove(p);
            if(solid(p)==erase)change(p,erase,effects);
        }
        edits.clear();
    }
    final SupplyPlan supply;
    final Map<UUID,String> previewTier=new HashMap<>();
    long nextCenter=-1;
    final Map<UUID,int[]> supplyStats=new HashMap<>();
    final long supplySeed;
    List<UUID> champions=List.of();
    private final Ownership ownership;
    final Zones zones;
    private Zones.Sink projection;
    private final FloorMask mask;
    private final boolean goal,finishOnLastAlive;
    private final Map<UUID,String> reasons=new HashMap<>();
    boolean soloGoal(){return goal&&roster.size()==1;}
    String reason(UUID id){return reasons.getOrDefault(id,"");}
    void project(Zones.Sink sink){
        check(zones!=null&&projection==null&&now==start&&!done,"预警仅能在开局挂接");
        projection=Objects.requireNonNull(sink);
        zones.tick(0,Map.of(),projection,true);
    }
    void clearZones(){
        if(zones!=null)zones.clear();
        if(projection!=null){projection.clear();projection=null;}
    }
    Ownership ownership(){return ownership;}
    private int writes;
    private int rounds;
    private final List<Room.Stage> stages;
    private final List<UUID> distanceOrder;
    private final Random distanceRandom;
    RuleKit kit;
    boolean scoreWin;
    private Set<UUID> withdrawn;
    private java.util.function.Predicate<UUID> eligible;
    private java.util.function.BiConsumer<UUID,String> grant=(id,item)->{};
    void bindKit(java.util.function.Predicate<UUID> present,java.util.function.BiConsumer<UUID,String> send){
        eligible=present;grant=send;
    }
    boolean runKit(long tick){
        return kit!=null&&kit.tick(tick-start,round(),eligible==null?this::alive:eligible,grant);
    }
    private BitSet commonTargets;
    private String currentPattern;
    String pattern(){return currentPattern;}

    public Game(Pack pack,List<UUID> players,long start,long seed) {
        this(pack,players,start,seed,Room.modes(pack).stream().findFirst().orElse(null));
    }

    Game(Pack pack,List<UUID> players,long start,long seed,Room.Mode mode) {
        this(pack,players,start,seed,mode,null);
    }
    Game(Pack pack,List<UUID> players,long start,long seed,Room.Mode mode,TargetProfiles.Profile profile) {
        this(pack,players,start,seed,mode,profile,(i,p)->p);
    }
    Game(Pack pack,List<UUID> players,long start,long seed,Room.Mode mode,TargetProfiles.Profile profile,
         java.util.function.BiFunction<Integer,Pos,Pos> resolveSpawn) {
        this(pack,players,start,seed,mode,profile,resolveSpawn,null);
    }
    Game(Pack pack,List<UUID> players,long start,long seed,Room.Mode mode,TargetProfiles.Profile profile,
         java.util.function.BiFunction<Integer,Pos,Pos> resolveSpawn,String previous) {
        this(pack,players,start,seed,mode,profile,resolveSpawn,previous,null);
    }
    Game(Pack pack,List<UUID> players,long start,long seed,Room.Mode mode,TargetProfiles.Profile profile,
         java.util.function.BiFunction<Integer,Pos,Pos> resolveSpawn,String previous,MapLibrary.Copy template) {
        check(pack.searchPool()==(template!=null),"寻找地图未就绪");
        if(template!=null){
            check(template.search()&&template.entry().pool().equals(pack.mapPool())&&template.entry().accepts(players.size()),"寻找地图不匹配");
            copy=template;
        }
        stages=mode==null?List.of():mode.sparseStages();
        distanceOrder=stages.stream().anyMatch(s->s.minDistanceTenths()>0)?List.copyOf(players):List.of();
        distanceRandom=distanceOrder.isEmpty()?null:new Random(~seed);
        commonTargets=distanceOrder.isEmpty()?null:new BitSet();
        roster=Set.copyOf(players);
        check(roster.size()==players.size() && players.size()>=1 && players.size()<=128,"房间人数不符合规则");
        now=this.start=start;
        ownership=mode==null||mode.ownership()==null?null:new Ownership(mode.ownership(),players,start,seed);
        random=new Random(seed);
        var data=pack.data();
        views=data.getAsJsonObject("views");
        buttons=views.getAsJsonArray("buttons").asList().stream().map(JsonElement::getAsJsonObject)
            .map(o -> new Button(str(o,"label"),str(o,"action"),str(o,"icon"))).toList();
        var rules=data.getAsJsonObject("rules");
        var vars=rules.getAsJsonObject("variables");
        if(vars!=null&&vars.has("sudden_round"))suddenRound=vars.get("sudden_round").getAsInt();
        var rulePlan=RuleKit.read(rules);
        if(rulePlan!=null){
            kit=new RuleKit(rulePlan,players,mode==null?"":mode.id());
            scoreWin=rulePlan.scoreWin();
            if(scoreWin)withdrawn=new HashSet<>();
        }
        goal=Zones.goal(rules);
        finishOnLastAlive=rules.get("end").isJsonObject()&&rules.getAsJsonObject("end").has("finishOnLastAlive")
            &&rules.getAsJsonObject("end").get("finishOnLastAlive").getAsBoolean();
        if(rules.get("end").isJsonObject()){
            var end=rules.getAsJsonObject("end");
            if(!goal)limit=Math.addExact(start,end.get("timeout").getAsLong());
            else if(soloGoal())limit=Math.addExact(start,pack.soloTicks());
        }
        rules.getAsJsonObject("variables").entrySet().forEach(e -> variables.put(e.getKey(),e.getValue().getAsInt()));
        for(var e:rules.getAsJsonArray("events")) events.put(str(e.getAsJsonObject(),"on"),e.getAsJsonObject());
        boolean compact=template==null&&rules.has("search")&&SearchMatch.small(rules.getAsJsonObject("search"),players.size());
        var baseArena=data.getAsJsonObject("arena");
        var arena=compact?SearchMatch.smaller(baseArena,rules.getAsJsonObject("search")):baseArena;
        if(arena.has("startDelay"))graceTicks=arena.get("startDelay").getAsInt();
        if(arena.has("sizeSteps"))for(var raw:arena.getAsJsonArray("sizeSteps")){
            var step=raw.getAsJsonObject();
            if(step.get("from").getAsInt()<=players.size())timeBonus=step.has("timeBonusTicks")?step.get("timeBonusTicks").getAsInt():0;
        }
        reference=arena.has("sizeSteps")?arena.get("size").getAsInt():0;
        // Outside the pack's initial range keep terrain inside its validated budgets.
        int terrainPlayers=Math.clamp(players.size(),pack.min(),pack.max());
        IslandPlan islands=arena.has("islands")?IslandPlan.read(arena,players.size()):null;
        int circle=ArenaGeometry.radius(arena,terrainPlayers);
        int margin=arena.has("outerMargin")?arena.get("outerMargin").getAsInt():(circle>0?3:0);
        int size=arena.has("territory")?Territory.side(arena.getAsJsonObject("territory"),players.size()):arena.has("pillars")?61:islands!=null?2*(islands.boundary-11)+1:circle>0?circle*2+1:ArenaGeometry.side(arena,players.size()), spacing=arena.get("spacing").getAsInt();
        int depth=effectiveLayers(arena,terrainPlayers), radius=size/2;
        var plan=CoverPlan.read(arena);
        String footprint=plan==null?FloorMask.choose(arena,seed):plan.choose(seed,previous);
        mask=!arena.has("shapePool")?null:new FloorMask(footprint,size,seed);
        int area=mask!=null?mask.cells.size():circle>0?ArenaGeometry.count(circle):size*size;
        arena.getAsJsonObject("palette").entrySet().forEach(e -> names.put("minecraft:"+e.getKey(),e.getValue().getAsString()));
        materials=arena.has("materialStages")?new RoundMaterials(arena,seed):null;
        var floor=new LinkedHashMap<Pos,String>();
        var colors=new ArrayList<>(names.keySet());
        var starts=List.<Pos>of();
        var layout=template==null&&arena.has("enclosure")?Schema.enclosure(arena,compact?players.size():pack.max(),
            rules.has("search")&&data.getAsJsonObject("manifest").getAsJsonArray("requires").asList().stream()
                .anyMatch(v->v.getAsString().equals("arena:expanded_enclosure"))):null;
        supply=rules.has("supply")?SupplyPlan.read(rules,mode==null?"":mode.id(),arena.has("pillars")):null;
        supplySeed=seed;
        if(supply!=null&&supply.survival!=null)
            limit=start+supply.survival.duration()+(soloGoal()&&!supply.survival.shrinkOnly()?0:supply.survival.overtime());
        if(template!=null&&rules.has("targets"))layout=new EnclosedLayout(template);
        targets=rules.has("targets")?new TargetMatch(TargetMatch.parse(rules,TargetMatch.spec(rules,mode==null?null:mode.id())),layout,players,seed):null;
        if(targets!=null&&rules.has("targetProfiles")){
            if(profile==null){
                var configured=TargetProfiles.read(rules);
                profile=configured.choices().get(configured.initial());
            }
            targets.profile(TargetMatch.spec(rules,mode==null?null:mode.id()),profile);
        }
        landing=arena.has("landing")?new LandingMatch(arena,rules,mode.id(),players,floor):null;
        search=rules.has("search")?new SearchMatch(rules,mode.id(),players,seed,layout):null;
        territory=arena.has("territory")?new Territory(arena,rules,mode.id(),players,floor,seed):null;
        if(territory!=null){
            circle=territory.radius;
            starts=territory.starts();
            if(territory.expansion){
                var resolved=new ArrayList<Pos>();
                for(int i=0;i<starts.size();i++)resolved.add(resolveSpawn.apply(i,starts.get(i)));
                starts=List.copyOf(resolved);
                territory.seed(starts,floor);
            }
            limit=start+territory.duration;
        }else if(landing!=null){
            int duration=landing.round.duration();
            if(duration>0)limit=Math.addExact(start,duration);
            size+=2*landing.rows;
            starts=java.util.stream.IntStream.range(0,players.size()).mapToObj(landing::spawn).toList();
        }else if(islands!=null){
            floor.putAll(islands.blocks(arena));
            starts=islands.seats;
        }else if(template!=null){
            starts=template.starts().stream().limit(players.size()<=16?16:32).map(q->new Pos(q.getX(),q.getY(),q.getZ())).toList();
        }else if(arena.has("enclosure")){
            var town=layout;
            starts=town.spawns;
            check(players.size()<=starts.size(),"封闭场地出生点不足");
            var spec=arena.getAsJsonObject("enclosure");
            for(Pos pos:town.blocks)floor.put(pos,"minecraft:"+str(spec,pos.y()==0?"floor":"barrier"));
        }else for (int l=0;l<depth;l++) {
            List<String> layer=new ArrayList<>();
            for(int i=0;i<area;i++) layer.add(colors.get(i%colors.size()));
            Collections.shuffle(layer,random);
            for(int i=0,index=0;i<size*size;i++){
                int x=i%size-radius,z=i/size-radius;
                if(mask!=null?FloorMask.inside(footprint,radius,x,z):circle==0 || CoverPlan.inside(footprint,circle,x,z))
                    floor.put(new Pos(x,-spacing*l,z),layer.get(index++));
            }
        }
        board=template!=null?new Board(253,1,4,Map.of(),"",0,0,0,starts,0,false,"template"):
            new Board(size,depth,spacing,Collections.unmodifiableMap(floor),
                arena.has("underlay")?str(arena,"underlay"):"",circle,margin,
                arena.has("innerMargin")?arena.get("innerMargin").getAsInt():0,starts,islands==null?0:islands.boundary,territory!=null,plan!=null?footprint:circle>0||islands!=null?"circle":footprint);
        retained=RetainedPool.create(rules,mode,seed);
        pickups=FieldPickups.create(rules,mode,board,players.size(),seed);
        zones=rules.has("zones")?new Zones(Zones.parse(rules.get("zones")),board,seed):null;
        if(zones!=null&&rules.getAsJsonObject("zones").has("terrain"))zones.terrain=str(rules.getAsJsonObject("zones"),"terrain");
        cover=arena.has("cover")?new Cover(board,arena.getAsJsonObject("cover"),seed):null;
        if(cover!=null&&(players.size()>16||plan!=null)&&arena.getAsJsonObject("cover").has("terrain"))
            for(int i=0;i<players.size();i++)cover.reserve(resolveSpawn.apply(i,ArenaGeometry.spawn(board,i,players.size())));
        emit("start",null,null,null,Map.of());
    }

    public Board board() {return board;}
    public void rebase(long tick) {
        check(now==start && tick>=start && !done && eliminated.isEmpty(),"仅开局前可校时");
        long delay=tick-start;
        if(ownership!=null)ownership.rebase(delay);
        if(limit!=0)limit=Math.addExact(limit,delay);
        if(deadline!=0)deadline=Math.addExact(deadline,delay);
        if(timer!=null)due=Math.addExact(due,delay);
        standings=null;
        now=start=tick;
    }
    public int round() {return ownership==null?rounds:ownership.round();}
    public String hotbarTarget() {
        return !done && target!=null && views.has("hotbar") ? target.substring("minecraft:".length()) : "";
    }
    public boolean alive(UUID id) {return roster.contains(id) && !eliminated.containsKey(id);}
    public boolean done() {return done;}
    public UUID winner() {return winner;}
    long roundEnd(){return limit;}
    boolean releasing(){return search!=null&&!done&&search.round.tick<SearchRound.RELEASE;}
    public long deadline() {
        if(releasing())return start+SearchRound.RELEASE;
        if(roles!=null&&!done){
            if(roles.tick<roles.clock.reveal())return start+roles.clock.reveal();
            if(roles.tick<roles.combatStart())return start+roles.combatStart();
        }
        if(ownership!=null)return ownership.visibleDeadline();
        if(done || limit==0) return deadline;
        return deadline==0?limit:Math.min(deadline,limit);
    }
    public long score(UUID id) {return Math.max(0,eliminated.getOrDefault(id,now)-start);}
    private Standings standings;
    TeamRound teams;
    Standings standings(Map<UUID,String> members){
        if(standings==null)standings=new Standings(this,members);
        return standings;
    }
    String metric(){
        if(scoreWin)return "个人积分";
        if(roles!=null)return "本局积分";
        if(territory!=null)return "占领格数";
        if(landing!=null)return landing.round.capture?"持有格数":"落点积分";
        if(targets!=null)return targets.teams()?"团队积分":"捕捉积分";
        if(search!=null)return search.round.scored?"捕捉积分":"发现与鸣铃";
        return "生存 · 2秒+1";
    }
    long rankingPoints(UUID id){
        if(scoreWin)return kit.points(id);
        if(roles!=null)return roles.role(id)==RoleRound.Role.ATTACKER?10L*roles.landed(id):score(id)/200*2;
        if(territory!=null)return territory.points(id);
        if(landing!=null)return landing.player(id).points;
        if(targets!=null)return targets.points(id);
        if(search!=null){
            var stats=search.round.stats(search.index(id));
            return search.round.scored?search.round.seats[search.index(id)].points:stats.found()+stats.bells();
        }
        return score(id)/40;
    }
    // Survival ties use raw elapsed ticks, including eliminated players who left the room.
    java.util.function.ToIntFunction<UUID> snapshotRanks(){
        if(scoreWin||search!=null||roles!=null){
            var scores=new HashMap<UUID,Long>();
            var values=new long[roster.size()-(scoreWin?withdrawn.size():0)];
            int at=0;
            for(var id:roster){
                if(scoreWin&&withdrawn.contains(id))continue;
                long value=rankingPoints(id);
                scores.put(id,value);
                values[at++]=value;
            }
            Arrays.sort(values);
            return id->scores.containsKey(id)?1+values.length-upperBound(values,scores.get(id)):values.length+1;
        }
        if(territory!=null||landing!=null||targets!=null)return this::rank;
        if(eliminated.isEmpty())return id->1;
        var times=new long[eliminated.size()];
        int i=0;
        for(var id:eliminated.keySet())times[i++]=score(id);
        Arrays.sort(times);
        return id->{
            if(alive(id))return 1;
            long time=score(id);
            return 1+roster.size()-upperBound(times,time);
        };
    }
    private static int upperBound(long[] sorted,long value){
        int lo=0,hi=sorted.length;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(sorted[mid]<=value)lo=mid+1;else hi=mid;
        }
        return lo;
    }
    int rank(UUID id){
        if(scoreWin&&withdrawn.contains(id))return roster.size()-withdrawn.size()+1;
        if(scoreWin||search!=null)return 1+(int)roster.stream().filter(o->(!scoreWin||!withdrawn.contains(o))&&rankingPoints(o)>rankingPoints(id)).count();
        if(territory!=null)return 1+(int)roster.stream().filter(this::alive)
            .filter(o->territory.points(o)>territory.points(id)).map(territory::owner).distinct().count();
        if(landing!=null){
            var p=landing.player(id);
            return 1+(int)roster.stream().filter(other->{
                var q=landing.player(other);
                if(alive(other)!=alive(id))return alive(other);
                return q.points>p.points||!landing.round.healthMode()&&q.points==p.points&&q.lives>p.lives;
            }).count();
        }
        if(targets!=null&&targets.teams()){
            int team=targets.team(targets.seats.indexOf(id));
            return targets.scores.ahead(1-team,team)?2:1;
        }
        if(targets!=null)return 1+(int)roster.stream().filter(other->alive(other)!=alive(id)?alive(other):
                targets.ahead(other,id)).count();
        long time=score(id);
        return 1+(int)roster.stream().filter(other->alive(other)!=alive(id)?alive(other):score(other)>time).count();
    }
    public String title() {return str(views,"title");}
    public List<Button> buttons() {return buttons;}
    public void quit(UUID id,long tick) {
        standings=null; // An already eliminated spectator may also leave.
        if(scoreWin&&!done&&roster.contains(id))withdrawn.add(id);
        if(roles!=null)roles.leave(id);
        eliminate(id,tick,"离开比赛");
    }
    void eliminate(UUID id,long tick,String reason){
        if(done||!alive(id))return;
        standings=null;
        eliminated.put(id,goal&&limit!=0?Math.min(tick,limit):tick);
        if(kit!=null)kit.eliminate(id);
        reasons.put(id,reason);
        if(search!=null)search.round.leave(search.index(id));
        if(ownership!=null)ownership.leave(id,tick);
    }

    private void change(Pos pos,boolean erase,Effects effects) {
        writes+=board.underlay().isEmpty()?1:2;
        check(effects!=null && writes<=(board.masked()?1369:1024),"批量变更超过本场地每刻预算或时机无效");
        if(erase) missing.add(pos); else missing.remove(pos);
        effects.block(pos,erase ? "minecraft:air" : board.cells().get(pos));
    }

    private String pattern(JsonArray pool,int round){
        var options=new ArrayList<String>(pool.size());
        for(var entry:pool)options.add(entry.getAsString());
        if(options.remove("scatter") && (options.isEmpty() || round%2==1))return "scatter";
        return options.get(random.nextInt(options.size()));
    }

    private Room.Stage stageAt(int round){
        Room.Stage result=null;
        for(var stage:stages){
            if(round<stage.from())break;
            result=stage;
        }
        return result;
    }

    private void choose(JsonObject action,Effects effects,Map<UUID,Foot> feet) {
        int round=Math.incrementExact(rounds);
        var choices=new ArrayList<>(materials==null?names.keySet():materials.choices(round));
        boolean weighted=action.has("repeatChance");
        if(weighted || action.has("excludePrevious") && action.get("excludePrevious").getAsBoolean()){
            if(!action.has("patterns") && !missing.isEmpty()){
                Set<String> present=new HashSet<>();
                board.cells().forEach((p,color)->{if(!missing.contains(p))present.add(color);});
                choices.retainAll(present);
                check(!choices.isEmpty(),"现有地板没有可选目标");
            }
            if(choices.size()>1 && choices.contains(target)){
                if(weighted && random.nextInt(100)<action.get("repeatChance").getAsInt()){
                    choices.clear();choices.add(target);
                }else choices.remove(target);
            }
        }
        String next=choices.get(random.nextInt(choices.size()));
        if(action.has("patterns")) {
            String logical=materials==null?next:materials.logical(next);
            var patterns=action.getAsJsonArray("patterns");
            String pattern=pattern(patterns,round);
            boolean sparse=action.has("sparseFrom") && round>=action.get("sparseFrom").getAsInt();
            var palette=List.copyOf(names.keySet());
            var stage=stageAt(round);
            var cells=stages.isEmpty()?RoundLayouts.build(board.size(),palette,pattern,logical,sparse,random)
                :RoundLayouts.build(board.size(),palette,pattern,logical,stage==null?-1:ArenaGeometry.safeCount(stage.safeCells(),reference,board.size(),palette.size()),random);
            int requested=stage==null?0:stage.minDistanceTenths();
            var players=distanceOrder.isEmpty()?List.<Foot>of():distanceOrder.stream().filter(this::alive)
                .map(feet::get).filter(Objects::nonNull).toList();
            BitSet overlap=commonTargets;
            if(mask!=null){
                cells=mask.apply(cells,palette,logical,reference,stage==null?-1:stage.safeCells(),requested,players);
            }else if(requested>0 && !players.isEmpty()){
                var layout=TargetDistance.apply(board.size(),cells,logical,players,requested,commonTargets,distanceRandom);
                cells=layout.cells();
                overlap=layout.common();
            }
            if(materials!=null)cells=materials.decorate(round,next,cells);
            if(effects!=null) {
                writes+=cells.size();
                check(writes<=(board.masked()?1369:1024),"换图超出写入预算");
                effects.replace(cells);
            }
            if(!distanceOrder.isEmpty()){
                commonTargets=overlap;
                var actual=TargetDistance.distances(cells,next,players);
                boolean degraded=requested>0&&(actual.isEmpty()||Collections.min(actual)<100*requested);
                org.slf4j.LoggerFactory.getLogger(Game.class).info(
                    "TargetDistance round={} safeCells={} requestedTenths={} actualMilli={} degraded={}",
                    round,Collections.frequency(cells.values(),next),requested,actual,degraded);
            }
            currentPattern=pattern;
            board=new Board(board.size(),1,board.spacing(),cells,"",0,0,0,List.of(),0,false,board.footprint());
            missing.clear();
        }
        target=next;
        rounds=round;
    }

    private void emit(String event,UUID id,Pos pos,Effects effects,Map<UUID,Foot> feet) {
        JsonObject entry=events.get(event);
        if(entry==null || (entry.has("when") && scheduled.containsKey(pos))) return;
        for(var item:entry.getAsJsonArray("actions")) {
            var a=item.getAsJsonObject();
            switch(str(a,"op")) {
                case "erase" -> {
                    check(scheduled.size()<2048,"延时队列超限");
                    int delay=a.get("delay").getAsInt();
                    if(eventsRuntime!=null){
                        if(eventsRuntime.is(SpecialEvents.Kind.FAST))delay=Math.max(1,delay/2);
                        if(eventsRuntime.is(SpecialEvents.Kind.DELAY))delay=Math.min(200,delay*2);
                    }
                    scheduled.putIfAbsent(pos,now+delay);
                }
                case "particle" -> effects.particle(pos);
                case "sound" -> effects.sound(pos,str(a,"sound"));
                case "eliminate" -> eliminate(id,now,"跌出场地");
                case "choose" -> choose(a,effects,feet);
                case "timer" -> {
                    JsonPrimitive after=a.getAsJsonPrimitive("after");
                    int ticks=after.isString()?variables.get(after.getAsString()):after.getAsInt();
                    if(after.isString()&&a.get("show").getAsBoolean())ticks+=timeBonus;
                    // Keep ten ticks with holes open to register a fall before repainting.
                    if(suddenRound>0&&rounds>=suddenRound)ticks=a.get("show").getAsBoolean()?20:10;
                    check(ticks>0 && ticks<=72000,"定时器时长越界");
                    due=now+ticks;
                    deadline=a.get("show").getAsBoolean()?due:0;
                    timer=str(a,"event");
                }
                case "increment" -> {
                    String key=str(a,"key");
                    int value=Math.addExact(variables.get(key),a.get("amount").getAsInt());
                    if(a.has("min")) value=Math.max(value,a.get("min").getAsInt());
                    variables.put(key,value);
                }
                case "removeOthers" -> {
                    check(target!=null,"缺少选择目标");
                    board.cells().forEach((p,color)->{
                        if(!target.equals(color) && !missing.contains(p)) change(p,true,effects);
                    });
                }
                case "restore" -> {
                    for(Pos p:List.copyOf(missing)) change(p,false,effects);
                }
                default -> throw new IllegalStateException("未知动作");
            }
        }
    }

    // All supported floor blocks are full cubes. A scheduled tile still supports
    // the player until erased, so do not advance to another tile while waiting.
    Pos support(Foot f) {
        double top=Math.rint(f.y());
        if(Math.abs(top-f.y())>1e-7)return null;
        int y=(int)top-1,half=board.size()/2;
        int x0=Math.max(-half,(int)Math.floor(f.minX())),x1=Math.min(half+1,(int)Math.ceil(f.maxX()));
        int z0=Math.max(-half,(int)Math.floor(f.minZ())),z1=Math.min(half+1,(int)Math.ceil(f.maxZ()));
        Pos best=null;
        double area=0;
        for(int x=x0;x<x1;x++)for(int z=z0;z<z1;z++){
            double dx=Math.min(f.maxX(),x+1)-Math.max(f.minX(),x);
            double dz=Math.min(f.maxZ(),z+1)-Math.max(f.minZ(),z);
            if(dx<=0||dz<=0)continue;
            Pos cell=new Pos(x,y,z);
            if(!board.cells().containsKey(cell)||missing.contains(cell))continue;
            if(x==Math.floor(f.x())&&z==Math.floor(f.z()))return cell;
            // Strict comparison preserves x,z order on equal contact areas.
            if(dx*dz>area){best=cell;area=dx*dz;}
        }
        return best;
    }

    public void tick(long tick,Map<UUID,Foot> feet,Effects effects) {
        if(done || tick<=now) return;
        standings=null;
        now=goal&&limit!=0?Math.min(tick,limit):tick;
        writes=0;
        if(roles!=null){
            roles.begin(now-start);
            for(var id:roles.settle())eliminate(id,now,"出局");
            done=roles.outcome!=RoleRound.Outcome.OPEN;
            if(done){
                champions=roster.stream().filter(roles::won).toList();
                if(champions.size()==1)winner=champions.getFirst();
                limit=0;
            }
            return;
        }
        if(search!=null){
            var round=search.round;
            while(round.finish<0&&round.tick<now-start){
                round.begin(round.tick+1);
                if(search.input!=null)search.input.run();
                // Projected maps can have floors below the plot origin. SearchDisplay handles
                // their bounds and recovery before settlement, using live rather than stale feet.
                if(copy==null)for(var e:feet.entrySet())if(e.getValue().y()<-2)eliminate(e.getKey(),now,"越界");
                round.settle();
            }
            done=round.finish>=0;
            if(done){
                champions=search.ids.stream().filter(id->round.won(search.index(id))).toList();
                if(champions.size()==1)winner=champions.getFirst();
            }
            return;
        }
        if(territory!=null){
            for(var e:feet.entrySet())if(e.getValue().y()<-2)eliminate(e.getKey(),now,"越界");
            var active=new HashSet<>(roster);
            active.removeAll(eliminated.keySet());
            territory.step(Math.toIntExact(now-start),active,effects,feet);
            done=territory.ended;
            if(done){
                champions=territory.winners;
                if(champions.size()==1)winner=champions.getFirst();
            }
            return;
        }
        if(landing!=null){
            landing.step(this,Math.toIntExact(now-start),feet,effects);
            for(UUID id:roster)if(landing.player(id).lives==0)eliminate(id,now,landing.round.healthMode()?"血量耗尽":"尝试次数用尽");
            done=landing.round.ended();
            if(done){
                champions=landing.round.winners().stream().map(landing.seats::get).toList();
                if(champions.size()==1)winner=champions.getFirst();
            }
            return;
        }
        if(!edits.isEmpty())applyEdits(feet,effects);
        if(zones!=null){
            for(UUID id:zones.tick(now-start,feet,projection,limit==0||now<limit))
                eliminate(id,now,zones.config.reason());
            zones.applyTerrain(feet,effects);
        }
        for(UUID id:roster) {
            Foot f=feet.get(id);
            if(!alive(id)||f==null) continue;
            if(supply!=null&&supply.survival!=null){
                if(supply.survival.gradualBorder()){
                    if(f.y()<-24)eliminate(id,now,"跌入虚空");
                    continue;
                }
                var reason=supply.survival.danger(now-start,f,board.islandBoundary());
                if(!reason.isEmpty())eliminate(id,now,reason);
            }else if(f.y()<(copy!=null?copy.blocks().bounds.low().getY()-2:board.islandBoundary()>0?-24:-(board.layers()-1)*board.spacing()-2)) {
                emit("fall",id,null,effects,feet);
            } else if(f.grounded()&&events.containsKey("step")&&(retained==null||!retained.ghost(id,now))) {
                Pos p=support(f);
                if(p!=null)emit("step",id,p,effects,feet);
            }
        }
        scheduled.entrySet().removeIf(e -> {
            if(e.getValue()>now) return false;
            if(!missing.contains(e.getKey())) change(e.getKey(),true,effects);
            return true;
        });
        if(timer!=null && now>=due) {
            String event=timer;
            timer=null;
            deadline=0;
            emit(event,null,null,effects,feet);
        }
        if(writes>0&&effects!=null)effects.flushRemovals();
        if(ownership!=null)for(UUID id:ownership.advance(now))eliminated.put(id,now);
        if(kit!=null)runKit(now);
        int survivors=roster.size()-eliminated.size();
        // Resolve only after all eliminations for this tick. A duel can have a winner
        // before it ends; later falls never revoke the result.
        if(!scoreWin&&targets==null&&roster.size()>1&&survivors==1&&winner==null)winner=roster.stream().filter(this::alive).findFirst().orElseThrow();
        if(!scoreWin&&soloGoal()&&survivors==1&&now>=limit)winner=roster.iterator().next();
        if(survivors==0 || (targets==null && survivors==1 && roster.size()>1 && (goal||finishOnLastAlive||ownership!=null||roster.size()!=2)) || (limit!=0 && now>=limit)) {
            done=true;
            if(scoreWin){
                champions=kit.winners(id->!withdrawn.contains(id));
                winner=champions.size()==1?champions.getFirst():null;
            }
            if(targets!=null){
                var eligible=new HashSet<>(roster);
                eligible.removeAll(eliminated.keySet());
                champions=targets.winners(eligible);
                if(champions.size()==1)winner=champions.getFirst();
            }
            clearZones();
            if(ownership!=null)ownership.finish();
            timer=null;
            deadline=0;
            scheduled.clear();
        }
    }

    public List<Field> fields(UUID player) {
        if(roles!=null){
            String identity=switch(roles.role(player)){
                case ATTACKER->"杀手";case INVESTIGATOR->"侦探";case CIVILIAN->"平民";
            };
            String phase=roles.tick<roles.clock.reveal()?"身份展示":roles.tick<roles.combatStart()?"探索保护":"正式比赛";
            return List.of(new Field("target","身份",identity,"minecraft:paper"),
                new Field("phase","阶段",phase,"minecraft:clock"),
                new Field("balance","金锭",String.valueOf(roles.gold(player)),"minecraft:gold_ingot"),
                new Field("alive","存活",String.valueOf(roster.size()-eliminated.size()),"minecraft:player_head"));
        }
        var out=new ArrayList<Field>();
        for(var item:views.getAsJsonArray("fields")) {
            var f=item.getAsJsonObject();
            String visible=f.has("visible")?str(f,"visible"):"always";
            if(visible.equals("alive") && !alive(player)) continue;
            if(visible.equals("eliminated") && !eliminated.containsKey(player)) continue;
            String id=str(f,"id");
            String value=search!=null&&SearchMatch.FIELDS.contains(id)?search.value(id,player):
                territory!=null&&id.equals("points")?""+territory.points(player):
                territory!=null&&id.equals("event")?(territory.tools==null?"无":territory.tools.event.label):
                territory!=null&&id.equals("countdown")?Math.max(0,(limit-now+19)/20)+" 秒":
                territory!=null&&id.equals("share")?territory.share(player):
                territory!=null&&id.equals("lead")?""+territory.lead(player):
                territory!=null&&id.equals("standing")?"第"+rank(player)+"名 · "+territory.share(player)+" · 差"+territory.lead(player):
                territory!=null&&id.equals("remaining")?""+(territory.cells.size()-territory.owners.size()):
                (territory!=null||landing!=null)&&id.equals("rank")?""+rank(player):
                territory!=null&&id.equals("color")?names.get(territory.colors.get(territory.owner(player))):
                landing!=null&&LandingMatch.FIELDS.contains(id)?
                landing.value(id,player,Math.toIntExact(now-start)):switch(id) {
                case "target" -> landing!=null&&landing.round.capture?"落点抢格，到时持格最多获胜":target==null?str(views,"goal"):(materials==null?names:materials.names).get(target);
                case "alive" -> (roster.size()-eliminated.size())+" / "+roster.size();
                case "time" -> String.format(Locale.ROOT,"%02d:%02d",score(player)/1200,score(player)/20%60);
                case "stage" -> supply==null?Integer.toString(variables.get(id)):
                    supply.survival!=null&&now-start>=supply.survival.duration()?(supply.survival.shrinkOnly()?"末影龙绝杀":"加时"):
                    "阶段 "+(1+supply.phases.indexOf(supply.phase(now-start)));
                case "center" -> supply==null?Integer.toString(variables.get(id)):nextCenter<0?"已结束":
                    Math.max(0,(nextCenter-now+start+19)/20)+" 秒";
                case "safe_radius" -> variables.containsKey(id)?Integer.toString(variables.get(id)):
                    String.format(Locale.ROOT,"%.1f",supply.survival.radius(now-start,board.islandBoundary()));
                case "void_line" -> supply==null?Integer.toString(variables.get(id)):supply.survival==null?"—":
                    String.format(Locale.ROOT,"%.1f",supply.survival.bottom(now-start));
                case "preview" -> supply==null?Integer.toString(variables.get(id)):previewTier.getOrDefault(player,"待定");
                case "points" -> Integer.toString(targets==null?variables.get(id):targets.points(player));
                case "phase" -> zones==null?Integer.toString(variables.get(id)):zones.phase();
                case "reason" -> !goal&&zones==null?Integer.toString(variables.get(id)): reason(player).isEmpty()?"—":reason(player);
                default -> Integer.toString(variables.get(id));
            };
            if(id.equals("points")&&targets!=null&&targets.teams())
                value="第 "+(targets.team(targets.seats.indexOf(player))+1)+" 队 · "+value;
            String icon=f.has("icon")?str(f,"icon"):"";
            if(id.equals("target") && target!=null) icon=target;
            out.add(new Field(id,str(f,"label"),value,icon,f.has("region")?str(f,"region"):"right"));
        }
        return out;
    }
}
