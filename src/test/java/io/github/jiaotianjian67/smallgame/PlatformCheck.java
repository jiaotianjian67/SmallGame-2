package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.world.level.GameType;

public final class PlatformCheck {
    public static void main(String[] args) throws Exception {
        assert WinterHub.clearIce(-54,0)&&WinterHub.clearIce(-53,1);
        assert !WinterHub.clearIce(-53,2)&&!WinterHub.clearIce(-53,0)&&!WinterHub.clearIce(-52,1);
        assert !WinterHub.outside(WinterHub.X+0.5,WinterHub.FLOOR+1,WinterHub.Z+0.5)&&!WinterHub.outside(-511.9,-62,511.9);
        assert WinterHub.outside(512,0,0)&&WinterHub.outside(0,80,-512);
        assert WinterHub.outside(0,-63.1,0);
        for(var mode:GameType.values()){
            boolean building=WinterHub.buildMode(mode);
            assert building==(mode==GameType.CREATIVE||mode==GameType.SURVIVAL);
            assert Platform.interactionLocked(false,true,true,building)==!building;
            assert Platform.interactionLocked(false,true,false,false);
            assert Platform.interactionLocked(true,true,false,building);
            assert Platform.interactionLocked(true,false,false,building);
            assert Platform.interactionLocked(false,false,true,building);
            assert !Platform.interactionLocked(false,false,false,building);
        }
        Path config=Files.createTempDirectory("hub-check").resolve("hub.properties");
        try{
            assert HubSpawn.read(config)==null;
            var first=new HubSpawn(2.25,64.5,-17.625,18.5f,-24.25f);
            first.write(config);
            assert HubSpawn.read(config).equals(first);
            var second=new HubSpawn(-3,-54,20,130,13);
            second.write(config);
            assert HubSpawn.read(config).equals(second);
            for(var bad:List.of("x=2","x=NaN","x=512","y=-64","pitch=91","yaw=Infinity")){
                String content=Files.readString(config);
                Files.writeString(config,bad.equals("x=2")?bad:content+bad);
                try{HubSpawn.read(config);throw new AssertionError(bad);}
                catch(IllegalArgumentException expected){}
                second.write(config);
            }
        }finally{Files.deleteIfExists(config);Files.deleteIfExists(config.getParent());}
        var origin=new net.minecraft.core.BlockPos(-1217,176,256);
        var layout=new HallLayout(origin,origin.west(48),List.of(),origin.offset(-5,-5,-5),origin.offset(5,5,5));
        var occupied=new java.util.HashSet<net.minecraft.core.BlockPos>();
        for(int i=0;i<9;i++){
            var point=layout.landing(q->true,occupied::contains);
            assert (i!=0||point.equals(origin))&&point.distSqr(origin)<=2&&occupied.add(point);
        }
        assert layout.landing(q->true,occupied::contains).equals(origin);
        assert layout.landing(q->q.equals(origin.east()),q->false).equals(origin.east());
        try{layout.landing(q->false,q->false);throw new AssertionError();}catch(IllegalStateException expected){}
        var packs=new Packs(Path.of("build"));
        System.out.println(packs.reload());
        var pack=Objects.requireNonNull(packs.all().get("tntrun"));
        for(var kind:List.of("npc","villager","snow","item","block","rank")){
            var gate=new HubGates.Gate("example",kind,-20,-45,120,270f);
            assert HubGates.Gate.parse(gate.line()).equals(gate);
            assert gate.direct()==Set.of("npc","snow","villager").contains(kind);
        }
        for(var bad:List.of("a npc 1 1 1 NaN","a npc 1 999 1 0","a bad 1 1 1 0","a npc")){
            try{HubGates.Gate.parse(bad);throw new AssertionError();}catch(IllegalStateException expected){}
        }
        var rootNpc=Files.createTempDirectory("entrances");
        try{
            var looks=new NpcSettings(rootNpc);
            assert looks.distance()==64&&looks.look("sample").hand().equals("auto");
            looks.change(null,"distance","128");
            looks.change("sample","skin","Player_12");
            looks.change("sample","pose","wave");
            looks.change("sample","hand","off");
            var saved=new NpcSettings(rootNpc);
            assert saved.distance()==128&&saved.look("sample").line().equals("Player_12 wave off");
            for(String bad:List.of("7","129","NaN","-3")){
                try{saved.change(null,"distance",bad);throw new AssertionError();}catch(IllegalStateException expected){}
            }
            for(String bad:List.of("bad/url","12345678901234567","a b")){
                try{saved.change("sample","skin",bad);throw new AssertionError();}catch(IllegalStateException expected){}
            }
            assert new NpcSettings(rootNpc).look("sample").equals(saved.look("sample"));
            var uuid=UUID.randomUUID();
            saved.change("sample","skin",uuid.toString().replace("-",""));
            assert saved.look("sample").skin().equals(uuid.toString());
            for(String page:List.of("profile","points","history")){
                assert Vanilla.records(page);
                var slots=new HashSet<>(List.of(45,49,50,51));
                for(int i=0;i<21;i++)assert slots.add(Vanilla.memberSlot(i))&&Vanilla.memberSlot(i)==19+i%7+i/7*9;
                assert Vanilla.recordButton(page+" 0",0)==50&&Vanilla.recordButton(page+" 2",1)==51;
                assert Vanilla.recordButton("back",2)==45;
            }
        }finally{Files.deleteIfExists(rootNpc.resolve("hub-npcs.properties"));Files.delete(rootNpc);}
        var privateRoom=new Room(pack,1);
        var chief=UUID.randomUUID();var guest=UUID.randomUUID();var visitor=UUID.randomUUID();
        privateRoom.add(chief,"房主",pack);
        privateRoom.privacy(chief,true);
        assert privateRoom.restricted()&&!privateRoom.permits(guest,0,false)&&!privateRoom.permits(guest,0,true);
        try{privateRoom.unlock(guest,"wrong",0);throw new AssertionError();}catch(IllegalStateException expected){}
        try{privateRoom.unlock(guest,privateRoom.code(chief),59);throw new AssertionError();}catch(IllegalStateException expected){}
        privateRoom.unlock(guest,privateRoom.code(chief),60);
        assert privateRoom.permits(guest,61,false)&&!privateRoom.permits(guest,1260,false);
        privateRoom.invite(chief,guest,1261);
        privateRoom.add(guest,"队员",pack);
        privateRoom.host(chief,guest);
        assert privateRoom.leader().equals(guest);
        try{privateRoom.invite(chief,visitor,1262);throw new AssertionError();}catch(IllegalStateException expected){}
        privateRoom.invite(guest,visitor,1263);privateRoom.audience=false;
        assert !privateRoom.permits(visitor,1264,true)&&privateRoom.permits(visitor,1264,false);
        privateRoom.exclude(guest,chief);privateRoom.remove(chief,1265);
        privateRoom.privacy(guest,false);
        assert !privateRoom.permits(chief,1266,false)&&privateRoom.permits(visitor,1266,false);
        privateRoom.add(visitor,"新人",pack);privateRoom.prepareTicks=300;
        privateRoom.force(guest,1270);
        assert privateRoom.countdown==1570;
        var room=new Room(pack,1);
        for(int i=0;i<pack.max()-1;i++)room.add(new UUID(0,i),"P"+i,pack);
        int accepted=0;
        for(int i=10;i<12;i++)try{
            room.add(new UUID(0,i),"P"+i,pack);accepted++;
        }catch(IllegalStateException expected){assert expected.getMessage().equals("已满");}
        assert accepted==1&&room.members.size()==pack.max();
        var fields=new ArrayList<Api.Field>();
        var buttons=new ArrayList<Api.Button>();
        Pages.roomTile(fields,buttons,pack,1,null,room,"已满");
        Pages.roomTile(fields,buttons,pack,2,null,null,"");
        assert fields.getFirst().icon().equals("minecraft:gray_dye");
        assert fields.getFirst().label().contains(pack.max()+"/"+pack.max());
        assert fields.getFirst().value().contains(pack.mode());
        assert buttons.size()==1&&buttons.getFirst().action().equals("join "+pack.id()+":2");
        assert Vanilla.roomSlot(fields.getFirst().id())==28;
        assert Vanilla.roomSlot(fields.getLast().id())==29;
        assert Vanilla.roomSlot(buttons.getFirst().action())==29;
        Pages.roomTile(fields,buttons,pack,1,room,room,"已满");
        assert buttons.getLast().action().equals("join "+room.key);
        assert fields.getLast().icon().equals("minecraft:cyan_dye");
        assert Timers.seconds(100,0,200)==5&&Timers.seconds(199,0,200)==1;
        assert Timers.seconds(200,0,200)==0&&Timers.seconds(240,100,0)==7;
        assert Timers.progress(150,200,100)==.5f&&Timers.progress(201,200,100)==0f;
        assert Timers.progress(240,0,0)==1f;
        for(var id:room.members.keySet())room.ready(id,true,100);
        long first=room.countdown;
        room.ready(new UUID(0,0),true,120);
        assert first==room.countdown;
        room.ready(new UUID(0,0),false,130);
        assert room.countdown==0;
        room.ready(new UUID(0,0),true,140);
        room.begin(room.countdown);
        assert room.game.board().layers()==16;
        assert room.finish()&&!room.finish();
        var other=new Room(pack,2);
        assert other.members.isEmpty()&&other.game==null;
        var md=Routes.markdown(packs.all().values());
        var rows=Routes.list(packs.all().values(),true);
        assert CommandGuide.sections(packs.all().values(),true).values().stream().mapToInt(List::size).sum()==rows.size();
        assert CommandGuide.keys(false).equals(List.of("play","games","room","host","social","watch"));
        assert CommandGuide.keys(true).containsAll(List.of("gate","scene","edit","admin"));
        assert rows.stream().anyMatch(r->r.path().startsWith("gate <游戏ID> pose"));
        assert rows.stream().filter(r->r.path().startsWith("game ")&&!r.path().contains("<")).count()==packs.all().size();
        for(boolean admin:List.of(true,false)){
            var commands=Routes.list(packs.all().values(),admin);
            for(var path:List.of("setspawn","spawninfo","resetspawn"))
                assert commands.stream().anyMatch(route->route.path().equals(path))==admin;
            for(int i=0;i<commands.size();i++){
                var route=commands.get(i);
                assert md.contains(route.usage());
                assert !route.path().isBlank()||route.usage().equals("/sg");
                assert admin||!route.admin();
            }
        }
        var out=Path.of("build","指令树.md");
        Files.writeString(out,md);
        var root=Path.of("指令树.md");
        if(Files.exists(root))assert Files.readString(root).replace("\r\n","\n").equals(md):"指令树.md 与生成内容不同";
        System.out.println("PlatformCheck PASS: last seat, idempotence, isolation, countdown, 16 layers, "+rows.size()+" help routes");
    }
}
