package io.github.jiaotianjian67.smallgame;

public class PanelFlowCheck {
    public static void main(String[] args){
        int cases=0;
        for(int width:new int[]{427,444,512,545,546,589,590,598,853,1440})for(int height:new int[]{320,336,480}){
            var frame=PanelFlow.fit(width,height);
            int w=frame.w(),h=frame.h();
            assert h==286&&w==Math.min(486,width-60);
            assert frame.x()>=8&&frame.x()+w+52<=width;
            assert frame.y()*2+h==height;
            assert PanelFlow.COLUMNS==3&&PanelFlow.PREVIEW==92;
            assert (w-82-PanelFlow.PREVIEW-9)/PanelFlow.COLUMNS-3>=58;
            for(int count=1;count<=4;count++){
                assert PanelFlow.roomColumns(count)==count;
                assert h-23-22-5-49>=17+39+3*21+25+35;
                assert (w-16-(count-1)*4)/count>=84;
                assert 91+10*12<=h-69&&127+6*14<=h-69;
                for(double seconds:new double[]{0,3.9,4.1,60,3600})
                    assert PanelFlow.snowCount(seconds)>0;
                cases++;
            }
        }
        System.out.println("PanelFlowCheck PASS "+cases+" layouts");
    }
}
