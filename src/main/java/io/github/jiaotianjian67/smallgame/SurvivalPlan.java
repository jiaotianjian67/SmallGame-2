package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

record SurvivalPlan(boolean risingLava,boolean shrinkOnly,boolean damage,boolean push,int protection,int duration,int overtime,int finalRadius,List<Node> curve) {
    record Node(int tick,int height){}
    boolean gradualBorder(){return risingLava||shrinkOnly;}
    static SurvivalPlan read(JsonObject o){return read(o,false);}
    static SurvivalPlan read(JsonObject o,boolean pillars){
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
        // Heights are monotone and start at -24, so the last node proves a flat floor.
        boolean flat=pillars&&!o.has("risingLava")&&height==-24;
        return new SurvivalPlan(o.has("risingLava"),flat,o.get("damage").getAsBoolean(),o.has("push")&&o.get("push").getAsBoolean(),protection,duration,extra,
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
        int start=gradualBorder()?duration/2:duration;
        return outer-(outer-finalRadius)*Math.clamp((tick-start)/(double)(duration+overtime-start),0,1);
    }
    int exposure(long tick,Api.Foot f,int outer){
        if(!gradualBorder()||tick<protection||tick%20!=0||f.y()<-24)return 0;
        if(risingLava&&f.y()<bottom(tick))return 4;
        return distance(f)>radius(tick,outer)+1e-6?2:0;
    }
    private double distance(Api.Foot f){return shrinkOnly?Math.max(Math.abs(f.x()-.5),Math.abs(f.z()-.5)):Math.hypot(f.x()-.5,f.z()-.5);}
    String danger(long tick,Api.Foot f,int outer){
        if(f.y()<bottom(tick))return "虚空";
        return distance(f)>radius(tick,outer)+1e-6?"越界":"";
    }
    String warningText(){
        if(shrinkOnly)return "安全区即将缩小，请向中心移动";
        return risingLava?"岩浆即将上涨或安全区缩小，请向中心高处移动":"虚空或边界即将收缩，请向中心高处移动";
    }
    boolean warning(long t){
        if(t==(gradualBorder()?duration/2:duration)-100)return true;
        for(int i=1;i<curve.size();i++){
            var a=curve.get(i-1);
            if(curve.get(i).height>a.height&&t==Math.max(0,a.tick-100))return true;
        }
        return false;
    }
}
