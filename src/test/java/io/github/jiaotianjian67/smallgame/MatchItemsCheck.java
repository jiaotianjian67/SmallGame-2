package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.*;

public final class MatchItemsCheck {
    public static void main(String[] args){
        assert Math.abs(MatchItems.hurtYaw(new Vec3(1,-1,0),0))==180;
        assert MatchItems.hurtYaw(new Vec3(-1,0,0),0)==0;
        assert MatchItems.hurtYaw(new Vec3(0,-1,1),30)==-120;
        assert MatchItems.hurtYaw(new Vec3(0,1,-1),30)==60;
        assert MatchItems.hurtYaw(new Vec3(0,-1,0),90)==0;
        Vec3 impulse=MatchItems.impulse(new Vec3(3,-1,4));
        assert Math.abs(impulse.horizontalDistance()-1.44)<1e-9 && impulse.y==.22;
        UUID a=new UUID(1,1),b=new UUID(1,2);
        var config=JsonParser.parseString("""
            {"arena":{"size":9,"spacing":5,"layers":1,"palette":{"stone":"石头"}},
             "views":{"buttons":[]},
             "rules":{"variables":{},"end":"lastAlive",
                      "events":[{"on":"start","actions":[{"op":"choose"}]}],
                      "modes":[{"id":"test","label":"测试","grant":{"from":1,"every":1}}]}}
            """).getAsJsonObject();
        var pack=new Api.Pack("test","1.0.0","hash","测试","测试","","","test",2,2,1,0,config);
        var r=new Room(pack,1);
        r.add(a,"A",pack);r.add(b,"B",pack);
        assert !MatchItems.present(r,a);
        r.ready(a,true,0);r.ready(b,true,0);r.begin(20);
        r.grantItems();
        assert MatchItems.present(r,a)&&r.hasItem(a);
        assert !MatchItems.present(r,new UUID(1,3));
        assert r.consumeItem(a,21)&&!r.consumeItem(a,21);
        r.grantItems();
        assert !r.consumeItem(a,22);
        r.offline.put(b,60L);
        assert !MatchItems.present(r,b)&&!r.consumeItem(b,22);
        r.offline.remove(b);
        r.game.quit(b,23);
        assert !MatchItems.present(r,b)&&!r.consumeItem(b,23);
        r.finish();
        assert !MatchItems.present(r,a);

        var area=MatchItems.bounds(1,r.game.board());
        var other=MatchItems.bounds(2,r.game.board());
        assert area.contains(512.5,162,.5)&&!area.contains(512,161,-40);
        assert !area.intersects(other)&&!area.contains(517,162,0);
        assert !area.contains(512,157,0)&&!area.contains(512,166,0);
        var start=new Vec3(512,162,0);
        var shot=new MatchItems.Flight(a,start,new Vec3(1.3,0,0),10);
        assert !shot.expired(39)&&shot.expired(40);
        assert shot.step().velocity().y<0&&shot.step().velocity().x<shot.velocity().x;
        var box=new AABB(512.6,161,-.3,513.2,163,.3);
        assert MatchItems.contact(box,start,shot.step().pos()).isPresent();
        assert MatchItems.contact(box,start,new Vec3(512.5,162,0)).isEmpty();
        var inside=new Vec3(512.8,162,0);
        assert MatchItems.contact(box,inside,start).orElseThrow().equals(inside);
        class Capture implements MatchItems.Projection {
            int cleared,players,blocks;
            public void move(Room room,Vec3 point){}
            public void detach(UUID id){}
            public void impact(Vec3 point,boolean player){
                assert point.equals(inside);
                if(player)players++;else blocks++;
            }
            public void clear(){cleared++;}
        }
        for(int mask=0;mask<4;mask++){
            var out=new Capture();
            var f=new MatchItems.Flight(a,start,shot.velocity(),10,out).step();
            f.finish(inside,(mask&1)!=0,(mask&2)!=0);
            assert out.cleared==1&&out.players==(mask&1)&&out.blocks==(mask==2?1:0);
        }
        var expired=new Capture();
        new MatchItems.Flight(a,start,shot.velocity(),10,expired).clear();
        assert expired.cleared==1&&expired.players+expired.blocks==0;
        System.out.println("MatchItemsCheck PASS: eligibility, charges, isolation, expiry, segment collision");
    }
}
