package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

/** Immutable local coordinates. The room adapter owns world and chunk access. */
final class IslandPlan {
    record Cell(Pos pos, int marker) {}
    final List<Pos> seats;
    final List<Cell> cells;
    final int boundary;

    IslandPlan(int players, int radius, int width, List<Pos> centers) {
        this(players,radius,width,centers,false);
    }
    private IslandPlan(int players,int radius,int width,List<Pos> centers,boolean pillars) {
        if (players < 1 || players > 16 || centers.size() != players)
            throw new IllegalArgumentException("arena.islands 出生点须与 1–16 人逐一对应");
        if (radius < 7 || radius > 25 || (pillars ? width!=0 : width < 5 || width > 9 || width % 2 == 0))
            throw new IllegalArgumentException("arena.islands 半径 7–25，中心边长 5、7 或 9");
        boundary = pillars?30:radius + 12;
        seats = List.copyOf(centers);
        var occupied = new HashSet<Pos>();
        var result = new ArrayList<Cell>();
        int h = pillars?-1:width / 2;
        if(pillars)for(int x=-30;x<=30;x++)for(int z=-30;z<=30;z++)
            if(x*x+z*z<=900)result.add(new Cell(new Pos(x,-25,z),-1));
        int half=pillars?0:1;
        for (int x=-h; x<=h; x++) for (int z=-h; z<=h; z++) {
            var p = new Pos(x,0,z);
            occupied.add(p);
            result.add(new Cell(p,0));
        }
        for (int i=0; i<players; i++) {
            Pos seat = seats.get(i);
            if (seat.y()!=0 || Math.abs(Math.hypot(seat.x(),seat.z())-radius)>Math.sqrt(0.5))
                throw new IllegalArgumentException("arena.islands.seats["+i+"] 须为柱顶半径内的整数落点");
            for (int y=-19; y<=0; y++) for (int x=-half; x<=half; x++) for (int z=-half; z<=half; z++) {
                Pos p = new Pos(seat.x()+x,y,seat.z()+z);
                if (!occupied.add(p)) throw new IllegalArgumentException("arena.islands.seats["+i+"] 柱体重叠");
                result.add(new Cell(p,i+1));
            }
        }
        cells = List.copyOf(result);
    }

    static IslandPlan read(com.google.gson.JsonObject arena,int n) {
        var configs=arena.getAsJsonArray("islands");
        if(configs.size()!=16 || n<1 || n>16)throw new IllegalArgumentException("arena.islands 需要 1–16 人各一份布局");
        var config=configs.get(n-1).getAsJsonObject();
        Schema.keys(config,"radius width seats");
        var centers=new ArrayList<Pos>();
        for(var item:config.getAsJsonArray("seats")){
            var point=item.getAsJsonObject();
            Schema.keys(point,"x z");
            centers.add(new Pos(Schema.exact(point,"x",-25,25),0,Schema.exact(point,"z",-25,25)));
        }
        return new IslandPlan(n,Schema.exact(config,"radius",7,25),Schema.exact(config,"width",0,9),centers,arena.has("pillars"));
    }
    Map<Pos,String> blocks(com.google.gson.JsonObject arena){
        var result=new LinkedHashMap<Pos,String>();
        var tops=arena.getAsJsonArray("tops");
        for(Cell cell:cells){
            String key=arena.has("pillars")?(cell.marker<0?"glass":"bedrock"):cell.marker==0?Schema.str(arena,"center"):cell.pos.y()<0?Schema.str(arena,"body"):
                    tops.get(cell.marker-1).getAsString();
            result.put(cell.pos,"minecraft:"+key);
        }
        return Collections.unmodifiableMap(result);
    }

    interface Site {
        boolean loaded(Pos pos);
        boolean empty(Pos pos);
        boolean owns(Cell cell);
        // false means no write. Undo must be idempotent and reject foreign replacements.
        boolean place(Cell cell);
        boolean undo(Cell cell);
    }

    enum State { BUILDING, READY, CLEARING, CLEARED }

    final class Build {
        private final Site site;
        private int count;
        private long last = Long.MIN_VALUE;
        private State state = State.BUILDING;

        Build(Site site) { this.site = Objects.requireNonNull(site); }
        void cancel() { if (state != State.CLEARED) state = State.CLEARING; }

        State step(long tick) {
            if (tick <= last || state == State.CLEARED || state == State.READY) return state;
            last = tick;
            for (int i=0; i<128; i++) {
                if (state == State.CLEARING) {
                    if (count==0) break;
                    Cell cell = cells.get(count-1);
                    if (!site.loaded(cell.pos()) || !site.undo(cell)) break;
                    count--;
                } else {
                    Cell cell = cells.get(count);
                    if (!site.loaded(cell.pos())) break;
                    if (!site.empty(cell.pos())) { cancel(); break; }
                    count++;
                    try {
                        if (!site.place(cell)) { count--; cancel(); break; }
                    } catch (RuntimeException e) {
                        cancel();
                        throw e;
                    }
                    if (count == cells.size()) {
                        state = State.READY;
                        break;
                    }
                }
            }
            if (state == State.CLEARING && count == 0) state = State.CLEARED;
            return state;
        }

        boolean canSpawn() {
            if (state != State.READY) return false;
            for (Cell cell : cells) if (!site.loaded(cell.pos()) || !site.owns(cell)) return false;
            for (Pos p : seats) for (int y=1; y<=2; y++) {
                var above = new Pos(p.x(),y,p.z());
                if (!site.loaded(above) || !site.empty(above)) return false;
            }
            return true;
        }
    }
}
