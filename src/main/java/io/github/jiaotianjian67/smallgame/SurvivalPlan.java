package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

record SurvivalPlan(boolean risingLava,boolean damage,boolean push,int protection,int duration,int overtime,int finalRadius,List<Node> curve) {
    record Node(int tick,int height){}
    static SurvivalPlan read(JsonObject o){
        keys(o,"risingLava damage push protection duration overtime finalRadius curve");
        check(o.get("damage") instanceof JsonPrimitive p&&p.isBoolean(),"survival.damage 必须为布尔值");
        int duration=exact(o,"duration",400,72000), extra=exact(o,"overtime",100,1200);
        int protection=exact(o,"protection",0,200);
        var nodes=new ArrayList<Node>();int tick=-1,height=-24;
        check(o.has("curve")&&o.get("curve").isJsonArray(),"缺少 survival.curve");
        for(var entry:o.getAsJsonArray("curve")){
            var point=entry.getAsJsonObject();keys(point,"tick height");
            tick=exact(point,"tick",tick+1,duration+extra);
            height=exact(point,"height",height,16);
            nodes.add(new Node(tick,height));
        }
        check(nodes.size()>=2&&nodes.size()<=8&&nodes.getFirst().equals(new Node(0,-24))&&tick==duration+extra,
            "虚空曲线需 2–8 个递增节点，从 (0,-24) 到加时结束");
        if(o.has("push"))check(o.get("push") instanceof JsonPrimitive p&&p.isBoolean(),"survival.push 须为布尔值");
        if(o.has("risingLava"))check(new JsonPrimitive(true).equals(o.get("risingLava")),"risingLava 只能为 true");
        return new SurvivalPlan(o.has("risingLava"),o.get("damage").getAsBoolean(),o.has("push")&&o.get("push").getAsBoolean(),protection,duration,extra,
            exact(o,"finalRadius",1,18),List.copyOf(nodes));
    }
    double bottom(long tick){
        for(int i=1;i<curve.size();i++){
            Node b=curve.get(i),a=curve.get(i-1);
            if(tick<=b.tick)return a.height+(b.height-a.height)*(double)Math.max(0,tick-a.tick)/(b.tick-a.tick);
        }
        return curve.getLast().height;
    }
    double radius(long tick,int outer){
        int start=risingLava?duration/2:duration;
        return outer-(outer-finalRadius)*Math.clamp((tick-start)/(double)(duration+overtime-start),0,1);
    }
    int exposure(long tick,Api.Foot f,int outer){
        if(!risingLava||tick<protection||tick%20!=0||f.y()<-24)return 0;
        if(f.y()<bottom(tick))return 4;
        return Math.hypot(f.x()-.5,f.z()-.5)>radius(tick,outer)+1e-6?2:0;
    }
    String danger(long tick,Api.Foot f,int outer){
        if(f.y()<bottom(tick))return "虚空";
        return Math.hypot(f.x()-.5,f.z()-.5)>radius(tick,outer)+1e-6?"越界":"";
    }
    boolean warning(long t){
        if(t==(risingLava?duration/2:duration)-100)return true;
        for(int i=1;i<curve.size();i++){
            var a=curve.get(i-1);
            if(curve.get(i).height>a.height&&t==Math.max(0,a.tick-100))return true;
        }
        return false;
    }
}
