package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class LobbyCheck {
    public static void main(String[] args) throws Exception {
        var visit=new Platform.Session();
        visit.visit(true);assert visit.welcome&&visit.arrivalPanel;
        visit.welcome=visit.arrivalPanel=false;
        visit.visit(true);assert !visit.welcome&&!visit.arrivalPanel;
        visit.visit(false);visit.page="hud";visit.visit(true);assert visit.welcome&&visit.arrivalPanel;
        visit.visit(false);visit.page="lobby";visit.visit(true);assert visit.welcome&&!visit.arrivalPanel;
        visit.visit(false);assert !visit.welcome&&!visit.arrivalPanel;
        assert Lobby.tabs.stream().map(b->Lobby.slot(b.action())).toList().equals(List.of(0,1,3,6,8));
        assert Lobby.tabs.stream().map(Button::icon).distinct().count()==5;
        assert Lobby.slot("occupied 1")==-1;
        var favorites=new LinkedHashSet<>(List.of("c","a"));
        var ordering=new ArrayList<>(List.of("a","b","c","d"));
        Lobby.pin(ordering,favorites,item->item);
        assert ordering.equals(List.of("c","a","b","d"));
        favorites.remove("c");favorites.add("c");
        Lobby.pin(ordering,favorites,item->item);
        assert ordering.equals(List.of("a","c","b","d"));
        var homeView=new View("hello","lobby","游戏",List.of(new Field("game_a","A","简介","minecraft:stone")),
            List.of(new Button("查看 A","detail a","minecraft:stone")),0,0,0);
        assert Frames.permits(homeView,"star a")&&!Frames.permits(homeView,"star b");
        assert !Frames.permits(new View("key","detail","详情",homeView.fields(),homeView.buttons(),0,0,0),"star a");
        assert InventoryLock.favoriteClick(homeView,19,1,net.minecraft.world.inventory.ContainerInput.PICKUP,"detail a");
        assert !InventoryLock.favoriteClick(homeView,19,1,net.minecraft.world.inventory.ContainerInput.PICKUP,"detail b");
        assert !InventoryLock.favoriteClick(homeView,19,1,net.minecraft.world.inventory.ContainerInput.PICKUP,"lobby");
        for(var zone:Arenas.Travel.values()){
            var jump=new Platform.AirJump();
            assert !jump.step(zone,true,false,0)&&!jump.step(zone,false,true,1);
            assert !jump.step(zone,false,true,2)&&!jump.step(zone,false,false,3);
            assert jump.step(zone,false,true,4)==(zone==Arenas.Travel.HALL||zone==Arenas.Travel.HUB);
            assert !jump.step(zone,false,false,5)&&!jump.step(zone,false,true,6);
        }
        for(double speed:new double[]{.463413072,.544852177})
            assert Math.abs(Platform.AirJump.height(Platform.AirJump.impulse(speed))/Platform.AirJump.height(speed)-2.5)<.001;
        var loader=new Packs(Path.of("build"));
        loader.reload();
        var packs=List.copyOf(loader.all().values());
        var a=new Room(packs.get(0),1);
        var b=new Room(packs.get(1),1);
        var empty=new Room(a.pack,2);
        var id=UUID.randomUUID();
        a.add(id,"A",a.pack);b.add(UUID.randomUUID(),"B",b.pack);
        assert Lobby.occupied(List.of(a,empty,b)).size()==2;
        var open=new Room(packs.stream().filter(p->new Room(p,1).maximum()>1).findFirst().orElseThrow(),1);
        open.add(id,"A",open.pack);
        var desired=Room.publicRoom(open.pack,1,"",0);
        assert !open.accepts(desired,1)&&open.accepts(desired,1,true);
        assert !open.accepts(desired,open.maximum(),true);
        open.practice=true;assert !open.accepts(desired,1,true);open.practice=false;
        open.countdown=50;assert !open.accepts(desired,1,true);open.countdown=0;
        open.offline.put(id,1L);assert !open.accepts(desired,1,true);
        assert Pages.currentRoom(a).action().equals("room");
        assert Pages.shortcut(8,false,true).isEmpty();
        assert Pages.shortcut(0,false,false).equals("open");
        assert Pages.panel(false,false,true,false).equals("room");
        assert Pages.panel(false,true,true,false).equals("controls");
        assert Pages.panel(false,false,false,true).equals("detail");
        for(int flags=0;flags<8;flags++)
            assert Pages.panel(true,(flags&1)!=0,(flags&2)!=0,(flags&4)!=0).equals("lobby");
        for(int scale=1;scale<=8;scale++){
            for(int width:new int[]{16,19,38,44,56,113,141,297}){
                float origin=PanelMetrics.center(7,width,10.5f,scale);
                assert Math.abs(origin+5.25f-(7+width/2f))<=.501f/scale;
                assert Math.abs(origin*scale-Math.round(origin*scale))<.001;
            }
        }
        for(int[] resolution:new int[][]{{854,480},{1280,720},{1920,1080},{2560,1440},{3840,2160}}){
            for(int scale=1;resolution[0]/scale>=320&&resolution[1]/scale>=240;scale++){
                int width=Math.min(297,resolution[0]/scale-12);
                int height=Math.min(237,resolution[1]/scale-12);
                assert width>=297&&height>=228;
                assert (width-24)*48/100-74>=3*6;
                assert height-49-45-5>=17+39+21+50;
            }
        }
        assert PanelMetrics.progress(182,100,100,0)==0;
        assert PanelMetrics.progress(182,50,100,1)==91;
        assert PanelMetrics.progress(182,-1,100,1)==0;
        for(int i=0;i<100;i++)assert PanelMetrics.smooth(i/100f)<=PanelMetrics.smooth((i+1)/100f);
        assert Pages.WIN.equals("活到最后")&&Pages.wording("最后存活者获胜。").equals("活到最后。");
        for(int index=-1;index<=90;index++)
            for(var type:net.minecraft.world.inventory.ContainerInput.values())for(int button=0;button<3;button++)
                assert InventoryLock.menuClick(index,button,type)==(index>=0&&index<54&&button==0
                    &&type==net.minecraft.world.inventory.ContainerInput.PICKUP);
        for(int base:List.of(36,81))for(int i=-1;i<=9;i++)
            for(var type:net.minecraft.world.inventory.ContainerInput.values())for(int button=0;button<3;button++){
                int expected=type==net.minecraft.world.inventory.ContainerInput.PICKUP&&button<2&&(i==0||i==4||i==8)?i:-1;
                assert InventoryLock.clickSlot(base+i,base,button,type)==expected;
            }
        assert Pages.shortcut(4,false,false).equals("ready");
        assert Pages.shortcut(4,true,false).equals("unready");
        assert Pages.shortcut(4,true,true).isEmpty();
        assert Pages.shortcut(8,false,false).equals("leave");
        assert Lobby.targetSlot("one:1")==1&&Lobby.targetSlot("other:4")==4;
        for(String invalid:List.of("one","one:",":1","one:0","one:5","one:1:","one:2:3","one:11")){
            try{Lobby.targetSlot(invalid);throw new AssertionError(invalid);}
            catch(IllegalArgumentException expected){}
        }
        assert !Lobby.enterHallOnSelection(false,"");
        assert !Lobby.enterHallOnSelection(false,"existing");
        assert !Lobby.enterHallOnSelection(true,"");
        assert !Lobby.enterHallOnSelection(true,"existing");
        for(int i=0;i<9;i++)if(i%4!=0)assert Pages.shortcut(i,false,false).isEmpty();
        assert Vanilla.MODE_SLOT==49;
        assert Lobby.parent("room",Lobby.roomParent("detail"),"").equals("detail");
        assert Lobby.parent("room",Lobby.roomParent("occupied"),"").equals("occupied");
        assert Lobby.parent("controls",Lobby.roomParent("lobby"),"").equals("lobby");
        assert Lobby.parent("confirm","lobby","room").equals("room");
        assert Lobby.parent("detail","occupied","").equals("lobby");
        var scroll=new ListScroll();
        scroll.resize(180,144);
        assert scroll.thumb()==0&&!scroll.press(10);
        scroll.resize(120,416);
        scroll.wheel(-1,26);
        assert scroll.position()==13&&scroll.thumb()>0;
        assert scroll.press(scroll.top()+3);
        assert scroll.drag(180)&&scroll.position()==296&&scroll.top()+scroll.thumb()==120;
        assert scroll.drag(-100)&&scroll.position()==0;
        scroll.release();
        assert !scroll.drag(80);
        for(int n=1;n<=256;n++){
            scroll.resize(236,n*36);
            for(int row=0;row<n;row++){
                scroll.move(row*36);
                int start=scroll.window(n,36)*Lobby.STEP;
                assert start<=scroll.position()/36;
                assert Math.min(n,Math.ceilDiv(scroll.position()+236,36))<=start+Lobby.WINDOW;
            }
        }
        scroll.resize(200,26);
        assert scroll.position()==0&&scroll.thumb()==0;
        var roomFields=new ArrayList<Field>();
        var roomButtons=new ArrayList<Button>();
        Lobby.roomRow(roomFields,roomButtons,a.pack,1,a,a,"已满",false);
        Lobby.roomRow(roomFields,roomButtons,a.pack,2,null,null,"",false);
        Lobby.roomRow(roomFields,roomButtons,a.pack,3,null,a,"",false);
        Lobby.roomRow(roomFields,roomButtons,a.pack,4,null,a,"清场中",false);
        assert roomButtons.stream().map(Button::label).toList().equals(List.of("返回房间","进入","切换"));
        for(int i=0;i<3;i++)assert roomButtons.get(i).action().equals(Lobby.action(roomFields.get(i)));
        assert roomFields.size()==4&&roomFields.getLast().value().contains("清场中");
        var memberSlots=new HashSet<Integer>();
        for(int i=0;i<21;i++){
            int slot=Vanilla.memberSlot(i);
            assert slot/9>=2&&slot/9<=4&&slot%9>=1&&slot%9<=7;
            assert memberSlots.add(slot);
        }
        assert Vanilla.memberSlot(0)==19&&Vanilla.memberSlot(6)==25&&Vanilla.memberSlot(7)==28&&Vanilla.memberSlot(15)==38;
        var before=new ArrayList<Button>();
        var initial=new ArrayList<Field>();
        Pages.preparation(a,id,initial,before,false);
        assert initial.size()==2&&initial.getFirst().id().equals("rules");
        assert initial.getFirst().value().equals(a.events.status(a.pack)+" · "+Pages.WIN);
        assert before.stream().anyMatch(btn->btn.action().equals("eventmenu page 0"));
        assert Vanilla.preparationSlot("eventmenu page 0")==46;
        assert before.stream().noneMatch(btn->Set.of("ready","unready").contains(btn.action()));
        assert a.needsReady(id)&&!a.needsReady(UUID.randomUUID());
        a.offline.put(id,5L);
        assert !a.needsReady(id);
        a.offline.remove(id);
        a.ready(id,true,1);
        assert !a.needsReady(id);
        var after=new ArrayList<Button>();
        var changed=new ArrayList<Field>();
        Pages.preparation(a,id,changed,after,false);
        assert before.equals(after);
        assert initial.getLast().icon().equals("minecraft:gray_dye")&&changed.getLast().icon().equals("minecraft:lime_dye");
        assert Pages.parameters(a,false).stream().map(Field::label).toList()
            .equals(List.of("开局条件","人数","模式","PvP","规则","获胜条件"));
        long savedEnd=a.countdown,savedBuffer=a.bufferUntil;
        a.countdown=150;
        var timed=Pages.readySidebar(a,10);
        assert timed.deadline()==150&&Timers.seconds(10,0,timed.deadline())==7;
        var timedFrame=Frames.decode(null,Frames.encode(null,timed,true));
        assert Frames.encode(timedFrame,Pages.readySidebar(a,11),false)==null;
        a.countdown=0;
        var cancelFrame=Frames.decode(timedFrame,Frames.encode(timedFrame,Pages.readySidebar(a,12),false));
        assert cancelFrame.view().deadline()==0;
        a.bufferUntil=312;
        assert Pages.readySidebar(a,12).deadline()==312&&a.waitingDeadline(312)==0;
        a.countdown=savedEnd;a.bufferUntil=savedBuffer;
        var compact=Pages.readyCard(a,10);
        assert compact.title().equals(a.pack.name());
        assert compact.fields().size()==6&&compact.fields().getLast().id().equals("sg:config")&&compact.fields().stream().noneMatch(f->Set.of("area","hint").contains(f.id()));
        for(int[] screen:new int[][]{{1280,720},{1920,1080},{2560,1440},{3440,1440},{3840,2160},{1080,1920},{854,480}}){
            float previous=0;
            for(int scale=1;scale<=screen[1]/240&&scale<=screen[0]/320;scale++){
                int w=screen[0]/scale,h=screen[1]/scale;
                float zoom=PanelMetrics.zoom(w,h);
                assert zoom<=.75f&&zoom*scale>previous;
                if(w>=320&&h>=252)assert zoom==.75f;
                previous=zoom*scale;
                int height=Math.round(h/zoom);
                for(int top:new int[]{32,49,63})for(int count=0;count<=16;count++)for(int n=0;n<=7;n++){
                    int max=height-48;
                    int ranks=Math.min(n,PanelMetrics.slots(max-top,count,true));
                    var rail=PanelMetrics.rail(height,top,max,count,true,ranks);
                    assert rail.y()>=top&&rail.step()>=14&&rail.fit()>0&&rail.fit()<=1;
                    assert rail.ranking()>=rail.y()+count*rail.step()+14;
                    assert rail.y()+(rail.ranking()-rail.y()+ranks*15)*rail.fit()<=max+.01f;
                }
                assert 309*zoom<=w&&249*zoom<=h;
            }
        }
        var rail=PanelMetrics.rail(540,32,492,3,true,5);
        assert rail.y()==191&&rail.ranking()==282&&rail.fit()==1;
        assert PanelMetrics.rail(540,32,492,0,false,4).ranking()==248;
        assert PanelMetrics.sidebarWidth(320)==99;
        assert !PanelMetrics.wrapValue(15,65,99)&&PanelMetrics.wrapValue(15,67,99);
        assert Pages.hallButton(a.pack).action().equals("hall "+a.pack.id());
        var side=Pages.readySidebar(a,10);
        assert side.page().equals("hud")&&side.buttons().isEmpty();
        assert side.fields().stream().map(Field::label).toList()
            .equals(List.of("位置","房间规则","目标","获胜条件","规则","房间设置"));
        assert side.fields().getFirst().value().equals(a.slot+" 号房准备区");
        assert Pages.hallSidebar(a.pack,10).fields().getFirst().value().equals("游戏大厅");
        assert Pages.hallSidebar(a.pack,10).fields().stream().map(Field::label).toList()
            .equals(List.of("位置","目标","获胜条件","规则"));
        assert compact.equals(side);
        assert !Pages.headline(a).isBlank()&&!Pages.objective(a).isBlank()&&!Pages.victory(a).isBlank();
        assert TabSummary.round(a,id,10).contains("准备 1/1");
        var roster=new ArrayList<Field>();
        var actions=new ArrayList<Button>();
        Pages.preparation(a,id,roster,actions,true);
        assert actions.stream().map(Button::action).filter("leave"::equals).count()==1;
        assert actions.stream().noneMatch(v->Set.of("lobby","exit").contains(v.action()));
        assert actions.stream().anyMatch(v->v.action().equals("unready"));
        assert roster.getLast().label().equals("A")&&roster.getLast().icon().equals("minecraft:lime_dye");
        var readyView=new View("k","room","ready",List.copyOf(roster),List.copyOf(actions),1,0,0);
        var state=Frames.decode(null,Frames.encode(null,readyView,true));
        a.ready(id,false,2);
        assert a.needsReady(id);
        roster.clear();actions.clear();
        Pages.preparation(a,id,roster,actions,true);
        assert roster.getLast().icon().equals("minecraft:gray_dye");
        assert actions.stream().anyMatch(v->v.action().equals("ready"));
        var waitingView=new View("l","room","ready",roster,actions,2,0,0);
        assert Frames.decode(state,Frames.encode(state,waitingView,false)).view().equals(waitingView);
        var previousSide=Frames.decode(null,Frames.encode(null,side,true));
        a.audience=false;
        var changedRules=Pages.readySidebar(a,11);
        assert changedRules.fields().get(1).value().contains("禁止中途观战");
        assert Frames.encode(previousSide,changedRules,false)!=null;
        a.audience=true;
                var nextSide=Pages.readySidebar(a,11);
        assert Frames.encode(previousSide,nextSide,false)==null; // Ready changes belong to Tab, no sidebar refresh.
        assert nextSide.fields().equals(side.fields())&&TabSummary.round(a,id,11).contains("准备 0/1");
        a.offline.put(id,100L);
        assert Lobby.occupied(List.of(a,empty,b)).equals(List.of(b));
        a.offline.clear();
        var fields=new ArrayList<Field>();
        var buttons=new ArrayList<Button>();
        Lobby.room(fields,buttons,a,null,"");
        Lobby.room(fields,buttons,b,null,"比赛中");
        assert buttons.size()==1&&buttons.getFirst().action().equals("join "+a.key);
        assert fields.getLast().value().contains("比赛中");
        Lobby.room(fields,buttons,b,b,"旧版房间");
        assert buttons.getLast().action().equals("join "+b.key)&&buttons.getLast().label().startsWith("返回");
        var menu=new ArrayList<>(Lobby.tabs);
        var games=new ArrayList<Field>();
        var slots=new HashSet<Integer>();
        for(var pack:packs){
            var game=new Field("game_"+pack.id(),pack.name(),pack.mode(),pack.icon());
            games.add(game);
            menu.add(new Button(pack.name(),"detail "+pack.id(),pack.icon()));
        }
        var v=new View("1","lobby","大厅",games,menu,0,0,0);
        var wire=Frames.decode(null,Frames.encode(null,v,false));
        assert wire.view().equals(v)&&Frames.encode(wire,v,false)==null;
        for(int i=0;i<4;i++)assert Lobby.rowSlot(i)>=9&&Lobby.rowSlot(i)<27&&slots.add(Lobby.rowSlot(i));
        for(Field f:games)assert menu.stream().filter(o->o.action().equals(Lobby.action(f))).count()==1;
        System.out.println("LobbyCheck PASS");
    }
}
