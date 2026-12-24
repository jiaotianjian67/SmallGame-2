package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.util.*;
import net.minecraft.world.phys.*;

public final class ContactCheck {
    static void assisted(UUID a,UUID b,Vec3 eye,Vec3 direction,AABB edge){
        var data=OwnershipCheck.sample();
        var cfg=data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("ownership");
        var fields=JsonParser.parseString("""
            {"horizontal":25,"vertical":15,"rewind":3,"angle":8,"overlapLock":false,"feedbackTicks":12}
            """).getAsJsonObject();
        cfg.add("assist",fields);
        try{Schema.validate(data,"undeclared");throw new AssertionError();}catch(IllegalArgumentException ok){}
        data.getAsJsonObject("manifest").getAsJsonArray("requires").add("rules:transfer_assist");
        Schema.validate(data,"valid");
        for(String key:List.copyOf(fields.keySet())){
            var value=fields.remove(key);
            try{Schema.validate(data,"missing");throw new AssertionError(key);}catch(IllegalArgumentException ok){}
            fields.addProperty(key,101);
            try{Schema.validate(data,"invalid");throw new AssertionError(key);}catch(IllegalArgumentException ok){}
            fields.add(key,value);
        }
        var state=new Ownership(cfg,List.of(a,b),0,42);
        var assist=state.assist;
        var c=new Contact();
        var from=state.holds(a)?a:b;
        var to=from==a?b:a;
        assert c.handoff(state,from,to,1,true);
        assert state.refusal(to,from,10).equals("冷却剩余 1 刻");
        assert state.refusal(to,from,15).equals("保护剩余 1 刻");
        assert c.handoff(state,to,from,16,true);
        c.swing(a,5);c.block(a,5);c.swing(a,6);
        assert c.drain(6).isEmpty();
        c.swing(a,7);c.swing(a,7);
        assert c.drain(7).equals(List.of(a))&&c.drain(7).isEmpty();
        c.swing(a,8);c.swing(b,9);
        assert c.drain(9).equals(List.of(b));
        c.swing(a,10);
        c.remove(a);
        assert c.drain(10).isEmpty();
        c.block(b,11);c.swing(b,11);c.swing(b,12);
        assert c.drain(12).isEmpty();
        c.swing(b,13);assert c.first(b,13);
        c.close();
        assert c.drain(13).isEmpty()&&c.first(b,13);
        assert TransferAim.window(0,3)==0&&TransferAim.window(50,3)==1&&TransferAim.window(100,3)==2
            &&TransferAim.window(500,3)==3&&TransferAim.window(150,0)==0;
        var source=new TransferAim.Body(1,eye,direction,edge.move(0,0,-2.8));
        var bodies=new LinkedHashMap<UUID,TransferAim.Body>();
        bodies.put(a,source);
        var frame=new TransferAim.Frame(1,1,bodies);
        for(double offset:new double[]{0,.5,.6,1}){
            bodies.put(b,new TransferAim.Body(2,eye,direction,edge.move(offset,0,0)));
            var hit=TransferAim.aim(frame,a,source,2,4,assist,(x,y)->false);
            assert (hit!=null)==(offset<=.5);
            assert (TransferAim.aim(frame,a,source,-1,4,assist,(x,y)->false)!=null)==(offset<=.6);
            assert TransferAim.aim(frame,a,source,3,4,assist,(x,y)->false)==null;
            assert TransferAim.aim(frame,a,source,2,4,assist,(x,y)->true)==null;
        }
        bodies.put(b,new TransferAim.Body(2,eye,direction,edge.move(0,0,-5)));
        assert TransferAim.aim(frame,a,source,-1,4,assist,(x,y)->false)==null;
        bodies.put(b,new TransferAim.Body(2,eye,direction,edge.move(0,0,1.501)));
        assert TransferAim.aim(frame,a,source,2,4,assist,(x,y)->false)==null;
        bodies.put(b,new TransferAim.Body(2,eye,direction,edge));
        var third=new UUID(1,3);
        bodies.put(third,new TransferAim.Body(3,eye,direction,edge.move(0,0,-1)));
        assert TransferAim.aim(frame,a,source,2,4,assist,(x,y)->false)==null;
        assert TransferAim.aim(frame,a,source,-1,4,assist,(x,y)->false).id().equals(third);
        bodies.put(third,new TransferAim.Body(3,eye,direction,edge));
        assert TransferAim.aim(frame,a,source,-1,4,assist,(x,y)->false).id().equals(b);
        assert TransferAim.aim(frame,a,source,3,4,assist,(x,y)->false)==null;
    }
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
        assisted(a,b,eye,direction,edge);
        System.out.println("ContactCheck PASS: inclusive reach, first hit, occlusion, per-tick input, separation, deadline");
    }
}
