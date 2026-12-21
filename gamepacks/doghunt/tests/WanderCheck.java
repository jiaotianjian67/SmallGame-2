package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.CaptureRound.Button;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.world.phys.AABB;

final class WanderCheck {
    static void boxes(){
        for(double scale:new double[]{.5,1,1.75}){
            var base=new AABB(-.3*scale,64,-.3*scale,.3*scale,64+.85*scale,.3*scale);
            var pick=TargetBoxes.expand(base,200);
            assert pick.minY==64 && pick.getXsize()==2*base.getXsize();
            assert pick.getZsize()==2*base.getZsize() && pick.getYsize()==2*base.getYsize();
            assert !base.contains(.5*scale,64.1,0) && pick.contains(.5*scale,64.1,0);
            assert !pick.contains(.61*scale,64.1,0);
            var large=TargetBoxes.expand(base,300);
            assert large.minY==64 && large.contains(.89*scale,64.1,0) && !large.contains(.91*scale,64.1,0);
            assert Math.abs(large.getYsize()-1.5*pick.getYsize())<1e-9;
            assert Math.abs(large.getZsize()-1.5*pick.getZsize())<1e-9;
        }
    }

    static void walk(Set<Pos> roads){
        int angled=0,steps=0;
        for(var start:roads){
            var path=new TargetRules.Walk(135);
            Pos p=start;
            for(int i=0;i<128;i++){
                var q=path.choose(roads,p,Set.of(),List.of(),null,true);
                for(int x=Math.min(p.x(),q.x());x<=Math.max(p.x(),q.x());x++)
                    for(int z=Math.min(p.z(),q.z());z<=Math.max(p.z(),q.z());z++)
                        assert roads.contains(new Pos(x,0,z));
                if(q.x()!=p.x()&&q.z()!=p.z())angled++;
                p=q;
                steps++;
            }
        }
        assert angled>steps/10;
        System.out.println("OFFLINE angled="+angled+"/"+steps);
    }

    // The private scheduler runs without entity or world state. This checks attempts only.
    static void hops()throws ReflectiveOperationException{
        var flight=Class.forName(WolfTargets.class.getName()+"$Flight");
        var ctor=flight.getDeclaredConstructor(long.class);
        var hop=flight.getDeclaredMethod("hop",int.class);
        ctor.setAccessible(true);
        hop.setAccessible(true);
        int total=0;
        for(long seed=0;seed<64;seed++){
            var state=ctor.newInstance(seed);
            int last=0;
            for(int tick=0;tick<1800;tick++){
                if(!(boolean)hop.invoke(state,tick))continue;
                assert tick-last>=40 && tick-last<=90;
                total++;
                last=tick;
            }
            assert 1800-last<=90;
        }
        System.out.println("OFFLINE independent hop attempts="+total);
    }

    public static void main(String[] args)throws Exception{
        if(!WanderCheck.class.desiredAssertionStatus())throw new AssertionError();
        var loader=new Packs(Path.of("."));
        String report=loader.reload();
        var pack=loader.all().get("doghunt");
        assert pack!=null && pack.hash().equalsIgnoreCase(args[1]):report;
        for(var mode:Room.modes(pack)){
            for(var b:List.of(Button.ATTACK,Button.INTERACT,Button.INTERACT_AT)){
                for(double d:new double[]{2,2.001,3,4})assert PickingBaseline.capture(pack,mode,b,d,true);
                assert !PickingBaseline.capture(pack,mode,b,4.001,true);
                assert !PickingBaseline.capture(pack,mode,b,1,false);
            }
        }
        System.out.println("OFFLINE 90 capture checks PASS");
        var town=Schema.enclosure(pack.data().getAsJsonObject("arena"),pack.max(),false);
        assert town.terrain.size()==town.roads.size()+40;
        assert town.wideTerrain.containsAll(town.wide);
        walk(town.terrain);
        walk(town.roads);
        walk(town.wide);
        boxes();
        hops();
    }
}
