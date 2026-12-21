package io.github.jiaotianjian67.smallgame;
import io.github.jiaotianjian67.smallgame.CaptureRound.*;
import java.nio.file.*;
import java.util.*;

final class CombinedCheck {
 static final List<String> ids=List.of("wolf","cat","fox","fish","chicken");
 static final List<String> keys=List.of("normal","baby","fast","gold","rainbow","lucky","ice","bomb","giant");
 static final String[] names={"NChacker","萧沄","茂茂","老咸鱼","涩口涩口"}, labels={"NChacker汪","萧沄喵","茂茂狐","老咸鱼","涩口涩口"};
 static final String[] prefix={"","幼年 ","极速 ","黄金 ","彩虹 ","幸运 ","冰冻 ","炸弹 ","巨型 "};
 static final String[] cats="tabby ragdoll siamese red calico jellie white all_black persian".split(" ");
 static final String[] fish="cod salmon salmon tropical_fish tropical_fish pufferfish cod pufferfish salmon".split(" ");
 static final String[] chicken="warm temperate cold warm temperate warm cold temperate cold".split(" ");
 static final int[] colors={-1,0xff99ba,0x00c8be,0xffd020,0xff28dc,0x50db38,0x99daff,0xe32a22,0x783cc5};
 static final Set<String> seen=new HashSet<>();
 static int spawns,effects,debuffs,kicks;
 static class Field implements World,CaptureTools.Area {
  final Map<UUID,Integer> live=new LinkedHashMap<>();
  final Map<UUID,Integer> kinds=new HashMap<>();
  final Set<UUID> sent=new HashSet<>();
  final BitSet sounds=new BitSet();
  int seat,now,pushes,statuses,audio;
  public List<Request> near(int i){return live.keySet().stream().limit(5).map(id->new Request(i,id,Button.NET,true,true,1)).toList();}
  public Set<Integer> victims(UUID id){throw new AssertionError("unexpected collateral");}
  public void freeze(UUID id,int until){throw new AssertionError();}
  public void push(UUID id,int i){assert i==seat&&kinds.get(id)==7; pushes++;}
  public void feedback(UUID id,int i,String theme){
   if(WolfTargets.firstSound(sounds,i))audio++;
   assert i==seat&&sent.add(id)&&!live.containsKey(id)&&keys.get(kinds.get(id)).equals(theme);
  }
  public void status(int i,TargetMatch.Status s){
   assert i==seat&&s.ticks()==40&&s.slowPercent()==40;
   var state=new WolfTargets.Condition();
   state.add(now,s);
   assert s.damage()==(s.kind().equals("fire")?4:2);
   assert state.drain(20)==20-s.damage()&&state.drain(20)==20;
   assert state.slow(now+39)==40&&state.slow(now+40)==0;
   state.add(now,s);assert state.drain(1)==1;
   state.add(now,s);assert state.drain(2)==1;
   statuses++;
  }
  final int species;
  Field(int s){species=s;}
  public void begin(int t){sounds.clear();live.values().removeIf(end->end<=t);}
  public boolean remove(UUID id){return live.remove(id)!=null;}
  public boolean present(UUID id){return live.containsKey(id);}
  public UUID spawn(Spawn s,int end){
   var look=s.look();
   int n=Arrays.asList(prefix).indexOf(s.name().substring(0,s.name().length()-names[species].length()));
   assert n>=0 && s.name().equals(prefix[n]+names[species]) && s.name().equals(look.name());
   assert look.entity().equals("minecraft:"+ids.get(species));
   String v=species==3?fish[n]:species==4?chicken[n]:species==0?"":species==1?cats[n]:Set.of(1,4,6,8).contains(n)?"snow":"red";
   assert look.variant().equals(v) && look.color()==(species==4&&n==0?0xffdd33:species>=2?colors[n]:-1);
   assert look.particle()==(species==4||species>=2&&n!=0) && s.armorColor()==(species==0?colors[n]:-1);
   assert s.agile() && s.baby()==(n==1) && s.required()==(n==8?5:1);
   seen.add(s.name());
   var id=new UUID(8,++spawns);
   kinds.put(id,n);live.put(id,end);
   return id;
  }
 }
 static void reject(Runnable task){
  try{task.run();throw new AssertionError("accepted invalid selection");}
  catch(IllegalArgumentException|IllegalStateException expected){}
 }
 static List<Integer> play(TargetMatch match,int species,boolean solo){
  var w=new Field(species);
  match.tools.area=w;
  var online=solo?Set.of(0):Set.of(0,1);
  for(int t=0;t<=1800;t++){
   w.now=t;w.seat=(t/6)%online.size();
   if(t%6==1&&!w.live.isEmpty())match.offer(new Request((t/6)%online.size(),w.live.keySet().iterator().next(),Button.ATTACK,true,true,4));
   int old=match.personal[w.seat],count=match.captures[w.seat],hits=match.contributions[w.seat];
   int emitted=w.sent.size();
   match.tick(t,online,w);
   assert match.captures[w.seat]-count==w.sent.size()-emitted;
   if(match.contributions[w.seat]>hits){
    int delta=match.personal[w.seat]-old;
    String line=match.feedback(match.seats.get(w.seat),t);
    assert line.equals((delta>0?"§a+"+delta:delta<0?"§c"+delta:"§70")+" 分"):line;
    assert match.feedback(match.seats.get(w.seat),t+20).isEmpty();
   }
   String msg=match.notice(t);
   if(msg.contains("稀有目标出现"))assert msg.contains(names[species]):msg;
  }
  assert w.live.isEmpty();
  effects+=w.sent.size();debuffs+=w.statuses;kicks+=w.pushes;
  return List.of(match.captures[0],match.personal[0]);
 }
 public static void main(String[] args)throws Exception{
  var loader=new Packs(Path.of("."));
  String status=loader.reload();
  var pack=loader.all().get("doghunt");
  assert pack!=null && pack.hash().equalsIgnoreCase(args[1]):status;
  var a=new UUID(0,1);var b=new UUID(0,2);
  var other=new Room(pack,2);
  int combos=0;
  for(var mode:Room.modes(pack)){
   boolean solo=mode.id().equals("solo");
   var players=solo?List.of(a):List.of(a,b);
   var controls=new HashMap<Integer,List<Integer>>();
   for(int s=0;s<ids.size();s++){
    var r=new Room(pack,1);
    r.add(a,"A",pack);
    assert r.profile().id().equals("wolf");
    String key=ids.get(s);
    reject(()->r.selectProfile(a,"unknown",1));
    r.selectProfile(a,key,2);
    reject(()->r.selectProfile(a,"wolf",2));
    r.selectMode(a,mode.id());
    assert r.profile().id().equals(key);
    if(!solo){
     r.add(b,"B",pack);
     reject(()->r.selectProfile(b,"fox",3));
    }
    r.ready(a,true,10);
    r.selectProfile(a,ids.get((s+1)%ids.size()),11);
    assert r.ready.contains(a);
    r.selectProfile(a,key,12);
    if(!solo)r.ready(b,true,13);
    assert r.selectedMode().id().equals(mode.id()) && r.profile().label().equals(labels[s]);
    r.begin(r.countdown);
    reject(()->r.selectProfile(a,"cat",200));
    assert other.profile().id().equals("wolf");
    play(r.game.targets,s,solo);
    r.finish();
    for(int seed=0;seed<8;seed++){
     var result=play(new Game(pack,players,0,seed,mode,r.profiles.choices().get(key)).targets,s,solo);
     if(s==0)controls.put(seed,result);
     else assert controls.get(seed).equals(result):mode.id()+key;
    }
    combos++;
   }
  }
  System.out.println("combinations="+combos+" looks="+seen.size()+" spawns="+spawns);
  System.out.println("feedback="+effects+" self="+debuffs+" pushes="+kicks);
  assert debuffs>kicks&&kicks>0;
  assert combos==25 && seen.size()==45;
  var path=Path.of("packs/doghunt.zip");
  var party=Room.modes(pack).get(1);
  var pinned=new Game(pack,List.of(a,b),0,123,party,other.profiles.choices().get("fish")).targets;
  Files.copy(Path.of("previous.zip"),path,StandardCopyOption.REPLACE_EXISTING);
  String report=loader.reload();
  var independent=loader.all().get("doghunt");
  assert independent.version().equals("1.3.0") && new Room(independent,1).profiles.choices().size()==3:report;
  play(pinned,3,false);
  var standalone=new Game(pack,List.of(a,b),0,1,party).targets;
  var templates=standalone.settings.templates();
  var rng=new Random(176);
  int gifts=0;
  for(int i=0;i<512;i++){
   standalone.tools.held[0]=null;
   int score=standalone.tools.reward(standalone,1,new Contribution(0,a,1,true),templates.get(5),Set.of(0,1),new int[2],rng);
   assert score>=2 && score<=5;
   if(standalone.tools.held[0]!=null)gifts++;
  }
  var sound=new BitSet();
  assert WolfTargets.firstSound(sound,0)&&!WolfTargets.firstSound(sound,0)&&WolfTargets.firstSound(sound,1);
  sound.clear();
  assert WolfTargets.firstSound(sound,0);
  assert gifts>0&&gifts<512;
  Files.copy(Path.of("bad.zip"),path,StandardCopyOption.REPLACE_EXISTING);
  report=loader.reload();
  assert report.contains("失败 1")&&loader.all().get("doghunt").hash().equals(independent.hash()):report;
  Files.copy(Path.of("town.zip"),path,StandardCopyOption.REPLACE_EXISTING);
  loader.reload();
  assert loader.all().get("doghunt").hash().equals(pack.hash());
  int pairs=0;
  for(int seed=0;seed<1500&&pairs<10;seed++){
   var m=new Game(pack,List.of(a,b),0,seed,party,other.profiles.choices().get("cat")).targets;
   var w=new Field(1);
   m.tools.area=w;
   m.tick(0,Set.of(0,1),w);
   if(!w.kinds.containsValue(6)||!w.kinds.containsValue(7))continue;
   m.tools.held[0]=CaptureTools.Item.NET;
   m.tools.use(0);
   m.tools.until[0][CaptureTools.Item.DOUBLE.ordinal()]=120;
   int expected=0;
   for(int n:w.kinds.values())expected+=new int[]{2,4,6,20,10,0,-2,-3,4}[n];
   m.tick(1,Set.of(0,1),w);
   assert w.statuses>=2&&w.pushes>=1&&w.sent.size()==4 && w.audio==1;
   assert m.personal[1]==0&&m.feedback(b,1).isEmpty();
   if(!w.kinds.containsValue(5)){
    assert m.personal[0]==Math.max(0,expected);
    pairs++;
   }
  }
  assert pairs>0;
  System.out.println("lucky gifts="+gifts+"/512 net ice+bomb="+pairs+" pinned and rollback PASS");
 }
}
