package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
/** Offline compatibility matrix. Only run on a private copy of the archives. */
class ReadyMatrix {
 public static void main(String[] args)throws Exception {
  var packs=new Packs(Path.of("fixture"));packs.reload();assert packs.all().size()==Integer.parseInt(args[0]);
  int cases=0,formats=0;
  for(var pack:packs.all().values()){
      if(pack.mapped()){
          for(int n=pack.min();n<=pack.max();n++){
              var room=new Room(pack,1);
              var leader=new UUID(0,1);
              for(int i=1;i<=n;i++)room.add(new UUID(0,i),"T"+i,pack);
              for(var mode:room.modes){
                  if(!room.supports(mode))continue;
                  room.selectMode(leader,mode.id());
                  for(var id:room.members.keySet())room.ready(id,true,1);
                  if(n<room.minimum()){assert room.countdown==0;continue;}
                  assert room.countdown>0;
                  var view=Pages.readySidebar(room,2);
                  assert Frames.decode(null,Frames.encode(null,view,true)).view().equals(view);
                  cases++;
              }
          }
          System.out.println(pack.id()+" mapped ready/frame PASS (map start checked separately)");
          continue;
      }
      if(args.length>1&&args[1].equals("formats"))formats+=verifyFormats(pack);
      var arena=pack.data().getAsJsonObject("arena");
      boolean limited=arena.has("enclosure")||arena.has("islands")||arena.has("landing")||arena.has("territory");
      boolean search=pack.data().getAsJsonObject("rules").has("search");
      int min=search||arena.has("territory")?2:1;
      for(int n:limited?new int[]{min,Math.max(2,min+1),8,16}:new int[]{1,17,64,128}){
    var b=new Room(pack,1);
    var lead=new UUID(1,1);
    b.add(lead,"T1",pack);
    if(limited){
        try{b.limits(lead,min,17,0);throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    b.limits(lead,min,limited?16:128,0);
    for(int i=2;i<=n;i++)b.add(new UUID(1,i),"T"+i,pack);
    for(var id:b.members.keySet())b.ready(id,true,1);
    var f=new ArrayList<Field>();var btn=new ArrayList<Button>();Pages.preparation(b,lead,f,btn,true);
    var v=new View("k","room",pack.name(),f,btn,1,0,0);
    assert Frames.decode(null,Frames.encode(null,v,true)).view().equals(v);
    b.begin(b.countdown);
    var board=b.game.board();var used=new HashSet<Pos>();
    for(int i=0;i<n;i++){
      Pos pos=ArenaGeometry.spawn(board,i,n);assert used.add(pos)&&board.cells().containsKey(pos):pack.id()+" "+n;
    }
    b.game.tick(b.start+1,Map.of(),null);
    assert !b.game.done()&&b.game.winner()==null;
   }
   System.out.println(pack.id()+(limited?" "+min+"/"+Math.max(2,min+1)+"/8/16 and rejection at 17":" 1/17/64/128")+" ready/frame/start/spawn/tick PASS");
   for(int size=pack.min();size<=pack.max();size++){
    var r=new Room(pack,1);
    for(int i=1;i<=size;i++)r.add(new UUID(0,i),"Test"+i,pack);
    var leader=r.leader();
    var modes=new ArrayList<>(r.modes);
    if(modes.isEmpty())modes.add(null);
    for(var mode:modes){
     if(mode!=null && !r.supports(mode)){
         try{r.selectMode(leader,mode.id());throw new AssertionError();}catch(IllegalArgumentException expected){}
         continue;
     }
     if(mode!=null)r.selectMode(leader,mode.id());
     if(size<r.minimum()){
         for(var id:r.members.keySet())r.ready(id,true,1);
         assert r.countdown==0;
         continue;
     }
     for(var id:r.members.keySet())r.ready(id,true,1);
     assert r.countdown>0;
     Frames.State state=null;List<Button> prior=null;
     for(boolean yes:new boolean[]{true,false}){
      r.ready(leader,yes,2);
      assert (r.countdown>0)==yes;
      var fields=new ArrayList<Field>();var buttons=new ArrayList<Button>();
      Pages.preparation(r,leader,fields,buttons,true);
      int extra=r.profile()==null?0:1;
      assert fields.size()==size+6+extra;
      assert fields.stream().filter(f->f.id().equals("species")&&f.value().equals(r.profile().label())).count()==extra;
      var option=r.nextProfile();
      assert buttons.stream().filter(b->b.action().startsWith("species ")).count()==(option==null?0:1);
      if(option!=null&&size>1){
       var guest=new ArrayList<Button>();
       Pages.preparation(r,new UUID(0,2),new ArrayList<>(),guest,true);
       assert guest.stream().noneMatch(b->b.action().startsWith("species "));
      }
      assert fields.get(3).id().equals("pvp")&&fields.get(3).value().equals("禁止");
      assert buttons.stream().filter(b->b.action().equals("pvp on")).count()==1;
      long due=r.countdown;
      r.pvp(leader,true);
      assert Pages.readyCard(r,2).fields().get(4).value().equals("允许")&&r.countdown==due;
      r.pvp(leader,false);
      assert buttons.stream().filter(b->b.action().startsWith("mode ")).count()==(r.modes.size()>1?1:0);
      assert buttons.stream().filter(b->b.action().startsWith("limits ")).count()>0;
      for(var b:buttons)if(b.action().startsWith("limits ")){
       var parts=b.action().split(" ");
       int lo=Integer.parseInt(parts[1]),hi=Integer.parseInt(parts[2]);
       assert lo>=pack.min()&&hi<=pack.max()&&lo<=hi&&hi>=size;
      }
      var saved=Set.copyOf(r.ready);long timer=r.countdown;
      if(mode!=null){
       for(var m:r.modes)if(r.supports(m))r.selectMode(leader,m.id());
       r.selectMode(leader,mode.id());
       assert r.ready.equals(saved)&&r.countdown==timer;
      }
      r.limits(leader,size,size,2);
      assert r.unavailable(pack).equals("已满")&&r.countdown==timer&&r.ready.equals(saved);
      r.limits(leader,pack.min(),pack.max(),2);
      var side=Pages.readySidebar(r,2);
      assert side.fields().size()==9+extra&&side.buttons().isEmpty();
      assert side.fields().get(1).value().equals(size+" 人");
      assert side.fields().get(3).value().equals(r.modeLabel());
      assert side.fields().getFirst().value().endsWith((yes?size:size-1)+"/"+size);
      var snapshot=Frames.decode(null,Frames.encode(null,side,true));
      assert snapshot.view().equals(side);
      assert Frames.encode(snapshot,side,false)==null;
      var compact=new ArrayList<Field>();var actions=new ArrayList<Button>();
      Pages.preparation(r,leader,compact,actions,false);
      var host=actions.stream().filter(b->b.action().startsWith("host ")).toList();
      assert host.equals(buttons.stream().filter(b->b.action().startsWith("host ")).toList());
      assert host.stream().filter(b->b.action().equals("host practice on")).count()==(yes?0:1);
      assert host.size()<=(yes?0:2);
      actions.removeAll(host);
      if(yes)prior=List.copyOf(actions);else assert prior.equals(actions);
      assert compact.size()==size+1;
      String seconds=java.math.BigDecimal.valueOf(pack.soloTicks()).divide(java.math.BigDecimal.valueOf(20)).stripTrailingZeros().toPlainString();
      String victory=search?"全找到则寻找方胜，否则躲藏方胜":arena.has("territory")?"占领最多，并列同胜":
          arena.has("landing")?"按模式比存活或积分":pack.capture()?"积分最高，同分先达者胜":pack.soloTicks()==0?Pages.WIN:"单人坚持"+seconds+"秒，多人活到最后";
      if(arena.has("landing")&&mode!=null){
       for(var entry:pack.data().getAsJsonObject("rules").getAsJsonArray("modes")){
        var m=entry.getAsJsonObject();
        if(!mode.id().equals(m.get("id").getAsString()))continue;
        var capture=m.getAsJsonObject("landing").get("capture");
        if(capture!=null&&capture.getAsBoolean()){
         victory="到时持格最多，并列同胜";
         assert compact.getFirst().label().equals("落点中心抢格，满池可互抢");
        }
       }
      }
      assert compact.getFirst().id().equals("rules")&&compact.getFirst().value().equals(victory);
      assert compact.getFirst().label().length()<=16;
      assert actions.stream().allMatch(b->b.action().startsWith("mode ")||b.action().equals("pvp on")||b.action().equals("leave")
          ||b.action().equals("refresh")||b.action().equals("limits "+r.minimum()+" "+r.maximum())||option!=null&&b.action().equals("species "+option.id()));
      assert actions.stream().anyMatch(b->b.action().equals("pvp on")&&b.icon().equals("minecraft:iron_sword"));
      assert actions.stream().filter(b->b.action().equals("refresh")&&b.icon().equals("minecraft:clock")).count()==1;
      assert actions.removeIf(b->b.action().startsWith("limits "))==!r.fixedSeats();
      assert actions.size()<=5;
      var slots=new HashSet<>(List.of(45,48,50,51));
      for(var b:host){
       int slot=Vanilla.preparationSlot(b.action());
       assert slot==(b.action().equals("host practice on")?14:12)&&slots.add(slot);
      }
      for(var action:actions)assert slots.add(Vanilla.preparationSlot(action.action()));
      assert slots.contains(52);
      assert slots.contains(46)==(option!=null);
      assert slots.contains(49)==(r.modes.size()>1);
      var occupied=new HashSet<Integer>();
      for(int j=0;j<size;j++){
       int slot=Vanilla.memberSlot(j);
       assert slot%9>=1&&slot%9<=7&&slot/9>=2&&slot/9<=4&&occupied.add(slot);
      }
      assert fields.stream().filter(f->f.id().matches("p[0-9]+")).count()==size;
      assert buttons.stream().filter(b->b.action().equals("leave")).count()==1;
      assert buttons.stream().noneMatch(b->b.action().equals("lobby"));
      var v=new View(yes?"k":"l","room",pack.name(),fields,buttons,2,r.countdown,0);
      state=Frames.decode(state,Frames.encode(state,v,state==null));assert v.equals(state.view());
     }
     cases++;
    }
   }
  }
  assert !Routes.markdown(packs.all().values()).isBlank();
  System.out.println("ready matrix PASS "+cases+" formats="+formats);
 }
 private static int verifyFormats(Pack pack){
  if(pack.mapped())return 0;
  var lead=new UUID(5,1);var guest=new UUID(5,99);
  int checked=0;
  for(int size:new int[]{Math.max(2,pack.min()),pack.max()}){
   if(size>pack.max())continue;
   for(int count:new int[]{0,2,3,4}){
    if(count>size)continue;
    Room room=new Room(pack,1);
    for(int i=1;i<=size;i++)room.add(new UUID(5,i),"T"+i,pack);
    try{room.format(guest,count,true);throw new AssertionError("visitor");}catch(IllegalStateException expected){}
    boolean hidden=pack.data().getAsJsonObject("rules").has("search");
    if(hidden&&count>0){
     try{room.format(lead,count,true);throw new AssertionError("roles");}catch(IllegalStateException expected){}
     continue;
    }
    room.format(lead,count,true);
    for(boolean enhanced:new boolean[]{false,true}){
     var options=new ArrayList<Api.Button>();
     Pages.preparation(room,lead,new ArrayList<>(),options,enhanced);
     assert options.stream().anyMatch(b->b.action().equals("host practice off"));
     int next=count==0?2:count>=Math.min(4,room.maximum())?0:count+1;
     assert options.stream().anyMatch(b->b.action().equals("host teams "+(next==0?"off":next)))==!hidden;
     options.clear();
     Pages.preparation(room,new UUID(5,2),new ArrayList<>(),options,enhanced);
     assert options.stream().noneMatch(b->b.action().startsWith("host "));
    }
    room.privacy(lead,true);
    assert !room.permits(guest,1,true);
    room.invite(lead,guest,10);
    assert room.permits(guest,1209,true)&&!room.permits(guest,1210,true);
    room.audience=false;assert !room.permits(guest,100,true);
    room.audience=true;room.late=false;assert !room.permits(guest,100,true);
    room.late=true;
    for(var id:room.members.keySet())room.ready(id,true,2);
    for(boolean enhanced:new boolean[]{false,true}){
     var locked=new ArrayList<Api.Button>();
     Pages.preparation(room,lead,new ArrayList<>(),locked,enhanced);
     assert locked.stream().noneMatch(b->b.action().startsWith("host "));
    }
    try{room.format(lead,0,false);throw new AssertionError("locked");}catch(IllegalStateException expected){}
    room.begin(room.countdown);
    room.admitGuest(guest);
    assert room.resumeWatch(guest)&&!room.permits(guest,1220,true);
    room.audience=false;assert !room.resumeWatch(guest);room.audience=true;
    room.late=false;assert !room.resumeWatch(guest);room.late=true;
    assert room.members.size()==size&&!MatchItems.present(room,guest)&&room.viewers().size()==size+1;
    var fields=new ArrayList<Field>();Pages.publicScores(room,fields);
    assert fields.stream().anyMatch(Standings::header);
    room.offline.put(lead,room.start+pack.grace()*20L);
    assert !MatchItems.present(room,lead);
    room.offline.remove(lead);
    assert MatchItems.present(room,lead);
    assert SpectatorView.switchable(room)==!hidden;
    var ranks=room.game.snapshotRanks();
    for(var id:room.members.keySet())assert ranks.applyAsInt(id)==room.game.rank(id);
    if(count>0){
     var scores=room.game.standings(room.members).scores;
     assert Arrays.stream(scores.totals()).sum()==room.members.keySet().stream().mapToLong(room.game::rankingPoints).sum();
     assert fields.stream().filter(Standings::contains).count()==count+1;
    }
    var next=room.nextRound(pack);
    assert next.practice&&next.teamCount==count&&next.restricted()&&!next.permits(guest,50,true);
    checked++;
   }
  }
  return checked;
 }
}
