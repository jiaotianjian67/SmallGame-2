package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Room {
    record Stage(int from,int safeCells,int minDistanceTenths) {
        Stage(int from,int safeCells){this(from,safeCells,0);}
    }
    record Mode(String id,String label,String description,int from,int every,int intervalTicks,List<String> pool,
                int repeatFrom,List<Stage> sparseStages,Loadout loadout,com.google.gson.JsonObject ownership) {
        boolean grants(int round){
            return RuleKit.scheduled(round,from,repeatFrom,every);
        }
    }
    final List<Mode> modes;
    final RolePlan rolePlan;
    final MapVote.Policy mapPolicy;
    Map<UUID,RoleRound.Weight> weights=Map.of();
    RoleRuntime roleRuntime;
    ContestHost contest;
    final Map<UUID,Long> probabilitySince=new HashMap<>();
    net.minecraft.core.BlockPos mapOrigin(){return Arenas.center(slot).offset(shiftX,0,shiftZ);}
    MapVote ballot;
    final Map<UUID,String> preferences=new HashMap<>();
    List<MapLibrary.Copy> candidates(MapLibrary.Catalog maps){
        return maps.copies().values().stream().filter(c->c.entry().pool().equals(mapPolicy.pool())&&c.search()==pack.searchPool()
            &&c.large()==(rolePlan==null||rolePlan.field()!=null)).toList();
    }
    boolean mapMenu(){
        return mapPolicy!=null&&mapPolicy.all()&&(rolePlan!=null||selected!=null&&selected.ownership()!=null)&&game==null&&!building&&!finished&&returnAt==0;
    }
    List<MapVote.Entry> selection(MapLibrary.Catalog maps){
        if(!mapMenu())return List.of();
        var choices=candidates(maps);
        boolean lock=choices.stream().anyMatch(MapLibrary.Copy::locked);
        return choices.stream().filter(c->!lock||c.locked()).map(MapLibrary.Copy::entry).filter(MapVote.Entry::enabled)
            .sorted(Comparator.<MapVote.Entry>comparingInt(e->{
                int i=mapPolicy.order().indexOf(e.card().id());return i<0?32:i;
            }).thenComparing(e->e.card().id())).limit(32).toList();
    }
    MapLibrary.Catalog votingMaps;
    MapLibrary.Copy copy;
    private MapLibrary.Copy retryMap;
    private String votingMode;
    private Set<UUID> voters;
    boolean poll(MapLibrary.Catalog maps,String previous,long now){
        if(mapPolicy==null)return true;
        String mode=selected.id();
        if(retryMap!=null){
            var kept=retryMap;retryMap=null;
            if(mode.equals(votingMode)&&kept.entry().accepts(members.size())
                    &&maps.copies().get(kept.entry().card().id())==kept){
                copy=kept;
                return true;
            }
        }
        if(ballot==null||!members.keySet().equals(voters)||!mode.equals(votingMode)){
            var candidates=candidates(maps);
            var locked=candidates.stream().filter(MapLibrary.Copy::locked).toList();
            if(locked.size()>1)throw new IllegalArgumentException("地图池存在多个锁定项");
            ballot=new MapVote(mapPolicy,candidates.stream().map(MapLibrary.Copy::entry).toList(),members.keySet(),
                previous,locked.isEmpty()?null:locked.getFirst().entry().card().id(),now,new Random(match.getMostSignificantBits()));
            preferences.forEach((id,map)->ballot.cast(id,map,now));
            votingMaps=maps;votingMode=mode;voters=Set.copyOf(members.keySet());
        }
        if(now<ballot.deadline)return false;
        var selectedMap=ballot.finish(members.keySet(),now);
        copy=votingMaps.copies().get(selectedMap.card().id());
        return true;
    }
    private int modeMin(Mode mode){return rolePlan==null?1:rolePlan.modes().get(mode.id()).minimum();}
    private Mode selected;
    final TargetProfiles profiles;
    private TargetProfiles.Profile profile;
    private long profileTick=Long.MIN_VALUE;
    TargetProfiles.Profile profile(){return profile;}
    TargetProfiles.Profile nextProfile(){
        if(profile==null||profiles.choices().size()<2)return null;
        var choices=List.copyOf(profiles.choices().values());
        return choices.get((choices.indexOf(profile)+1)%choices.size());
    }
    void selectProfile(UUID id,String key,long tick){
        if(game!=null||building||finished)throw new IllegalStateException("开局后不能更换目标");
        if(!id.equals(leader()))throw new IllegalStateException("仅首位在线成员可选目标");
        if(profiles==null||!profiles.choices().containsKey(key))throw new IllegalArgumentException("未知目标预设");
        if(profileTick>=tick)throw new IllegalStateException("请稍后再切换目标");
        profile=profiles.choices().get(key);
        profileTick=tick;
    }
    private int lastRound;
    net.minecraft.server.level.ServerLevel matchLevel;
    ZoneDisplay projection;
    WolfTargets wolves;
    SupplyRuntime supplies;
    final Contact contact=new Contact();
    final HolderDisplay holders=new HolderDisplay();
    final MatchItems items=new MatchItems();
    private final Map<UUID,String> charges=new HashMap<>();
    private final Map<UUID,String> notices=new HashMap<>();
    private final Map<UUID,Loadout.Belt> belts=new HashMap<>();
    private long lastPeriod;
    private final Map<UUID,Long> consumed=new HashMap<>();
    final Pack pack;
    final int slot;
    int shiftX,shiftZ;
    int centerX(){return slot*512+shiftX;}
    final String key;
    final Map<UUID,String> members=new LinkedHashMap<>();
    boolean series;
    boolean retainSeriesSeat(UUID id){
        return series&&members.containsKey(id)&&(returnAt!=0||awards!=null||game!=null&&!building&&out(id));
    }
    private boolean continuation;
    boolean autoReady(){return automatic&&!continuation;}
    boolean automatic;
    long waitingSince;
    static Room publicRoom(Pack pack,int slot,String mode,long now){
        var room=new Room(pack,slot);
        if(!mode.isEmpty()&&!(mode.equals("default")&&room.selected==null)){
            room.selected=room.modes.stream().filter(m->m.id().equals(mode)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("模式已更新，请重新选择"));
        }
        room.automatic=true;room.waitingSince=now;
        return room;
    }
    boolean accepts(Room desired,int count){
        return accepts(desired,count,false);
    }
    boolean accepts(Room desired,int count,boolean openMatch){
        return !series&&contest==null&&!restricted()&&!practice&&!finished&&!building&&game==null&&countdown==0
            &&offline.isEmpty()&&members.size()+count<=maximum()&&pack.hash().equals(desired.pack.hash())
            &&(openMatch||(continuation||automatic&&members.size()==ready.size())&&Objects.equals(selected,desired.selected));
    }
    final Set<UUID> ready=new HashSet<>();
    final Map<UUID,Long> offline=new HashMap<>();
    final Map<UUID,Foot> suspended=new HashMap<>();
    final Map<UUID,SpectatorView> spectators=new HashMap<>();
    // Guest observers have a location and a camera, never a seat or a result.
    final Set<UUID> guests=new LinkedHashSet<>();
    boolean observing(UUID id){return returnAt==0&&!finished&&(guests.contains(id)||observerBar(id));}
    boolean competitor(UUID id){return watchable()&&members.containsKey(id)&&!observing(id)&&!offline.containsKey(id)
        &&(contest!=null||game.alive(id));}
    boolean observerBar(UUID id){return members.containsKey(id)&&spectators.containsKey(id);}
    boolean out(UUID id){
        if(!game.alive(id)||game.roles!=null&&!game.roles.alive(id))return true;
        if(game.search==null)return false;
        int seat=game.search.index(id);
        return seat>=0&&game.search.round.seats[seat].role==SearchRound.Role.WATCH;
    }
    boolean freeCamera(){return game!=null&&(game.roles!=null||game.search!=null);}
    boolean liveMatch(){return game!=null&&!building&&opening==null&&!finished&&returnAt==0&&!game.done()&&!members.isEmpty();}
    boolean watchable(){
        return liveMatch()||contest!=null&&!finished&&awards==null&&!members.isEmpty()&&!contest.completed();
    }
    void admitGuest(UUID id){
        if(!watchable()||members.containsKey(id)||!guests.add(id))throw new IllegalStateException("本局当前无法观战");
    }
    Collection<UUID> viewers(){
        if(guests.isEmpty())return members.keySet();
        var ids=new ArrayList<>(members.keySet());
        ids.addAll(guests);
        return ids;
    }
    OpeningCamera opening;
    long countdown,start,returnAt;
    AwardShow awards;
    int finaleThreshold=-1;
    boolean sceneReady,skyWait,restoreLayout;
    Game game;
    String lockedWinnerName;
    SearchDisplay search;
    boolean finished,building;
    final UUID match=UUID.randomUUID();
    final Map<UUID,Long> playTicks=new HashMap<>();
    final MatchSounds sounds=new MatchSounds();
    final Map<UUID,Honors.Motion> motion=new HashMap<>();
    private int minimum,maximum;
    final SpecialEvents events=new SpecialEvents();
    void eventItem(net.minecraft.server.level.ServerPlayer p,String key,long tick){
        var id=p.getUUID();
        if(game.retained!=null)game.retained.bags.computeIfAbsent(id,k->new RetainedPool.Bag()).give(RetainedPool.Kind.valueOf(key),true,tick);
        else if(game.pickups==null&&item(id).isEmpty())charges.put(id,key);
        SmallGame.live.display(p);
    }
    private boolean pvp;
    boolean timedCombat;
    int suddenRound(){
        var vars=targetRules.getAsJsonObject("variables");
        return vars!=null&&vars.has("sudden_round")?vars.get("sudden_round").getAsInt():0;
    }
    boolean pvp(){if(events.is(SpecialEvents.Kind.TRUCE))return false;return timedCombat?game!=null&&game.round()>=suddenRound():pvp;}
    String nextCombat(){return timedCombat?"on":pvp?"off":suddenRound()>0?"auto":"on";}
    String pvpLabel(){return timedCombat?"第"+suddenRound()+"轮绝杀开启":pvp?"允许":"禁止";}
    enum Floor {
        NONE("虚空"),GLASS("玻璃"),BEDROCK("基岩"),STONE("石头"),TRAPDOOR("活板门"),VINES("垂泪藤");
        final String label;
        Floor(String label){this.label=label;}
        Floor next(){return values()[(ordinal()+1)%values().length];}
    }
    Floor floor=Floor.NONE;
    int side(UUID id){
        if(game==null||!members.containsKey(id))return -1;
        if(teams!=null)return teams.index(id);
        if(game.territory!=null&&game.territory.teams>0)return game.territory.owner(id);
        if(game.targets!=null&&game.targets.teams())return game.targets.team(game.targets.seats.indexOf(id));
        return -1;
    }
    boolean allied(UUID a,UUID b){int n=side(a);return n>=0&&n==side(b);}
    boolean canFight(UUID from,UUID target){
        return pvp()&&!allied(from,target)&&(game==null||game.search==null)&&opening==null&&!from.equals(target)
            &&(game==null||game.ownership()==null||!game.ownership().holds(from))
            &&MatchItems.present(this,from)&&MatchItems.present(this,target);
    }
    void pvp(UUID id,boolean enabled){
        if(rolePlan!=null)throw new IllegalStateException("阵营比赛由规则判定命中");
        if(game!=null||building||finished||!id.equals(leader()))
            throw new IllegalStateException("仅首位在线成员可在建场前调整 PvP");
        timedCombat=false;pvp=enabled;
    }
    private final com.google.gson.JsonObject targetRules;
    private String grouping(Mode mode){
        var rules=targetRules;
        if(rules==null||!rules.has("targets"))return "individual";
        var spec=TargetMatch.spec(rules,mode==null?null:mode.id());
        return spec.has("grouping")?spec.get("grouping").getAsString():"individual";
    }
    private int baseMinimum(){if(rolePlan!=null)return Math.max(modeMin(selected),minimum);return switch(grouping(selected)){case "pairs"->Math.max(2,minimum);case "solo"->1;default->minimum;};}
    int teamCount;
    boolean practice;
    TeamRound teams;
    private boolean customTeams(Mode mode){
        if(rolePlan!=null||pack.scoreWin()||!grouping(mode).equals("individual")||targetRules==null||targetRules.has("search"))return false;
        if(mode!=null&&targetRules.has("modes"))for(var raw:targetRules.getAsJsonArray("modes")){
            var m=raw.getAsJsonObject();
            if(m.get("id").getAsString().equals(mode.id())&&m.has("territory")&&
                    m.getAsJsonObject("territory").get("teams").getAsInt()!=0)return false;
        }
        return true;
    }
    int minimum(){
        int floor=practice&&pack.soloTicks()>0&&rolePlan==null&&grouping(selected).equals("individual")
            &&!targetRules.has("search")&&(selected==null||selected.ownership()==null)?1:baseMinimum();
        return Math.max(series?Math.max(2,teamCount):teamCount,floor);
    }
    int nextTeamCount(){
        if(!customTeams(selected)||maximum()<2)return -1;
        return teamCount==0?2:teamCount>=Math.min(4,maximum())?0:teamCount+1;
    }
    void format(UUID id,int count,boolean training){
        requireHost(id);
        Social.require(count==0||!pack.arenaHas("plots")&&count>=2&&count<=4&&count<=maximum()&&customTeams(selected),
            "请选择 2–4 队或 off，须符合人数上限且不可覆盖独立阵营、单人或原生分队");
        if(count!=teamCount||practice!=training){
            teamCount=count;practice=training;ready.clear();
        }
    }
    int maximum(){return grouping(selected).equals("solo")?1:maximum;}
    boolean fixedSeats(){return grouping(selected).equals("solo");}
    void limits(UUID id,int min,int max,long now){
        validateLimits(id,min,max);
        minimum=min;maximum=max;
        evaluate(now);
    }
    void validateLimits(UUID id,int min,int max){
        if(game!=null||building||finished||!id.equals(leader()))
            throw new IllegalStateException("仅首位在线成员可在建场前调整人数");
        if(rolePlan!=null&&(min<modeMin(selected)||max>pack.max()))throw new IllegalArgumentException("身份模式人数越界");
        if(max<teamCount)throw new IllegalArgumentException("上限不能小于队伍数");
        if(pack.arenaHas("plots")&&(min<pack.min()||max>pack.max()))throw new IllegalArgumentException("建筑赛人数超出玩法范围");
        if(min<1||max>128||min>max||max<members.size())
            throw new IllegalArgumentException("人数须在 1–128 内，上限不能低于最低人数或已占席位");
        var arena=pack.data().getAsJsonObject("arena");
        if(arena.has("territory")&&(min<2||max>arena.getAsJsonObject("territory").getAsJsonArray("colors").size()))
            throw new IllegalArgumentException("领地模式至少两人且不能超出色板");
        if(pack.searchPool()&&(min<pack.min()||max>pack.max()))throw new IllegalArgumentException("人数超出地图出生点范围");
        if(pack.ruleHas("search")&&min<2)throw new IllegalArgumentException("阵营至少需两人");
        if(arena.has("landing")&&arena.getAsJsonObject("landing").has("seatSeals")
                &&max>arena.getAsJsonObject("landing").getAsJsonArray("seatSeals").size())
            throw new IllegalArgumentException("人数超过封格材质数量");
        if((arena.has("landing")||pack.max()==32)&&max>32)throw new IllegalArgumentException("该玩法最多32人");
        if(arena.has("islands")&&max>arena.getAsJsonArray("islands").size())throw new IllegalArgumentException("独立柱体布局不足");
        if(!pack.searchPool()&&arena.has("enclosure") && max>arena.getAsJsonObject("enclosure").getAsJsonArray("starts").size())
            throw new IllegalArgumentException("封闭场地出生点不足，请降低上限");
        if(grouping(selected).equals("pairs")&&max<2)throw new IllegalArgumentException("两队模式至少需要两人");
        if(max>pack.max()&&max>16){
            int radius=ArenaGeometry.radius(arena,pack.max());
            if(radius==0)radius=arena.get("size").getAsInt()/2;
            int margin=arena.has("innerMargin")?arena.get("innerMargin").getAsInt():0;
            if(ArenaGeometry.count(radius-margin)<max)
                throw new IllegalArgumentException("场地可用出生点不足，请降低上限");
        }
    }
    Room(Pack pack,int slot){
        this.pack=pack;targetRules=pack.data().getAsJsonObject("rules");minimum=pack.min();maximum=pack.max();this.slot=slot;key=pack.id()+":"+slot;
        rolePlan=pack.mapped()&&!pack.searchPool()?RolePlan.read(pack):null;
        mapPolicy=pack.searchPool()?SearchMatch.policy(pack):rolePlan==null?null:rolePlan.maps();
        profiles=TargetProfiles.read(targetRules);
        if(profiles!=null)profile=profiles.choices().get(profiles.initial());
        modes=modes(pack);timedCombat=suddenRound()>0;
        selected=modes.isEmpty()?null:modes.getFirst();
    }
    Room nextRound(Pack current){
        if(current==null||!pack.hash().equals(current.hash()))return null;
        Room next=new Room(current,slot);
        next.continuation=true;next.automatic=false;next.waitingSince=waitingSince;
        next.minimum=minimum;
        next.maximum=maximum;
        next.events.settings.copy(events.settings);next.pvp=pvp;next.timedCombat=timedCombat;next.floor=floor;
        next.teamCount=teamCount;next.practice=practice;
        next.audience=audience;next.late=late;next.prepareTicks=prepareTicks;next.hostClock=hostClock;next.supplySeconds=supplySeconds;
        next.excluded.addAll(excluded);
        if(restricted())next.door=newCode();
        if(profile!=null)next.profile=next.profiles.choices().get(profile.id());
        if(selected!=null)next.selected=next.modes.get(modes.indexOf(selected));
        return next;
    }

    static List<Mode> modes(Pack pack){
        var rules=pack.data().getAsJsonObject("rules");
        if(rules.has("guess")){
            var list=new ArrayList<Mode>();
            for(var raw:rules.getAsJsonObject("guess").getAsJsonArray("modes")){
                var m=raw.getAsJsonObject();
                list.add(new Mode("guess"+list.size(),m.get("name").getAsString(),
                    "每轮建造 "+m.get("seconds").getAsInt()+" 秒 · 聊天输入答案",0,1,0,List.of(),0,List.of(),null,null));
            }
            return List.copyOf(list);
        }
        var array=pack.data().getAsJsonObject("rules").getAsJsonArray("modes");
        if(array==null)return List.of();
        var result=new ArrayList<Mode>();
        for(var entry:array){
            var mode=entry.getAsJsonObject();
            var grant=mode.getAsJsonObject("grant");
            int interval=grant!=null&&grant.has("intervalTicks")?grant.get("intervalTicks").getAsInt():0;
            var stages=new ArrayList<Stage>();
            if(mode.has("sparseStages"))for(var raw:mode.getAsJsonArray("sparseStages")){
                var stage=raw.getAsJsonObject();
                stages.add(new Stage(stage.get("from").getAsInt(),stage.get("safeCells").getAsInt(),
                    stage.has("minDistanceTenths")?stage.get("minDistanceTenths").getAsInt():0));
            }
            result.add(new Mode(mode.get("id").getAsString(),mode.get("label").getAsString(),
                mode.has("description")?mode.get("description").getAsString():pack.description(),
                grant==null||interval>0?0:grant.get("from").getAsInt(),
                grant!=null&&grant.has("every")?grant.get("every").getAsInt():1,interval,
                interval==0?List.of():grant.getAsJsonArray("pool").asList().stream().map(v->v.getAsString()).toList(),
                grant!=null&&grant.has("repeatFrom")?grant.get("repeatFrom").getAsInt():0,
                List.copyOf(stages),Loadout.parse(mode.getAsJsonObject("loadout")),mode.getAsJsonObject("ownership")));
        }
        return List.copyOf(result);
    }
    String modeLabel(){return (practice?"练习 · ":"")+(selected==null?pack.mode():selected.label())+(teamCount==0?"":" · "+teamCount+" 队");}
    Mode selectedMode(){return selected;}
    private UUID appointed;
    private String door="";
    private final Map<UUID,Long> invites=new HashMap<>(),attempts=new HashMap<>();
    private final Set<UUID> excluded=new HashSet<>();
    boolean audience=true,late=true;
    static final int PUBLIC_WAIT=140,FULL_WAIT=60;
    int prepareTicks=PUBLIC_WAIT;
    boolean hostClock;
    int supplySeconds=5;
    long waitingDeadline(long now){
        if(finished||returnAt!=0||contest!=null)return 0;
        if(bufferUntil>now)return bufferUntil;
        if(game==null&&ballot!=null)return Math.max(0,ballot.deadline);
        if(building&&copy!=null&&!skyWait)return 0;
        return countdown>now?countdown:0;
    }
    int preparation(){
        if(rolePlan!=null)return rolePlan.clock().prepare();
        if(hostClock||prepareTicks!=PUBLIC_WAIT)return prepareTicks;
        if(restricted()||practice)return Arenas.PREPARE;
        return members.size()==maximum()?FULL_WAIT:PUBLIC_WAIT;
    }
    void fieldReady(long now){
        sceneReady=true;
        // Never count down the last three seconds before the arena is safe.
        if(rolePlan==null)countdown=Math.max(countdown,now+FULL_WAIT);
    }
    boolean restricted(){return !door.isEmpty();}
    // Only the server's reconnect index can prove prior admission to this exact round.
    boolean resumeWatch(UUID id){return liveMatch()&&audience&&late&&!excluded.contains(id);}
    boolean permits(UUID id,long now,boolean watch){
        return (!series||watch||members.containsKey(id))&&(contest==null||watch&&watchable())&&!excluded.contains(id)&&(!watch||audience&&late)
            &&(!restricted()||members.containsKey(id)||invites.getOrDefault(id,-1L)>now);
    }
    void requireHost(UUID id){
        Social.require(!series,"派对比赛由房间自动管理");
        Social.require(id.equals(leader())&&game==null&&!building&&!finished&&countdown==0,"仅房主可在准备阶段操作");
    }
    void host(UUID id,UUID other){
        requireHost(id);
        Social.require(members.containsKey(other)&&!offline.containsKey(other),"请选择在线房员");
        appointed=other;
    }
    private static String newCode(){return Integer.toString(10000000+new java.security.SecureRandom().nextInt(90000000));}
    void privacy(UUID id,boolean closed){
        requireHost(id);
        door=closed?newCode():"";
        invites.clear();attempts.clear();
    }
    String code(UUID id){requireHost(id);return door;}
    void invite(UUID id,UUID other,long now){
        requireHost(id);
        invites.values().removeIf(t->t<=now);
        Social.require(invites.size()<128,"邀请已满");
        excluded.remove(other);invites.put(other,now+1200);
    }
    void exclude(UUID id,UUID other){
        requireHost(id);
        Social.require(!id.equals(other)&&members.containsKey(other)&&excluded.size()<128,"请选择其他房员或重新创建房间");
        excluded.add(other);invites.remove(other);
    }
    void unlock(UUID id,String value,long now){
        attempts.values().removeIf(t->t<=now);invites.values().removeIf(t->t<=now);
        Social.require(restricted()&&!attempts.containsKey(id)&&attempts.size()<128,"无需口令或请稍后再试");
        attempts.put(id,now+60);
        Social.require(door.equals(value)&&!excluded.contains(id)&&invites.size()<128,"口令错误或不可加入");
        invites.put(id,now+1200);
    }
    void force(UUID id,long now){
        requireHost(id);
        Social.require(members.size()>=minimum()&&members.size()<=maximum()&&offline.isEmpty(),"人数不足或有人离线");
        Social.require(!continuation||ready.containsAll(members.keySet()),"续局需全员准备");
        bufferUntil=0;ready.addAll(members.keySet());evaluate(now);
    }
    UUID leader(){
        if(appointed!=null&&members.containsKey(appointed)&&!offline.containsKey(appointed))return appointed;
        for(UUID id:members.keySet())if(!offline.containsKey(id))return id;
        return null;
    }
    boolean supports(Mode mode){
        if(modeMin(mode)>maximum||teamCount>0&&!customTeams(mode))return false;
        return switch(grouping(mode)){
            case "solo"->members.size()<=1;
            case "pairs"->maximum>=2;
            default->true;
        };
    }
    Mode nextMode(){
        if(selected==null || modes.size()<2)return null;
        int at=modes.indexOf(selected);
        for(int offset=1;offset<modes.size();offset++){
            var next=modes.get((at+offset)%modes.size());
            if(supports(next))return next;
        }
        return null;
    }
    void selectMode(UUID id,String mode){
        if(game!=null||building||finished)throw new IllegalStateException("开局后不能更改模式");
        if(!id.equals(leader()))throw new IllegalStateException("只有首位在线成员可以更改模式");
        Mode next=modes.stream().filter(m->m.id().equals(mode)).findFirst()
            .orElseThrow(()->new IllegalArgumentException("当前房间没有这个模式"));
        if(selected==next)return;
        if(teamCount>0&&!customTeams(next))throw new IllegalArgumentException("请先 /sg host teams off");
        if(modeMin(next)>maximum)throw new IllegalArgumentException("上限低于模式所需人数");
        if(grouping(next).equals("solo")&&members.size()>1)throw new IllegalArgumentException("单人模式仅允许一人");
        if(grouping(next).equals("pairs")&&maximum<2)throw new IllegalArgumentException("两队模式至少需要两人");
        selected=next;
    }
    private boolean kitGrant;
    private void give(UUID id,String item){
        charges.put(id,item);
        kitGrant=true;
    }
    String skill(UUID id,String key,long tick){
        if(!liveMatch()||safeUntil>0||!MatchItems.present(this,id)||game.kit==null)return "当前不可使用技能";
        var kit=game.kit;
        if(key.isEmpty())return "个人积分 "+kit.points(id)+" · /sg skill 技能名 · "+String.join("、",kit.skills());
        if(!kit.skills().contains(key))return "未知技能";
        long elapsed=tick-start;
        if(!kit.use(id,key,elapsed,this::give))return "冷却剩余 "+Math.ceilDiv(kit.remaining(id,key,elapsed),20)+" 秒";
        return "已使用 "+key+" · 个人积分 "+kit.points(id);
    }
    void grantItems(){grantItems(start);}
    boolean grantItems(long now){
        if(game==null||finished||game.done()){charges.clear();notices.clear();belts.clear();return false;}
        if(building)return false;
        if(game.kit!=null){
            game.runKit(now);
            boolean issued=kitGrant;kitGrant=false;
            return issued;
        }
        if(selected==null)return false;
        if(!belts.isEmpty())belts.keySet().removeIf(id->!game.alive(id));
        if(!charges.isEmpty())charges.keySet().removeIf(id->!game.alive(id));
        if(selected.intervalTicks()>0){
            long period=(now-start)/selected.intervalTicks();
            if(period<=lastPeriod)return false;
            lastPeriod=period;
            notices.clear();
            charges.clear();
            var pool=selected.pool();
            var random=java.util.concurrent.ThreadLocalRandom.current();
            for(UUID id:members.keySet())if(MatchItems.present(this,id)){
                String item=pool.get(random.nextInt(pool.size()));
                charges.put(id,item);
                notices.put(id,item);
            }
            return true;
        }
        if(selected.from()==0)return false;
        int round=game.round();
        if(round<=lastRound)return false;
        lastRound=round;
        if(!selected.grants(round))return false;
        for(UUID id:members.keySet())
            if(MatchItems.present(this,id))charges.put(id,"knockback_snowball");
        return true;
    }
    int grantInterval(UUID id){
        if(game!=null&&game.retained!=null)return game.retained.plan.grant();
        if(supplies!=null&&game.board().pillars())return supplySeconds*20;
        if(supplies!=null)return game.supply.phase(supplies.clock(id).last).interval();
        return selected==null?0:selected.intervalTicks();
    }
    long nextGrant(UUID id){
        if(game!=null&&game.retained!=null&&MatchItems.present(this,id)){
            int period=grantInterval(id);
            return start+(Math.max(0,game.retained.last-start)/period+1)*period;
        }
        if(supplies!=null&&MatchItems.present(this,id))return start+supplies.clock(id).due;
        if(selected==null||selected.intervalTicks()==0||!MatchItems.present(this,id))return 0;
        return start+(lastPeriod+1)*selected.intervalTicks();
    }
    String grantNotice(UUID id,long now){
        if(game!=null&&game.retained!=null){
            var b=game.retained.bags.get(id);
            return b==null||now>=b.until?"":b.notice;
        }
        if(supplies!=null&&MatchItems.present(this,id))return supplies.notice(id,now);
        String kind=notices.get(id);
        if(kind==null||!MatchItems.present(this,id))return "";
        long elapsed=now-start-lastPeriod*selected.intervalTicks();
        if(elapsed<0||elapsed>=40)return "";
        return "获得道具 · "+("double_jump_feather".equals(kind)?"二段跳羽毛":"击退雪球");
    }
    boolean hasLoadout(){return selected!=null&&selected.loadout()!=null;}
    Loadout.Belt belt(UUID id){return MatchItems.present(this,id)?belts.get(id):null;}
    boolean isTool(UUID id,int slot){
        var belt=belt(id);
        return belt!=null && slot==belt.spec.toolSlot()-1;
    }
    void harvested(UUID id){
        var belt=belt(id);
        if(belt!=null){belt.harvest();if(events.is(SpecialEvents.Kind.HARVEST))belt.harvest();}
    }
    void offlineItems(UUID id){
        if(game!=null&&game.pickups!=null)game.pickups.remove(id);
        var belt=belts.get(id);
        if(belt!=null)belt.clear();
        if(selected!=null&&selected.intervalTicks()>0)charges.remove(id);
        notices.remove(id);
    }
    boolean hasItem(UUID id){
        var belt=belt(id);
        return belt!=null?belt.total()>0:!item(id).isEmpty();
    }
    String item(UUID id){
        if(game!=null&&game.pickups!=null)return MatchItems.present(this,id)?game.pickups.item(id):"";
        return MatchItems.present(this,id)?charges.getOrDefault(id,""):"";
    }
    boolean consumeItem(UUID id,long tick){
        if(item(id).isEmpty()||tick<=consumed.getOrDefault(id,Long.MIN_VALUE))return false;
        if(selected!=null&&selected.intervalTicks()>0&&tick<start+lastPeriod*selected.intervalTicks())return false;
        charges.remove(id);consumed.put(id,tick);
        return true;
    }
    String unavailable(Pack current){
        if(returnAt!=0)return "结算中";
        if(current==null)return "已停用";
        if(!current.hash().equals(pack.hash()))return "旧版房间";
        if(opening!=null)return opening.hovering()?"等待释放":"地图预览中";
        if(skyWait)return "地图上方准备中";
        if(building)return "赛前准备中";
        if(game!=null||contest!=null)return "比赛中";
        if(members.size()>=maximum())return "已满";
        return "";
    }
    void add(UUID id,String name,Pack current){
        String reason=unavailable(current);
        if(!reason.isEmpty())throw new IllegalStateException(reason);
        if(members.putIfAbsent(id,name)!=null)throw new IllegalStateException("已占座");
        countdown=0;ballot=null;votingMaps=null;
        if(autoReady())ready.add(id);
    }
    void resumeReady(UUID id,long now){
        if(autoReady()&&game==null&&members.containsKey(id))ready(id,true,now);
    }
    boolean needsReady(UUID id){
        return game==null&&contest==null&&!building&&!finished&&returnAt==0&&countdown==0&&ballot==null
            &&members.containsKey(id)&&!offline.containsKey(id)&&!ready.contains(id);
    }
    void ready(UUID id,boolean yes,long now){
        if(game!=null||!members.containsKey(id))throw new IllegalStateException("当前阶段无法准备");
        if(yes)ready.add(id);else {ready.remove(id);automatic=false;}
        evaluate(now);
    }
    long bufferUntil,safeUntil;
    void resetBuffer(long now){
        if(continuation&&game==null){bufferUntil=now+300;evaluate(now);}
    }
    void evaluate(long now){
        if(bufferUntil>now){countdown=0;ballot=null;votingMaps=null;return;}
        if(members.size()<minimum()||members.size()>maximum()||ready.size()!=members.size()||!offline.isEmpty())countdown=0;
        else if(countdown==0)countdown=now+preparation();
        else if(mapPolicy==null)countdown=Math.min(countdown,now+preparation());
        if(countdown==0){ballot=null;votingMaps=null;}
    }
    void remove(UUID id,long now){
        preferences.remove(id);
        if(projection!=null)projection.detach(id);
        if(game!=null&&game.pickups!=null)game.pickups.remove(id);
        belts.remove(id);charges.remove(id);consumed.remove(id);notices.remove(id);
        if(id.equals(appointed))appointed=null;
        probabilitySince.remove(id);
        members.remove(id);ready.remove(id);offline.remove(id);suspended.remove(id);
        if(game==null){
            evaluate(now);
            if(ballot!=null&&ballot.withdraw(id))voters=Set.copyOf(members.keySet());
        }else if(!building)game.quit(id,now);
    }
    String previousFootprint;
    void begin(long now){begin(now,null);}
    void begin(long now,SceneRules rules){begin(now,rules,List::of);}
    void begin(long now,SceneRules rules,java.util.function.Function<UUID,List<UUID>> parties){
        evaluate(now);
        if(countdown==0||game!=null)throw new IllegalStateException("开局条件变化");
        if(mapPolicy!=null&&copy==null)throw new IllegalStateException("未锁定地图副本");
        start=now;game=rolePlan!=null?new Game(this,now):new Game(pack,List.copyOf(members.keySet()),now,match.getLeastSignificantBits(),selected,profile,
            (i,p)->rules==null?p:rules.spawn(pack.id(),slot,i,p),previousFootprint,copy);
        if(teamCount>0){
            teams=new TeamRound(members.keySet(),teamCount,parties,match.getMostSignificantBits());
            game.teams=teams;
        }
        game.eventsRuntime=events;
        if(game.roles!=null)game.roles.randomEvents=events;
        if(game.ownership()!=null)game.ownership().randomEvents=events;
        if(game.targets!=null)game.targets.randomEvents=events;
        if(game.zones!=null)game.zones.randomEvents=events;
        if(game.landing!=null)game.landing.round.randomEvents=events;
        if(game.search!=null)game.search.round.randomEvents=events;
        if(game.territory!=null)game.territory.randomEvents=events;
        if(game.kit!=null)game.bindKit(id->MatchItems.present(this,id),this::give);
        if(hasLoadout())for(UUID id:members.keySet())belts.put(id,new Loadout.Belt(selected.loadout()));
    }
    Career.Entry departure(UUID id){
        if(game==null||building||returnAt!=0||!members.containsKey(id))return null;
        boolean eliminated=out(id);
        return new Career.Entry(id,members.get(id),eliminated?"已淘汰":"退出",playTicks.getOrDefault(id,0L),
            eliminated?"淘汰后离房 · "+game.rankingPoints(id)+" 分":"提前离场");
    }
    // A locked roster cannot be shortened in place: teams, spawn indices and roles depend on it.
    Room restartPreparation(long now){
        if(!building||game==null||finished||members.isEmpty())throw new IllegalStateException("无法重新准备");
        var cleanup=new Room(pack,slot);
        cleanup.copy=copy;cleanup.finished=true;
        building=false;sceneReady=false;skyWait=false;opening=null;matchLevel=null;
        game=null;teams=null;start=0;countdown=0;shiftX=shiftZ=0;
        belts.clear();charges.clear();consumed.clear();notices.clear();items.clear();
        ballot=null;votingMaps=null;weights=Map.of();
        evaluate(now);
        retryMap=countdown==0?null:copy;
        copy=null;
        return cleanup;
    }
    // Only before the first teleport. A separate job drains the partial field.
    Room cancelMapBuild(){
        if(copy==null||!building||opening!=null||matchLevel!=null||finished||game==null)
            throw new IllegalStateException("不在副本建场阶段");
        ready.clear();
        return restartPreparation(0);
    }
    boolean finish(){
        if(finished)return false;
        if(game!=null&&game.retained!=null)game.retained.clear();
        if(game!=null&&game.pickups!=null)game.pickups.clear();
        if(game!=null)game.clearZones();
        projection=null;
        belts.clear();charges.clear();consumed.clear();notices.clear();items.clear();matchLevel=null;
        finished=true;return true;
    }
}
