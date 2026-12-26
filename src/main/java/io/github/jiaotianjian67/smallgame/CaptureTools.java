package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.CaptureRound.*;

/** Per-round powerups. Only the server adapter supplies positions and visibility. */
final class CaptureTools {
    enum Item {
        FOOD("狗粮","beef"),REACH("大骨头","bone"),BOOTS("极速靴","leather_boots"),
        NET("捕捉网","cobweb"),BELL("幸运铃铛","bell"),DOUBLE("双倍积分","gold_ingot"),FREEZE("定身骨头","bone_meal");
        final String label,icon;
        Item(String label,String icon){this.label=label;this.icon=icon;}
    }
    interface Area {
        List<Request> near(int seat);
        Set<Integer> victims(UUID id);
        default void burst(UUID target){}
        default void status(int seat,TargetMatch.Status status){}
        default void feedback(UUID target,int seat,String theme){}
        void push(UUID target,int seat);
        void freeze(UUID target,int until);
    }
    static String title(String event){
        return switch(event){
            case "fast"->"目标暴走";case "gold"->"黄金时间";case "baby"->"幼年时间";
            case "double"->"双倍积分";case "gather"->"集中补充";case "speed"->"全员加速";
            case "giant"->"巨型目标";default->"";
        };
    }
    String event="";
    Area area;
    final Item[] held;
    final int[] slow;
    final int[][] until;
    CaptureTools(int seats){
        held=new Item[seats];
        slow=new int[seats];
        until=new int[seats][Item.values().length];
    }
    private final BitSet requested=new BitSet();
    boolean active(int seat,Item item,int tick){return tick<until[seat][item.ordinal()];}
    boolean highlight(int seat,int tick,boolean rare,double distanceSquared){
        return seat>=0 && seat<held.length && active(seat,Item.BELL,tick)
                && distanceSquared>=0 && distanceSquared<=144;
    }
    void use(int seat){if(seat>=0 && seat<held.length && held[seat]!=null)requested.set(seat);}
    List<Request> inputs(int tick,Set<Integer> online,CaptureRound round,List<Request> pending){
        var inputs=new ArrayList<Request>();
        var nets=new BitSet();
        for(int seat=requested.nextSetBit(0);seat>=0;seat=requested.nextSetBit(seat+1)){
            Item item=held[seat];
            if(item==null || !online.contains(seat) || !round.available(seat,tick))continue;
            if(item==Item.NET || item==Item.FREEZE){
                var near=area.near(seat);
                if(near.isEmpty())continue;
                if(item==Item.NET){
                    nets.set(seat);
                    inputs.addAll(near.stream().sorted(Comparator.comparingDouble(Request::distance)
                            .thenComparing(Request::target)).limit(5).toList());
                }else for(var r:near)area.freeze(r.target(),tick+30);
            }else until[seat][item.ordinal()]=tick+(item==Item.DOUBLE?120:100);
            held[seat]=null;
        }
        requested.clear();
        for(var r:pending)if(r.seat()>=0 && r.seat()<held.length && !nets.get(r.seat())){
            if(active(r.seat(),Item.REACH,tick))r=new Request(r.seat(),r.target(),Button.EXTENDED,r.empty(),r.visible(),r.distance());
            inputs.add(r);
        }
        return inputs;
    }
    int reward(TargetMatch match,int tick,Contribution e,TargetMatch.Template t,Set<Integer> online,int[] penalties,Random random){
        int seat=e.seat();
        int points=t.points();
        boolean twice=event.equals("double")||active(seat,Item.DOUBLE,tick);
        if(e.complete())switch(t.effect()){
            case "double"->until[seat][Item.DOUBLE.ordinal()]=tick+120;
            case "lucky"->{
                if(held[seat]==null && random.nextBoolean())
                    held[seat]=Item.values()[random.nextInt(Item.values().length)];
                else if(!t.luckyBoth())points=random.nextInt(2,6);
                if(t.luckyBoth())points=random.nextInt(2,6);
            }
            case "slow","blast"->{
                if(area==null)break;
                if(t.selfStatus()!=null){
                    area.status(seat,t.selfStatus());
                    if(t.effect().equals("blast"))area.push(e.target(),seat);
                    break;
                }
                if(t.effect().equals("blast"))area.burst(e.target());
                for(int q:area.victims(e.target())){
                    if(!online.contains(q)||match.team(q)==match.team(seat))continue;
                    if(t.effect().equals("slow"))slow[q]=tick+20;
                    else {if(penalties[q]++==0)area.push(e.target(),q);}
                }
            }
        }
        return twice&&points>0?Math.min(100,2*points):points;
    }
}
