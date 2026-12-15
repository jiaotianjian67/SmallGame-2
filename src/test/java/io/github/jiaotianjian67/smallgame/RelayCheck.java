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
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var speed=new AttributeInstance(Attributes.MOVEMENT_SPEED,attr->{});
        speed.setBaseValue(.1);
        for(int i=0;i<100;i++){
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
        if(args.length>0){
            var packs=new Packs(Path.of(args[0]));
            System.out.println(packs.reload());
            assert packs.all().size()==4:packs.all().keySet();
            var pack=packs.all().values().stream().filter(p->Room.modes(p).stream().anyMatch(m->m.ownership()!=null)).findFirst().orElseThrow();
            assert Room.modes(pack).size()==4;
            exercise(pack);
            System.out.println("Four modes 2..16 PASS "+pack.hash());
        }
        System.out.println("RelayCheck PASS: frames, speed and last survivor");
    }
}
