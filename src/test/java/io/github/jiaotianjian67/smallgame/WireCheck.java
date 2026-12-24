package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.*;

public final class WireCheck {
    private static View sample(long t,String n) {
        return new View("r:3","room","等待准备",
            List.of(new Field("players","人数",n,"minecraft:player_head"),
                    new Field("mode","模式","生存","minecraft:grass_block")),
            List.of(new Button("准备","ready","minecraft:lime_wool"),
                    new Button("退出","leave","minecraft:barrier")),t,1201,0);
    }
    interface Bad {void run() throws IOException;}
    static void reject(Bad test) throws IOException {
        try {test.run(); throw new AssertionError("bad data accepted");}
        catch(IOException expected) {}
    }
    static void check(boolean ok) {if(!ok) throw new AssertionError();}
    public static void main(String[] args) throws IOException {
        check(FairPlay.conflict(Set.of("minecraft","malilib","entityculling","xaerominimap","voxelmap","sodium")::contains).isEmpty());
        for(String id:List.of("litematica","pwt-litematica-printer-wrapper","tweakeroo","minihud","freecam","xaeroworldmap","journeymap","entityglow"))
            check(FairPlay.conflict(id::equals).contains(id));
        check(FairPlay.blockedChannel("xaeroworldmap")&&FairPlay.blockedChannel("journeymap"));
        for(String namespace:List.of("fabric","minecraft","voxelmap","xaerominimap","xaeroworldmap_extra"))
            check(!FairPlay.blockedChannel(namespace));
        check(FairPlay.XAERO.replace("§","").equals("nominimapfairxaero"));
        var settings=com.google.gson.JsonParser.parseString(FairPlay.VOXEL).getAsJsonObject();
        for(String key:List.of("minimapAllowed","worldmapAllowed","radarAllowed","radarPlayersAllowed","map3dAllowed"))
            check(!settings.get(key).getAsBoolean());
        var first=sample(1,"1/8");
        byte[] full=Frames.encode(null,first,false);
        var base=Frames.decode(null,full);
        check(base.view().equals(first));
        check("right".equals(first.fields().getFirst().region()));
        var original=first.fields().getFirst();
        var left=new Field(original.id(),original.label(),original.value(),original.icon(),"left");
        var split=new View(first.key(),first.page(),first.title(),List.of(left,first.fields().getLast()),
            first.buttons(),first.now(),first.deadline(),first.started());
        check(Frames.decode(null,Frames.encode(null,split,false)).view().equals(split));
        var moved=Frames.decode(base,Frames.encode(base,split,false));
        check(moved.view().equals(split));
        check(Frames.decode(moved,Frames.encode(moved,first,false)).view().equals(first));
        byte[] reopen=Frames.encode(base,first,true);
        check(Frames.decode(base,reopen).view().equals(first));
        byte[] delta=Frames.encode(base,sample(2,"2/8"),false);
        var step=Frames.decode(base,delta);
        check(step.view().equals(sample(2,"2/8")) && delta.length<full.length);
        reject(()->Frames.decode(step,delta));
        reject(()->Frames.decode(null,delta));
        reject(()->Frames.decode(null,Arrays.copyOf(full,full.length-1)));
        reject(()->Frames.decode(null,Arrays.copyOf(full,full.length+1)));
        reject(()->Frames.decode(null,new byte[Frames.MAX+1]));
        var removed=new View("r:4","room","测试",List.of(),List.of(),3,0,0);
        var empty=Frames.decode(step,Frames.encode(step,removed,false));
        check(empty.view().equals(removed));
        var again=Frames.decode(empty,Frames.encode(empty,first,false));
        check(again.view().equals(first));
        var intent=Frames.request(Frames.ACTION,1,"r:3","ready");
        check(Frames.readRequest(intent).equals(new Frames.Request(Frames.ACTION,1,"r:3","ready")));
        check(Frames.hello(Frames.OFFER)&&!Frames.hello(Frames.ACCEPT));
        check(!Frames.hello(new byte[]{5,2,0,3})&&!Frames.hello(new byte[]{5,1,0,1}));
        check(!Frames.hello(new byte[0])&&Frames.retryDelay(1)==10&&Frames.retryDelay(50)==100);
        reject(()->Frames.readRequest(Frames.OFFER));
        reject(()->Frames.readRequest(new byte[Frames.MAX_UP+1]));
        int all=0,diff=0,frames=0;
        Frames.State last=null;
        for(int t=1;t<=1200;t++) {
            var v=sample(t,t<=600?"1/8":"2/8");
            all+=Frames.encode(null,v,false).length;
            var bytes=Frames.encode(last,v,false);
            if(bytes!=null) {
                frames++; diff+=bytes.length;
                last=Frames.decode(last,bytes);
                check(last.view().equals(v));
            }
            check(Frames.encode(base,sample(t,"1/8"),false)==null);
        }
        check(frames==2 && diff==full.length+delta.length && diff<all);
        System.out.printf("WireCheck PASS Application bytes only: hello up 1/%d ack down 1/%d first 1/%d reopen 1/%d changed 1/%d intent up 1/%d clock only after snapshot 0/0 idle 0/0%n",
            Frames.OFFER.length,Frames.ACCEPT.length,full.length,reopen.length,delta.length,intent.length);
        System.out.printf("Simulated 60s + one change: full 1200/%d delta %d/%d%n",all,frames,diff);
    }
}
