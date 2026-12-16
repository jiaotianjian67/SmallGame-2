package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class LobbyCheck {
    public static void main(String[] args) throws Exception {
        assert Lobby.tabs.stream().map(b->Lobby.slot(b.action())).toList().equals(List.of(0,1,2,7,8));
        assert Lobby.tabs.stream().map(Button::icon).distinct().count()==5;
        assert Lobby.slot("occupied 1")==-1;
        var loader=new Packs(Path.of("build"));
        loader.reload();
        var packs=List.copyOf(loader.all().values());
        var a=new Room(packs.get(0),1);
        var b=new Room(packs.get(1),1);
        var empty=new Room(a.pack,2);
        var id=UUID.randomUUID();
        a.add(id,"A",a.pack);b.add(UUID.randomUUID(),"B",b.pack);
        assert Lobby.occupied(List.of(a,empty,b)).size()==2;
        assert Pages.currentRoom(a).action().equals("room");
        assert Pages.shortcut(8,false,true).isEmpty();
        assert Pages.shortcut(0,false,false).equals("open");
        assert Pages.panel(false,false,true,false).equals("room");
        assert Pages.panel(false,true,true,false).equals("controls");
        assert Pages.panel(false,false,false,true).equals("detail");
        for(int flags=0;flags<8;flags++)
            assert Pages.panel(true,(flags&1)!=0,(flags&2)!=0,(flags&4)!=0).equals("lobby");
        for(int base:List.of(36,81))for(int i=-1;i<=9;i++)
            for(var type:net.minecraft.world.inventory.ContainerInput.values())for(int button=0;button<3;button++){
                int expected=type==net.minecraft.world.inventory.ContainerInput.PICKUP&&button<2&&(i==0||i==4||i==8)?i:-1;
                assert InventoryLock.clickSlot(base+i,base,button,type)==expected;
            }
        assert Pages.shortcut(4,false,false).equals("ready");
        assert Pages.shortcut(4,true,false).equals("unready");
        assert Pages.shortcut(4,true,true).isEmpty();
        assert Pages.shortcut(8,false,false).equals("leave");
        for(int i=0;i<9;i++)if(i%4!=0)assert Pages.shortcut(i,false,false).isEmpty();
        var memberSlots=new HashSet<Integer>();
        for(int i=0;i<16;i++){
            int slot=Vanilla.memberSlot(i);
            assert slot/9>=2&&slot/9<=4&&slot%9>=1&&slot%9<=7;
            assert memberSlots.add(slot);
        }
        assert Vanilla.memberSlot(0)==19&&Vanilla.memberSlot(6)==25&&Vanilla.memberSlot(7)==28&&Vanilla.memberSlot(15)==38;
        var before=new ArrayList<Button>();
        var initial=new ArrayList<Field>();
        Pages.preparation(a,id,initial,before,false);
        assert initial.size()==2&&initial.getFirst().id().equals("rules");
        assert initial.getFirst().value().equals(Pages.WIN);
        assert before.stream().noneMatch(btn->Set.of("ready","unready").contains(btn.action()));
        a.ready(id,true,1);
        var after=new ArrayList<Button>();
        var changed=new ArrayList<Field>();
        Pages.preparation(a,id,changed,after,false);
        assert before.equals(after);
        assert initial.getLast().icon().equals("minecraft:gray_dye")&&changed.getLast().icon().equals("minecraft:lime_dye");
        assert Pages.parameters(a).getFirst().label().equals("准备 1/1");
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
        roster.clear();actions.clear();
        Pages.preparation(a,id,roster,actions,true);
        assert roster.getLast().icon().equals("minecraft:gray_dye");
        assert actions.stream().anyMatch(v->v.action().equals("ready"));
        var waitingView=new View("l","room","ready",roster,actions,2,0,0);
        assert Frames.decode(state,Frames.encode(state,waitingView,false)).view().equals(waitingView);
        assert Pages.parameters(a).getFirst().label().equals("准备 0/1");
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
        var results=new Lobby.Results();
        for(int n=1;n<=12;n++)results.record(a.pack,"模式","成绩"+n,n%3==0);
        assert results.recent.size()==10&&results.played==12&&results.wins==4;
        assert results.recent.getFirst().value().equals("成绩12")&&results.recent.getLast().value().equals("成绩3");
        assert new Lobby.Results().recent.isEmpty();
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
