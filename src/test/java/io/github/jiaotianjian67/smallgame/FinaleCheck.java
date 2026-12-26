package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import com.google.gson.JsonObject;

public final class FinaleCheck {
    private static Api.Pack read(String id)throws Exception{
        var data=new JsonObject();
        for(String k:List.of("manifest","rules","arena","views"))
            data.add(k,Schema.parse(Files.readString(Path.of("gamepacks",id,"src",k+".json"))));
        return Schema.validate(data,"regression");
    }
    private static void eventControls()throws Exception{
        var all=EnumSet.noneOf(SpecialEvents.Kind.class);
        try(var paths=Files.list(Path.of("gamepacks"))){
            for(var path:paths.filter(p->Files.exists(p.resolve("src/manifest.json"))).toList()){
                var pack=read(path.getFileName().toString());
                var options=SpecialEvents.applicable(pack);all.addAll(options);
                var s=new SpecialEvents.Settings();var rng=new Random(34);
                assert s.pick(options,rng)==null;
                for(var k:options){
                    s.change("none",options,true);
                    assert !s.allowed(k);
                    s.change("chaos",options,true);
                    assert s.pick(options,rng)==null;
                    s.change(k.name(),options,true);
                    assert s.allowed(k);
                    if(!k.nativeEvent())assert s.pick(options,rng)==k;
                }
                var a=new Room(pack,1);var b=new Room(pack,2);
                a.events.settings.copy(s);
                var seen=new HashSet<String>();
                for(int page=0;page<SpecialEvents.pages(options);page++){
                    var buttons=new ArrayList<Api.Button>();
                    a.events.panel(pack,page,new ArrayList<>(),buttons);
                    assert buttons.size()<=6&&buttons.getLast().action().equals("room");
                    buttons.stream().map(Api.Button::action).filter(op->op.startsWith("eventmenu ")).forEach(op->seen.add(op.split(" ")[1]));
                }
                for(var k:options)assert seen.contains(k.name().toLowerCase(Locale.ROOT));
                s.change("reset",options,true);
                assert b.events.settings.rate==SpecialEvents.Rate.OFF&&a.events.settings.rate==SpecialEvents.Rate.CHAOS;
                try{s.change("all",options,false);throw new AssertionError();}catch(IllegalArgumentException|IllegalStateException expected){}
                assert s.rate==SpecialEvents.Rate.OFF;
            }
        }
        assert all.size()==SpecialEvents.Kind.values().length:EnumSet.complementOf(all);
    }
    public static void main(String[] args)throws Exception{
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        eventControls();
        var pack=read("colorparty");
        var ids=java.util.stream.IntStream.range(0,32).mapToObj(i->new UUID(1,i)).toList();
        var r=new Room(pack,1);
        assert r.modes.size()==1&&r.timedCombat&&r.nextCombat().equals("on");
        for(var id:ids)r.add(id,id.toString(),pack);
        r.pvp(ids.getFirst(),true);assert r.pvp()&&r.nextCombat().equals("off");
        r.pvp(ids.getFirst(),false);assert !r.pvp()&&r.nextCombat().equals("auto");
        r.timedCombat=true;
        for(var id:ids)r.ready(id,true,1);
        r.begin(200);
        long last=0;
        var fx=new MaterialsCheck.Floor();
        for(long tick=201;tick<5000&&r.game.round()<14;tick++){
            int before=r.game.round();
            r.game.tick(tick,Map.of(),fx);
            assert r.pvp()==(r.game.round()>=10);
            if(before!=r.game.round()&&r.pvp()){
                if(last!=0)assert tick-last==30;
                last=tick;
            }
        }
        assert r.game.round()==14;
        var role=RolePlan.read(read("shadowmanor"));
        assert role.pursuit().bladeCost()==5&&role.pursuit().bladeUnlock();
        var lp=read("luckypillars");
        var room=new Room(lp,1);
        assert room.floor==Room.Floor.NONE;
        for(var mode:room.modes){
            var plan=new Game(lp,ids,0,123,mode).supply;
            assert plan.survival.radius(plan.survival.duration(),30)==10;
            assert plan.entries.stream().anyMatch(e->PillarPlay.special(e.key())&&e.after()==0&&e.until()==Integer.MAX_VALUE);
        }
        for(int radius=10;radius<=30;radius++){
            assert !PillarFinale.ring(0,0,radius);
            for(int x=-radius;x<=radius;x++){
                int z=(int)Math.sqrt(radius*radius-x*x);
                assert PillarFinale.ring(x,z+1,radius)&&!PillarFinale.ring(x,z,radius);
            }
        }
        for(int i=0;i<10;i++)assert PillarPlay.guarantee(i,99)==(i==9);
        var pool=PillarPlay.catalogue();
        assert pool.size()>1000&&pool.contains("pig_spawn_egg")&&!pool.contains("command_block")&&!pool.contains("wither_spawn_egg");
        System.out.println("FinaleCheck PASS pool="+pool.size()+" eggs="+pool.stream().filter(s->s.endsWith("_spawn_egg")).count());
    }
}
