package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.UUID;

public final class OverlayCheck {
    private static void countdown(){
        // A vanilla boss bar interpolates for two ticks. Even and odd deadlines must end at zero.
        for(int length:new int[]{1,2,3,19,20,119,120,121,400}){
            var wire=new Timers.Progress();
            int updates=0;
            float last=wire.outbound(0,length,length,true);
            for(int tick=1;tick<length;tick++){
                float next=wire.outbound(tick,length,length,false);
                if(next>=0){
                    assert next<last;
                    last=next;
                    updates++;
                }
                assert wire.outbound(tick,length,length,false)<0;
            }
            if(length>1)assert last==0;
            if(length<=120)assert updates<=length/2+1;
        }
        var weather=new WinterHub.Weather();
        assert weather.due(null,1,true,1,0);
        for(int t=2;t<=200;t++)assert !weather.due(null,t,true,1,0);
        assert weather.due(null,201,true,1,0);
        assert !weather.due(null,202,false,0,0);
        assert weather.due(null,241,false,0,0);
        var samples=new Timers.Progress();
        assert samples.sample(0,400,400,true)==1f;
        for(int t=1;t<280;t++)
            assert (samples.sample(t,400,400,false)>=0)==(t%5==0);
        assert samples.sample(280,400,400,false)>0;
        assert samples.sample(281,400,400,false)>0;
        for(int duration:new int[]{20,40,100,120}){
            long start=300,end=start+duration;
            float visible=samples.sample(start,end,duration,true);
            assert visible==1f;
            // At 20 TPS the client advances halfway to a new target per tick.
            for(long tick=start+1;tick<end-1;tick++){
                float next=samples.sample(tick,end,duration,false);
                assert next>=0 && next<visible;
                assert samples.sample(tick,end,duration,false)<0;
                visible=(visible+next)*.5f;
            }
            assert Math.abs(visible*duration-1f)<.001f;
            assert samples.sample(end-1,end,duration,false)<0; // zero already targeted
            assert samples.sample(end,end,duration,false)<0;
            assert samples.sample(end,end+400,400,true)==1f;
        }
    }

    public static void main(String[] args) throws Exception {
        countdown();
        var overlay=new Timers.Overlay();
        assert overlay.select(100,100,"").equals("已生存  00:00");
        assert overlay.select(119,100,"")==null;
        assert overlay.select(120,100,"").equals("已生存  00:01");
        assert overlay.select(121,100,"发放").equals("发放");
        overlay.target(122,"目标");
        assert overlay.select(122,100,"发放").equals("目标");
        assert overlay.select(141,100,"发放")==null;
        assert overlay.select(142,100,"发放").equals("发放");
        assert overlay.select(161,100,"").equals("已生存  00:03");
        assert overlay.select(1300,100,"").equals("已生存  01:00");
        overlay.target(1301,"新目标");
        assert overlay.select(1301,100,"道具").equals("新目标");
        assert overlay.select(1321,100,"").equals("已生存  01:01");
        assert overlay.select(1322,100,"道具").equals("道具");
        assert overlay.select(1361,100,"道具")==null;
        assert overlay.select(1362,100,"道具").equals("道具");

        var loader=new Packs(Path.of("build"));
        loader.reload();
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var live=new Timers.Overlay();
        for(String name:new String[]{"colorparty","tntrun"}){
            var pack=loader.all().get(name);
            var room=new Room(pack,1);
            room.add(a,"A",pack);room.add(b,"B",pack);
            room.ready(a,true,100);room.ready(b,true,100);
            room.begin(room.countdown);
            long start=room.start;
            String first=live.update(room,a,start);
            if(room.game.round()>0)assert first.startsWith("目标 · ");
            else assert first.equals("已生存  00:00");
            assert live.update(room,a,start+1)==null;
            assert live.update(room,a,start+20).equals("已生存  00:01");
        }
        System.out.println("OverlayCheck PASS");
    }
}
