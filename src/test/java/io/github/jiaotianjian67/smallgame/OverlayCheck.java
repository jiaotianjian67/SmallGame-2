package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.UUID;

public final class OverlayCheck {
    public static void main(String[] args) throws Exception {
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
