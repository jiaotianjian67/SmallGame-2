package io.github.jiaotianjian67.smallgame;

import java.util.List;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class GrantDisplayCheck {
    private static View frame(long now,Field... fields){
        return new View("a","hud","双时限",List.of(fields),List.of(),now,1200,100);
    }
    public static void main(String[] args) throws Exception {
        var first=GrantClock.field(300,200);
        assert first.value().equals("每 10 秒发放");
        assert GrantClock.period(25).equals("每 1.25 秒发放");
        assert GrantClock.end(first)==300;
        assert GrantClock.remaining(300,100).equals("下次道具  10 秒");
        assert GrantClock.remaining(300,299).endsWith("1 秒");
        assert GrantClock.remaining(300,301).endsWith("0 秒");
        var old=new Field("time","生存","00:01","");
        assert GrantClock.end(old)==0;
        for(String invalid:List.of("sg:grant:","sg:grant:abc","sg:grant:-1","sg:grant:999999999999999999999")){
            assert GrantClock.end(new Field(invalid,"","",""))==0;
        }
        var state=Frames.decode(null,Frames.encode(null,frame(100,old,first),false));
        assert state.view().deadline()==1200;
        assert GrantClock.end(state.view().fields().getLast())==300;
        assert Frames.encode(state,frame(150,old,first),false)==null;
        var next=GrantClock.field(500,200);
        var notice=new Field("sg:notice","道具","获得道具 · 二段跳羽毛","","left");
        state=Frames.decode(state,Frames.encode(state,frame(300,old,next,notice),false));
        assert state.view().deadline()==1200&&state.view().started()==100;
        assert state.view().fields().equals(List.of(old,next,notice));
        state=Frames.decode(state,Frames.encode(state,frame(340,old,next),false));
        assert state.view().fields().equals(List.of(old,next));
        state=Frames.decode(state,Frames.encode(state,frame(345,old),false));
        assert state.view().fields().equals(List.of(old));
        System.out.println("GrantDisplayCheck PASS: independent deadlines, legacy text, delta suppression, notice removal");
    }
}
