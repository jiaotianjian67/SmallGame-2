package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.util.*;
import net.minecraft.world.phys.*;

public final class ContactCheck {
    public static void main(String[] args){
        var eye=new Vec3(512.5,162.62,.5);
        var direction=new Vec3(0,0,1);
        var edge=new AABB(512.2,161,3,512.8,162.8,3.6);
        var extended=new Contact.Ray(eye,direction,40,Double.POSITIVE_INFINITY);
        extended.consider(8,edge.move(0,0,1.501));
        assert !extended.matches(8);
        extended.consider(9,edge.move(0,0,1.5));
        assert extended.matches(9);
        var ray=new Contact.Ray(eye,direction,25,Double.POSITIVE_INFINITY);
        ray.consider(1,edge.move(0,0,.0000001));
        ray.consider(2,edge.move(1,0,-1));
        assert !ray.matches(1)&&!ray.matches(2)&&!ray.matches(-1);
        ray.consider(3,edge);
        assert ray.matches(3);
        ray.consider(4,edge.move(0,0,-1));
        ray.consider(5,edge.move(0,0,-1));
        assert ray.matches(4)&&!ray.matches(5)&&!ray.matches(3);
        ray.consider(6,edge.move(0,0,-2.8));
        assert ray.matches(6);
        var blocked=new Contact.Ray(eye,direction,25,1);
        blocked.consider(7,edge);
        assert !blocked.matches(7);
        var contact=new Contact();
        var a=new UUID(1,1);
        var b=new UUID(1,2);
        assert contact.first(a,1)&&!contact.first(a,1)&&contact.first(b,1)&&contact.first(a,2);
        assert new Contact().first(a,1);
        assert contact.pushReady(a,1)&&!contact.pushReady(a,10)&&contact.pushReady(a,11);
        assert contact.pushReady(b,1);
        assert Contact.knockback(new Vec3(0,-1,1)).equals(new Vec3(0,.22,.4));
        assert Contact.knockback(new Vec3(-1,1,0)).equals(new Vec3(-.4,.22,0));

        var config=JsonParser.parseString("""
            {"startTicks":400,"decreaseTicks":40,"minTicks":120,"randomMinPercent":100,
            "hidden":false,"counts":[{"from":2,"count":1}],"rangeTenths":25,"cooldownTicks":10,
            "immunityTicks":30,"duelImmunityTicks":15,"item":"minecraft:baked_potato","warningTicks":[100,40]}
            """).getAsJsonObject();
        var state=new Ownership(config,List.of(a,b),0,123);
        var from=state.holders().iterator().next();
        var to=from.equals(a)?b:a;
        assert !contact.handoff(state,from,new UUID(1,3),1,false);
        assert contact.handoff(state,from,to,1,true);
        assert !contact.handoff(state,to,from,16,true);
        assert !contact.handoff(state,to,from,17,true);
        assert contact.handoff(state,to,from,18,false);
        assert !contact.handoff(state,from,to,32,true);
        assert contact.handoff(state,from,to,33,true);
        assert !contact.handoff(state,to,from,400,false);
        System.out.println("ContactCheck PASS: inclusive reach, first hit, occlusion, per-tick input, separation, deadline");
    }
}
