package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import static io.github.jiaotianjian67.smallgame.SurvivalProbe.*;

final class LavaProbe {
    static void check(Api.Pack pack){
        int pulses=0;
        for(var mode:Room.modes(pack)){
            var game=new Game(pack,List.of(A,B),0,42,mode);
            var s=game.supply.survival;
            assert s.risingLava() && s.damage()!=mode.id().equals("build");
            int scale=mode.id().equals("speed")?2:1;
            int start=2400/scale,end=5400/scale;
            assert s.warning(start-100);
            assert s.radius(start,30)==30 && s.radius(end,30)==2;
            assert s.bottom(start)==-24 && s.bottom(end)==16;
            assert s.exposure(0,foot(31,1),30)==0;
            for(int t=start;t<end;t++){
                double r=s.radius(t,30),h=s.bottom(t);
                assert Math.abs(r-(30-28.0*(t-start)/(end-start)))<1e-8;
                assert h>=s.bottom(t-1);
                assert s.exposure(t,foot(r,h),30)==0;
                int pulse=t%20==0?1:0;
                assert s.exposure(t,foot(r+.01,h),30)==2*pulse;
                if(h> -23.99){
                    assert s.exposure(t,foot(0,h-.01),30)==4*pulse;
                    assert s.exposure(t,foot(r+.01,h-.01),30)==4*pulse;
                }
                pulses+=pulse;
            }
            var effects=new Api.Effects(){
                public void block(Api.Pos p,String id){}
                public void particle(Api.Pos p){}
            };
            game.tick(4200/scale,Map.of(A,foot(29,-1),B,foot(0,1)),effects);
            assert game.alive(A) && game.alive(B);
            game.tick(4200/scale+1,Map.of(A,foot(0,-24),B,foot(0,1)),effects);
            assert game.alive(A);
            game.tick(4200/scale+2,Map.of(A,foot(0,-24.01),B,foot(0,1)),effects);
            assert !game.alive(A) && game.alive(B) && game.done();
        }
        System.out.println("PASS lava/radius, overlap, warning, pulses="+pulses);
    }
    public static void main(String[] args)throws Exception{
        var root=Path.of("lava-test");
        var file=Files.createDirectories(root.resolve("packs")).resolve("luckypillars.zip");
        Files.write(file,CoreProbe.archive(Path.of("lava")));
        var loader=new Packs(root);
        var status=loader.reload();
        var pack=Objects.requireNonNull(loader.all().get(PillarProbe.ID),status);
        check(pack);
        PillarProbe.boards(pack);
        RevisionProbe.check(pack,true);
        PillarProbe.rejected(loader,file,"missing-lava",pack.hash());
    }
}
