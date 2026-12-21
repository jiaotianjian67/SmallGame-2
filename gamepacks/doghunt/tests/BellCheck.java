package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureTools.Item;
import io.github.jiaotianjian67.smallgame.CaptureRound.Contribution;

final class BellCheck {
    public static void main(String[] args)throws Exception {
        var loader=new Packs(java.nio.file.Path.of("."));
        loader.reload();
        var pack=loader.all().get("doghunt");
        var world=new EffectsCheck.Field();
        var match=EffectsCheck.start(pack,Room.modes(pack).get(1),1,world);
        var tools=match.tools;
        var bursts=new ArrayList<UUID>();
        tools.area=new CaptureTools.Area(){
            public List<CaptureRound.Request> near(int seat){return List.of();}
            public Set<Integer> victims(UUID target){return Set.of();}
            public void push(UUID target,int seat){throw new AssertionError();}
            public void freeze(UUID target,int until){throw new AssertionError();}
            public void burst(UUID target){bursts.add(target);}
        };
        var bell=Item.BELL;
        tools.held[0]=bell;
        tools.use(0);
        match.tick(1,EffectsCheck.online,world);
        assert tools.highlight(0,1,true,64);
        assert tools.highlight(0,100,true,0);
        assert !tools.highlight(0,101,true,0);
        assert !tools.highlight(1,1,true,0);
        assert !tools.highlight(0,1,false,0);
        for(double distance: new double[]{Math.nextUp(64d),-1,Double.NaN,Double.POSITIVE_INFINITY})
            assert !tools.highlight(0,1,true,distance);
        var lucky=match.settings.templates().get(5);
        var hit=new Contribution(0,new UUID(1,1),1,true);
        var blast=match.settings.templates().get(7);
        tools.reward(match,2,hit,blast,EffectsCheck.online,new int[4],new Random(1));
        assert bursts.equals(List.of(hit.target()));
        int drops=0;
        var seeds=new Random(113);
        for(int i=0;i<512;i++){
            long seed=seeds.nextLong();
            tools.held[0]=null;
            int a=tools.reward(match,2,hit,lucky,EffectsCheck.online,new int[4],new Random(seed));
            var item=tools.held[0];
            tools.held[0]=null;
            int b=tools.reward(match,102,hit,lucky,EffectsCheck.online,new int[4],new Random(seed));
            assert a==b && item==tools.held[0];
            if(item!=null)drops++;
        }
        assert drops>0 && drops<512;
        System.out.println("OFFLINE bell 512 paired draws, item drops="+drops+"; seat, time, distance PASS");
    }
}
