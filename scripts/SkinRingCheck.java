package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;

public class SkinRingCheck {
    public static void main(String[] args)throws Exception{
        var path=Files.createTempDirectory("smallgame-skin");
        var file=path.resolve("smallgame-panel-skin.txt");
        try{
            PanelSkin.load(path);assert PanelSkin.winter();
            PanelSkin.select(PanelSkin.CLASSIC);assert !PanelSkin.temporary;
            PanelSkin.load(path);assert !PanelSkin.winter();
            PanelSkin.select(PanelSkin.CHRISTMAS);
            PanelSkin.load(path);assert PanelSkin.winter();
            Files.writeString(file,"unknown");
            PanelSkin.load(path);assert PanelSkin.winter();
            PanelSkin.load(file);PanelSkin.select(PanelSkin.CLASSIC);
            assert !PanelSkin.winter()&&PanelSkin.temporary;
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(path);}
        assert CareerRing.of(0,0).empty();
        for(int i=0;i<=100;i++){
            var r=CareerRing.of(100,i);
            int all=0,wins=0;
            for(var s:r.spans()){
                assert s.left()<s.right()&&s.left()>=-29&&s.right()<=29;
                all+=s.right()-s.left();
                if(s.win())wins+=s.right()-s.left();
            }
            assert Math.abs(wins/(double)all-i*.01)<.006;
            assert r.other().equals(""+(100-i));
        }
        System.out.println("SkinRingCheck PASS config, fallback, zero and 101 shares");
    }
}
