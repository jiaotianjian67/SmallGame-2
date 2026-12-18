package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** 房间私有的领地事件与单槽拾取。只产生候选格，记分统一经过 Territory。 */
final class AreaTools {
    enum Tool {
        BRUSH("大画笔"), BUCKET("油漆桶"), SPEED("极速颜料"), SHIELD("保护"),
        ERASE("橡皮擦"), RAINBOW("彩虹画笔"), GIFT("礼物"), STAR("星星"), SHOT("颜料雪球"), DASH("染色冲刺");
        final String label;
        Tool(String label){this.label=label;}
    }
    enum Event {
        NONE("无"), BRUSH("双倍画笔"), SPEED("极速时刻"), CENTER("中心增强"),
        RAIN("颜料雨"), FADE("地板褪色"), LOCK("领地锁定"), FINAL("最后冲刺"),
        GIFTS("礼物雨"), STARS("星星"), ICE("冰面");
        final String label;
        Event(String label){this.label=label;}
    }
    final Territory board;
    final boolean winter;
    final Random rng;
    final List<Pos> tiles;
    final Map<Pos,Tool> drops=new LinkedHashMap<>();
    final Map<UUID,Tool> held=new HashMap<>();
    final Map<UUID,Integer> ready=new HashMap<>(),brush=new HashMap<>(),speed=new HashMap<>(),
        shield=new HashMap<>(),rainbow=new HashMap<>();
    final Map<Pos,Integer> locks=new HashMap<>();
    final Map<UUID,Tool> queued=new HashMap<>();
    record Path(List<Pos> cells,int due){}
    final Map<UUID,Path> paths=new HashMap<>();
    final Map<UUID,Path> airborne=new HashMap<>();
    record Point(double x,double y,double z){}
    final Map<UUID,List<Point>> arcs=new HashMap<>();
    final Map<UUID,Foot> lastFeet=new HashMap<>();
    Event event=Event.NONE,last=Event.NONE;
    int until;
    AreaTools(Territory board,boolean winter,long seed){
        this.board=board;
        this.winter=winter;
        this.rng=new Random(~seed);
        this.tiles=board.cells.stream().sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z)).toList();
    }
    boolean use(UUID id){
        Tool tool=held.get(id);
        return tool!=null&&((tool!=Tool.SHOT&&tool!=Tool.DASH)||paths.containsKey(id))&&!board.ended&&board.now>=ready.getOrDefault(id,0)
            &&!board.inputs.containsKey(id)&&queued.putIfAbsent(id,tool)==null;
    }
    private Tool draw(){
        if(rng.nextInt(20)==0)return Tool.RAINBOW;
        return switch(rng.nextInt(7)){
            case 5 -> Tool.SHOT;
            case 6 -> Tool.DASH;
            default -> Tool.values()[rng.nextInt(5)];
        };
    }
    void drop(Tool tool){
        if(drops.size()>=8)return;
        int start=rng.nextInt(tiles.size());
        for(int i=0;i<=8;i++)if(drops.putIfAbsent(tiles.get((i+start)%tiles.size()),tool)==null)return;
    }
    void schedule(int tick,Set<Pos> clear){
        if(tick>=board.duration)return;
        if(tick>=until)event=Event.NONE;
        if(tick>=board.duration-200){
            event=Event.FINAL;
            until=board.duration;
            return;
        }
        if(tick%160==0)drop(winter?Tool.GIFT:draw());
        if(tick%400!=0)return;
        var choices=new ArrayList<>(List.of(Event.BRUSH,Event.SPEED,Event.CENTER,Event.RAIN,Event.FADE,Event.LOCK));
        if(winter)choices.addAll(List.of(Event.GIFTS,Event.STARS,Event.ICE));
        choices.remove(last);
        event=last=choices.get(rng.nextInt(choices.size()));
        until=tick+120;
        if(event==Event.RAIN||event==Event.GIFTS||event==Event.STARS)
            for(int j=0;j<8;j++)drop(event==Event.GIFTS?Tool.GIFT:event==Event.STARS?Tool.STAR:draw());
        if(event==Event.FADE){
            Pos p=tiles.get(rng.nextInt(tiles.size()));
            for(Pos q:area(p,2))if(!protectedAt(q))clear.add(q);
        }
    }
    boolean protectedAt(Pos p){return event==Event.LOCK||locks.getOrDefault(p,0)>board.now;}
    boolean fast(UUID id){
        return event==Event.SPEED||event==Event.FINAL||speed.getOrDefault(id,0)>board.now;
    }
    List<Pos> area(Pos center,int radius){
        var result=new ArrayList<Pos>();
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            Pos p=new Pos(center.x()+x,0,center.z()+z);
            if(board.cells.contains(p))result.add(p);
        }
        return result;
    }
    List<Territory.Hit> expand(int tick,Set<UUID> active,Map<UUID,Foot> feet,Set<Pos> clear){
        locks.values().removeIf(end->end<=tick);
        schedule(tick,clear);
        var hits=new ArrayList<Territory.Hit>();
        for(UUID id:board.seats){
            if(!active.contains(id)){held.remove(id);airborne.remove(id);continue;}
            Foot f=feet.get(id);
            if(f==null||!Double.isFinite(f.x()+f.y()+f.z())){airborne.remove(id);continue;}
            Pos p=new Pos((int)Math.floor(f.x()),0,(int)Math.floor(f.z()));
            boolean near=board.cells.contains(p)&&Math.abs(f.y()-1)<.6;
            Tool item=queued.get(id);
            Territory.Hit hit=board.inputs.get(id);
            Path shot=airborne.get(id);
            if(shot!=null&&tick>=shot.due){
                airborne.remove(id);
                for(Pos q:area(shot.cells.getLast(),1))add(hits,id,f,q);
            }
            if(item!=null&&near){
                held.remove(id);
                ready.put(id,tick+40);
                if(item==Tool.GIFT)item=Tool.values()[rng.nextInt(6)];
                switch(item){
                    case SHOT -> airborne.put(id,paths.get(id));
                    case DASH -> {for(Pos q:paths.get(id).cells)add(hits,id,f,q);}
                    case BRUSH -> brush.put(id,tick+100);
                    case SHIELD -> shield.put(id,tick+100);
                    case SPEED -> speed.put(id,tick+120);
                    case RAINBOW -> rainbow.put(id,tick+100);
                    case STAR -> {brush.put(id,tick+100);speed.put(id,tick+100);}
                    case BUCKET -> hit=new Territory.Hit(id,p,0);
                    case ERASE -> {
                        for(Pos q:area(p,2))if(!protectedAt(q)&&board.owners.getOrDefault(q,-1)!=board.owner(id))clear.add(q);
                    }
                    default -> throw new IllegalStateException();
                }
            }else if(near&&!held.containsKey(id)&&drops.containsKey(p))held.put(id,drops.remove(p));
            if(hit==null)continue;
            Pos center=hit.cell();
            boolean wide=event==Event.BRUSH||event==Event.FINAL||brush.getOrDefault(id,0)>tick||
                event==Event.CENTER&&Math.abs(center.x())<=3&&Math.abs(center.z())<=3;
            int radius=item==Tool.BUCKET||rainbow.getOrDefault(id,0)>tick?2:wide?1:0;
            for(Pos q:area(center,radius)){
                double x=f.x()-q.x()-.5,y=f.y()-.5,z=f.z()-q.z()-.5;
                hits.add(new Territory.Hit(id,q,x*x+y*y+z*z));
            }
        }
        arcs.keySet().retainAll(airborne.keySet());
        paths.clear();queued.clear();
        return hits;
    }
    private static void add(List<Territory.Hit> hits,UUID id,Foot f,Pos q){
        double x=f.x()-q.x()-.5,y=f.y()-.5,z=f.z()-q.z()-.5;
        hits.add(new Territory.Hit(id,q,x*x+y*y+z*z));
    }
    void clear(){
        airborne.clear();paths.clear();lastFeet.clear();arcs.clear();
        held.clear();drops.clear();queued.clear();locks.clear();ready.clear();
        brush.clear();speed.clear();shield.clear();rainbow.clear();event=Event.NONE;
    }
}
