package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

import io.github.jiaotianjian67.smallgame.Api.Pos;

/** 房间独占。宿主在服务器线程执行，坐标相对本席原点。 */
public final class PlotField {
    public record Plot(int seat,Pos origin,Pos spawn,Pos viewer,Pos vendor,Pos screen){}
    public interface Host {
        // 须验证模板、下方保护、外圈与锚点，完成前返回 false。
        boolean prepared(UUID owner,Plot plot,String template);
        // 入场清空并隔离背包，退出幂等还原。不得授予全局管理权限。
        void creative(UUID player,boolean enable);
        // 仅接受宿主白名单中的无数据方块状态。流体、重力、TNT 等只做静态展示。
        boolean allowed(String state,boolean floor);
        boolean write(Plot plot,Pos local,String state);
        boolean restore(Plot plot,String template,int budget);
        default void floorNotice(UUID owner,String message){}
    }
    public static final String BASE="minecraft:white_terracotta", AIR="minecraft:air";
    private static final class Board {
        final Plot plot;
        final Map<Pos,String> edits=new HashMap<>();
        String pending;
        int cursor,blocks;
        String current=BASE;
        final LinkedHashMap<String,Integer> uses=new LinkedHashMap<>();
        boolean restored;
        Board(int seat,int stride){
            plot=new Plot(seat,new Pos(seat%8*stride,0,seat/8*stride),new Pos(0,1,0),
                new Pos(0,stride==128?18:8,stride==128?36:17),new Pos(stride==128?34:15,1,0),new Pos(0,10,stride==128?-36:-17));
        }
    }
    private final Host host;
    private final String template;
    private final Map<UUID,Board> boards=new LinkedHashMap<>();
    private final Set<UUID> creative=new HashSet<>();
    private boolean frozen;
    final int side,offset,height;
    private final int CELLS,BATCH,MIN_REMAINING;
    private int changes,remaining;
    void timeLeft(int ticks){remaining=ticks;}
    boolean pendingFloor(){return boards.values().stream().anyMatch(b->b.pending!=null);}
    public record Material(String state,String category,String label){}
    public record Menu(String current,int page,int pages,List<Material> items){}
    public Menu menu(UUID actor,int seat,List<Material> catalog,String category,String query,int page){
        check(!frozen&&creative.contains(actor)&&plot(actor).seat()==seat,"只能更换自己的地皮底板");
        check(catalog.size()<=2048&&query.length()<=48&&page>=0,"换底菜单越界");
        var b=boards.get(actor);
        var list=new ArrayList<Material>();
        String term=query.strip().toLowerCase(Locale.ROOT);
        for(var m:catalog){
            boolean match=switch(category){
                case "全部"->true;
                case "最近","常用"->b.uses.containsKey(m.state());
                default->category.equals(m.category());
            };
            if(match&&(m.label()+" "+m.state()).toLowerCase(Locale.ROOT).contains(term)&&legal(m.state(),true))list.add(m);
        }
        if(category.equals("最近")){
            var order=new ArrayList<>(b.uses.reversed().keySet());
            list.sort(Comparator.comparingInt(m->order.indexOf(m.state())));
        }else if(category.equals("常用"))list.sort(Comparator.comparingInt(m->-b.uses.get(m.state())));
        int pages=Math.max(1,(list.size()+26)/27);
        check(page<pages,"换底菜单页码越界");
        return new Menu(b.pending==null?b.current:b.pending,page,pages,List.copyOf(list.subList(page*27,Math.min(list.size(),page*27+27))));
    }
    PlotField(BuildPlan plan,List<UUID> seats,Host host){
        this(plan.stride(),plan.template(),seats,host);
    }
    PlotField(int stride,String template,List<UUID> seats,Host host){
        this.template=template;this.host=host;
        boolean wide=stride==128&&!template.equals("generated");
        side=wide?64:27;offset=side/2;height=wide?102:32;
        CELLS=side*side;BATCH=wide?192:32;MIN_REMAINING=1+(CELLS+BATCH-1)/BATCH;
        for(var p:seats)boards.put(p,new Board(boards.size(),stride));
    }
    public Plot plot(UUID owner){return boards.get(owner).plot;}
    boolean prepared(){
        for(var e:boards.entrySet())if(!host.prepared(e.getKey(),e.getValue().plot,template))return false;
        return true;
    }
    void grant(UUID owner){
        if(!frozen&&boards.containsKey(owner)&&creative.add(owner))host.creative(owner,true);
    }
    void revoke(UUID owner){
        if(creative.contains(owner)){host.creative(owner,false);creative.remove(owner);}
    }
    private boolean legal(String state,boolean floor){
        return state!=null&&state.length()<=192&&!AIR.equals(state)
            &&state.matches("minecraft:[a-z0-9_]+(\\[[a-z0-9_,=]+\\])?")&&host.allowed(state,floor);
    }
    public boolean floor(UUID actor,int vendorSeat,String state){
        if(frozen||!creative.contains(actor))return false;
        var b=boards.get(actor);
        if(b.plot.seat()!=vendorSeat){
            host.floorNotice(actor,"只能更换自己的地皮底板");return false;
        }
        if(remaining<MIN_REMAINING){
            host.floorNotice(actor,"剩余时间不足，已保留上次底板选择");return false;
        }
        if(!legal(state,true)){host.floorNotice(actor,"这种方块不能用作底板");return false;}
        b.uses.putLast(state,b.uses.getOrDefault(state,0)+1);
        if(b.uses.size()>64)b.uses.pollFirstEntry();
        b.pending=state;b.cursor=0;return true;
    }
    private boolean apply(Board b,Pos p,String state){
        String initial=p.y()==0?BASE:AIR;
        String was=b.edits.getOrDefault(p,initial);
        if(was.equals(state)||!host.write(b.plot,p,state))return false;
        if(state.equals(initial))b.edits.remove(p);else b.edits.put(p,state);
        if(p.y()>0)b.blocks+=(AIR.equals(was)?1:0)-(AIR.equals(state)?1:0);
        return true;
    }
    boolean reshape(UUID actor,Pos pos,String state){
        if(frozen||!creative.contains(actor)||!AIR.equals(state)&&!legal(state,false))return false;
        var b=boards.get(actor);
        return b.edits.containsKey(pos)&&apply(b,pos,state);
    }
    public boolean edit(UUID actor,int seat,Pos p,String state){
        if(frozen||!creative.contains(actor)||p.x()<-offset||p.x()>=side-offset||p.z()<-offset||p.z()>=side-offset||p.y()<0||p.y()>height)return false;
        var b=boards.get(actor);
        if(b.plot.seat()!=seat||changes>=128||!AIR.equals(state)&&(!legal(state,false)||p.y()==0&&!AIR.equals(b.edits.get(p))))return false;
        changes++;
        return apply(b,p,state);
    }
    boolean pair(UUID actor,int seat,Pos a,String first,Pos b,String second){
        if(changes>126||frozen||!creative.contains(actor)||a.equals(b))return false;
        var board=boards.get(actor);
        if(board.plot.seat()!=seat)return false;
        String original=board.edits.getOrDefault(a,a.y()==0?BASE:AIR);
        if(!edit(actor,seat,a,first))return false;
        if(edit(actor,seat,b,second))return true;
        if(!apply(board,a,original))throw new IllegalStateException("双格放置回退失败");
        return false;
    }
    void tick(){
        if(frozen)return;
        changes=0;
        for(var b:boards.values()){
            for(int i=0;i<BATCH&&b.pending!=null;i++){
                var p=new Pos(b.cursor%side-offset,0,b.cursor/side-offset);
                if(!b.pending.equals(b.edits.getOrDefault(p,BASE))&&!apply(b,p,b.pending))continue;
                if(++b.cursor==CELLS){b.current=b.pending;b.pending=null;}
            }
        }
    }
    void observed(UUID owner,Pos pos,String state){
        var b=boards.get(owner);
        if(b==null||frozen)return;
        String initial=pos.y()==0?BASE:AIR;
        String before=b.edits.getOrDefault(pos,initial);
        if(initial.equals(state))b.edits.remove(pos);else b.edits.put(pos,state);
        if(pos.y()>0)b.blocks+=(AIR.equals(before)?1:0)-(AIR.equals(state)?1:0);
    }
    void freeze(){
        frozen=true;
        for(var b:boards.values())b.pending=null;
        RuntimeException failure=null;
        for(var p:List.copyOf(creative))try{revoke(p);}catch(RuntimeException ex){
            if(failure==null)failure=ex;else failure.addSuppressed(ex);
        }
        if(failure!=null)throw failure;
    }
    boolean resetBatch(int budget){
        check(frozen&&creative.isEmpty(),"地皮尚未冻结");
        for(var b:boards.values()){
            var it=b.edits.keySet().iterator();
            while(it.hasNext()){
                if(budget--<=0)return false;
                var p=it.next();
                if(!host.write(b.plot,p,p.y()==0?BASE:AIR))throw new IllegalStateException("地皮恢复失败");
                it.remove();
            }
        }
        return true;
    }
    boolean restore(){
        check(frozen&&creative.isEmpty(),"尚未撤回创造权限");
        boolean ready=true;
        for(var b:boards.values()){
            if(!b.restored)b.restored=host.restore(b.plot,template,32);
            ready&=b.restored;
        }
        return ready;
    }
    public int blocks(UUID p){return boards.get(p).blocks;}
    public Map<Pos,String> snapshot(UUID p){
        check(frozen,"尚未冻结");
        var map=new HashMap<>(boards.get(p).edits);
        for(int x=-offset;x<side-offset;x++)for(int z=-offset;z<side-offset;z++)map.putIfAbsent(new Pos(x,0,z),BASE);
        map.values().removeIf(AIR::equals);
        return Map.copyOf(map);
    }
}
