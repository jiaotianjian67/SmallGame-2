package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.attributes.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class RelayCheck {
    private static void frame(Room r,UUID id,long tick,boolean hidden)throws Exception{
        for(var page:List.of("hud","controls")){
            Frames.State base=null;
            for(long t=tick;t<tick+2;t++){
                var fields=new ArrayList<>(r.game.fields(id));
                HolderDisplay.fields(r,id,t,fields);
                var v=new View("k",page,"test",fields,List.of(),t,r.game.deadline(),r.start);
                if(base!=null)assert Frames.encode(base,v,false)==null;
                var packet=Frames.encode(base,v,true);
                base=Frames.decode(base,packet);
                assert base.view().equals(v);
                assert hidden?v.deadline()==0:v.deadline()>0;
                assert fields.stream().anyMatch(f->f.id().equals("sg_holder1"));
                assert fields.stream().noneMatch(f->f.id().startsWith("sg:grant:"));
            }
        }
    }
    static void exercise(Pack pack)throws Exception{
        for(var mode:Room.modes(pack))for(int count=2;count<=16;count++){
            var players=new ArrayList<UUID>();
            Room room=new Room(pack,1);
            for(int i=0;i<count;i++){
                var id=new UUID(1,i);
                players.add(id);
                room.add(id,"p"+i,pack);
            }
            room.selectMode(players.getFirst(),mode.id());
            for(var id:players)room.ready(id,true,0);
            room.begin(room.countdown);
            var game=room.game;
            game.rebase(500);
            room.start=500;
            boolean hidden=mode.ownership().get("hidden").getAsBoolean();
            frame(room,players.getFirst(),500,hidden);
            var holder=game.ownership().holders().iterator().next();
            var other=players.stream().filter(i->!game.ownership().holds(i)).findFirst().orElseThrow();
            long end=game.deadline();
            assert game.ownership().transfer(holder,other,501);
            assert end==game.deadline();
            frame(room,other,502,hidden);
            for(long t=503;t<9000&&!game.done();t++){
                if(hidden)assert game.deadline()==0;
                game.tick(t,Map.of(),null);
            }
            assert game.done()&&game.winner()!=null&&game.ownership().holders().isEmpty();
            assert MatchReport.create(room,game.winner(),9000).result()==MatchReport.Result.WIN;
            assert players.stream().filter(i->game.ownership().expired(i)).count()==count-1;
        }
    }
    static void cycle(Pack pack)throws Exception{
        var r=new Room(pack,1);
        UUID a=new UUID(1,1),b=new UUID(1,2);
        r.add(a,"A",pack);r.add(b,"B",pack);
        for(int i=0;i<r.modes.size();i++){
            var next=r.modes.get((i+1)%r.modes.size());
            for(boolean enhanced:List.of(false,true)){
                var fields=new ArrayList<Field>();var buttons=new ArrayList<Button>();
                Pages.preparation(r,a,fields,buttons,enhanced);
                assert buttons.stream().filter(x->x.action().equals("mode "+next.id())).count()==1;
                String hint=Pages.wording(r.selectedMode().description());
                if(enhanced)assert fields.stream().anyMatch(f->f.value().contains(hint));
                else assert buttons.stream().anyMatch(x->x.label().contains(hint));
                var v=new View("k","room",pack.name(),fields,buttons,0,0,0);
                assert Frames.decode(null,Frames.encode(null,v,true)).view().equals(v);
            }
            try{r.selectMode(b,next.id());throw new AssertionError();}catch(IllegalStateException expected){}
            r.selectMode(a,next.id());
        }
        var last=r.modes.getLast();
        r.selectMode(a,last.id());
        r.ready(a,true,0);r.ready(b,true,0);r.begin(r.countdown);
        assert r.selectedMode()==last;
        try{r.selectMode(a,r.modes.getFirst().id());throw new AssertionError();}catch(IllegalStateException expected){}
    }
    static void checkTravel(Arenas.Travel mode,AttributeInstance speed,AttributeInstance jump,double value,double apex){
        mode.apply(speed,jump);
        mode.apply(speed,jump);
        assert Math.abs(speed.getValue()-value)<1e-8:mode;
        double height=0;
        for(double v=jump.getValue();v>0;v=(v-.08)*.98)height+=v;
        assert Math.abs(height-apex)<.0001:height;
        assert jump.getPermanentModifiers().isEmpty()&&speed.getPermanentModifiers().isEmpty();
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var sample=new Arenas.JumpSample();
        var hall=Arenas.Travel.HALL;
        assert sample.sample(hall,true,64)==0;
        for(double h:new double[]{.54,1.0,1.36,1.66,1.85,1.96,2,1.92,1.21,.3})
            assert sample.sample(hall,false,64+h)==0;
        assert sample.sample(hall,true,64)==2;
        for(int n=0;n<6;n++)assert sample.sample(hall,false,65)==0;
        assert sample.sample(Arenas.Travel.READY,true,64)==0;
        assert sample.sample(hall,false,60)==0&&sample.sample(hall,true,64)==0;
        var session=new Platform.Session();
        assert session.acceptUse(10)&&session.supplyUse(1,0);
        assert !session.acceptUse(10)&&session.acceptUse(11)&&!session.supplyUse(1,0);
        assert session.supplyUse(1,1)&&!session.supplyUse(1,0)&&!session.supplyUse(1,8);
        assert session.supplyUse(2,0);
        session.resetUse();
        assert session.acceptUse(0)&&session.supplyUse(2,0);
        var center=new net.minecraft.core.BlockPos(512,160,0);
        assert Arenas.spawnYaw(center.above(),center,117)==117;
        assert Arenas.spawnYaw(center.east(3),center,0)==90;
        assert Arenas.spawnYaw(center.west(2),center,0)==-90;
        assert Arenas.inset(center,center.offset(12,-7,2),3).equals(center.offset(3,0,2));
        assert Arenas.inset(center,center.offset(-8,7,9),5).equals(center.offset(-5,0,5));
        var speed=new AttributeInstance(Attributes.MOVEMENT_SPEED,attr->{});
        var reach=new AttributeInstance(Attributes.ENTITY_INTERACTION_RANGE,attr->{});
        reach.setBaseValue(3);
        speed.setBaseValue(.1);
        for(int i=0;i<100;i++){
            HolderDisplay.reach(reach,40);
            HolderDisplay.reach(reach,40);
            assert reach.getValue()==Math.nextUp(4.0)&&reach.getPermanentModifiers().isEmpty();
            HolderDisplay.reach(reach,0);
            assert reach.getValue()==3;
            var jump=new AttributeInstance(Attributes.JUMP_STRENGTH,attr->{});
            jump.setBaseValue(.42);
            checkTravel(Arenas.travel(true,true,false,false,false,false),speed,jump,.15,1.5);
            checkTravel(Arenas.travel(true,false,true,true,false,false),speed,jump,.25,2);
            checkTravel(Arenas.travel(true,false,true,false,false,false),speed,jump,.125,1.5);
            checkTravel(Arenas.travel(true,false,true,false,true,false),speed,jump,.10,1.5);
            checkTravel(Arenas.travel(true,false,true,false,true,true),speed,jump,.125,1.5);
            checkTravel(Arenas.travel(false,true,true,true,false,false),speed,jump,.10,1.2522);
            Arenas.Travel.HALL.apply(speed,jump);
            HolderDisplay.speed(speed,10);
            Arenas.travel(true,false,false,false,false,false).apply(speed,jump);
            assert jump.getValue()==.42;
            assert Math.abs(speed.getValue()-.11)<1e-8;
            HolderDisplay.speed(speed,10);
            HolderDisplay.speed(speed,10);
            assert Math.abs(speed.getValue()-.11)<1e-8;
            assert speed.getPermanentModifiers().isEmpty();
            HolderDisplay.speed(speed,0);
            assert speed.getValue()==.1;
        }
        var data=OwnershipCheck.sample();
        exercise(Schema.validate(data,"basic"));
        data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("ownership").addProperty("hidden",true);
        exercise(Schema.validate(data,"hidden"));
        var five=OwnershipCheck.sample();
        var modes=five.getAsJsonObject("rules").getAsJsonArray("modes");
        for(int i=1;i<=5;i++){
            var m=modes.get(0).getAsJsonObject().deepCopy();
            m.addProperty("id","preset"+i);m.addProperty("label","模式"+i);m.addProperty("description","说明"+i);
            modes.add(m);
            if(i==4)cycle(Schema.validate(five,"five"));
        }
        try{Schema.validate(five,"six");throw new AssertionError();}catch(IllegalArgumentException expected){}
        modes.remove(5);
        modes.get(4).getAsJsonObject().addProperty("id","basic");
        try{Schema.validate(five,"duplicate");throw new AssertionError();}catch(IllegalArgumentException expected){}
        if(args.length>0){
            var packs=new Packs(Path.of(args[0]));
            System.out.println(packs.reload());
            assert packs.all().size()==4:packs.all().keySet();
            var pack=packs.all().values().stream().filter(p->Room.modes(p).stream().anyMatch(m->m.ownership()!=null)).findFirst().orElseThrow();
            int count=args.length==1?4:Integer.parseInt(args[1]);
            assert Room.modes(pack).size()==count;
            cycle(pack);
            exercise(pack);
            System.out.println(count+" modes 2..16 PASS "+pack.hash());
        }
        System.out.println("RelayCheck PASS: frames, speed and last survivor");
    }
}
