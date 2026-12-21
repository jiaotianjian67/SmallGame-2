package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.CaptureRound.*;
import java.nio.file.Path;
import java.util.*;

/** rc.47 post-ray requests and route decisions, not client input or world physics. */
final class PickingBaseline {
    static class Field implements World {
        final Set<UUID> live=new LinkedHashSet<>();
        int serial;
        public void begin(int tick){}
        public boolean present(UUID id){return live.contains(id);}
        public boolean remove(UUID id){return live.remove(id);}
        public UUID spawn(Spawn s,int expiry){
            assert s.agile();
            UUID id=new UUID(1,++serial);
            live.add(id);
            return id;
        }
    }

    static boolean capture(Api.Pack pack,Room.Mode mode,Button button,double distance,boolean visible){
        var seats=new ArrayList<UUID>();
        seats.add(new UUID(0,1));
        if(mode.id().equals("team"))seats.add(new UUID(0,2));
        Set<Integer> online=seats.size()==1?Set.of(0):Set.of(0,1);
        var match=new Game(pack,seats,0,135,mode).targets;
        var field=new Field();
        match.tick(0,online,field);
        var id=field.live.iterator().next();
        match.offer(new Request(0,id,button,true,visible,distance));
        match.tick(1,online,field);
        return !field.present(id);
    }

    public static void main(String[] args){
        if(!PickingBaseline.class.desiredAssertionStatus())throw new AssertionError();
        var loader=new Packs(Path.of("."));
        String report=loader.reload();
        var pack=loader.all().get("doghunt");
        assert pack!=null && pack.hash().equalsIgnoreCase(args[0]):report;
        int checks=0;
        for(var mode:Room.modes(pack)){
            for(var button:List.of(Button.ATTACK,Button.INTERACT,Button.INTERACT_AT)){
                assert capture(pack,mode,button,2,true);
                for(double d:new double[]{2.001,3,4,4.001})assert !capture(pack,mode,button,d,true);
                assert !capture(pack,mode,button,1,false);
                checks+=6;
            }
        }
        assert checks==90;
        var town=Schema.enclosure(pack.data().getAsJsonObject("arena"),pack.max(),false);
        int steps=0;
        for(var start:town.roads){
            var path=new TargetRules.Walk(135);
            var pos=start;
            for(int tick=0;tick<128;tick++){
                assert !path.dodge(tick,false);
                var next=path.choose(town.roads,pos,Set.of(),List.of(),null);
                assert Math.abs(next.x()-pos.x())+Math.abs(next.z()-pos.z())==1;
                pos=next;
                steps++;
            }
        }
        assert steps==54912;
        System.out.println("rc.47 checks="+checks+" reach=2 cardinal="+steps+" unaimed dodges=0");
    }
}
