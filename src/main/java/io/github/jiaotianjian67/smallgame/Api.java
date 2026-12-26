package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonObject;

public final class Api {
    public record Pack(String id, String version, String hash, String name, String mode,
        String description, String icon, String alias, int min, int max, int countdown,
        int grace, JsonObject data) {
        public Pack { data=data.deepCopy(); }
        boolean searchPool(){return data.has("arena")&&arenaHas("searchPool");}
        String mapPool(){return data.getAsJsonObject("arena").getAsJsonObject(searchPool()?"searchPool":"mapPool").get("pool").getAsString();}
        boolean mapped(){return data.has("arena")&&(arenaHas("mapPool")||searchPool());}
        boolean arenaHas(String name){return data.getAsJsonObject("arena").has(name);}
        boolean ruleHas(String name){return data.getAsJsonObject("rules").has(name);}
        boolean scoreWin(){return RuleKit.scoreWin(data.getAsJsonObject("rules"));}
        boolean capture(){return data.getAsJsonObject("rules")!=null && data.getAsJsonObject("rules").has("targets");}
        int soloTicks(){
            var rules=data.getAsJsonObject("rules");
            if(rules==null||!rules.has("end")||!Zones.goal(rules))return 0;
            var end=rules.getAsJsonObject("end");
            return end.has("soloTicks")?end.get("soloTicks").getAsInt():2400;
        }
        String goal(){return data.getAsJsonObject("views").get("goal").getAsString();}
        @Override public JsonObject data(){return data.deepCopy();}
    }
    public record Pos(int x,int y,int z) {}
    public record Board(int size, int layers, int spacing, Map<Pos,String> cells, String underlay, int radius, int outerMargin, int innerMargin, List<Pos> starts, int islandBoundary,boolean perimeter,String footprint) {
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay,int radius,int outerMargin,int innerMargin,List<Pos> starts,int islandBoundary,boolean perimeter){
            this(size,layers,spacing,cells,underlay,radius,outerMargin,innerMargin,starts,islandBoundary,perimeter,radius>0||islandBoundary>0?"circle":"square");
        }
        boolean pillars(){return islandBoundary==30&&size==61;}
        boolean masked(){
            if(radius!=0||islandBoundary!=0||footprint.equals("template"))return false;
            return !footprint.equals("square")||size>25&&size<=37&&layers==1&&!perimeter&&starts.isEmpty()&&underlay.isEmpty();
        }
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay,int radius,int outerMargin,int innerMargin,List<Pos> starts,int boundary){
            this(size,layers,spacing,cells,underlay,radius,outerMargin,innerMargin,starts,boundary,false);
        }
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay,int radius,int outerMargin,int innerMargin,List<Pos> starts){
            this(size,layers,spacing,cells,underlay,radius,outerMargin,innerMargin,starts,0);
        }
        public Board { starts=List.copyOf(starts); }
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay,int radius,int outerMargin,int innerMargin){
            this(size,layers,spacing,cells,underlay,radius,outerMargin,innerMargin,List.of());
        }
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay,int radius,int outerMargin){
            this(size,layers,spacing,cells,underlay,radius,outerMargin,0);
        }
        public Board(int size,int layers,int spacing,Map<Pos,String> cells,String underlay){this(size,layers,spacing,cells,underlay,0,0);}
        public Board(int size,int layers,int spacing,Map<Pos,String> cells){this(size,layers,spacing,cells,"");}
    }
    public interface Effects {
        void block(Pos pos,String id);
        default void replace(Map<Pos,String> cells){cells.forEach(this::block);}
        default boolean support(Pos cell,boolean add){return false;}
        default boolean terrain(Pos floor,boolean raise){return false;}
        default void flushRemovals(){}
        void particle(Pos pos);
        default void sound(Pos pos,String sound){}
        default void till(UUID seat,Pos pos){}
    }
    /** Position and horizontal collision bounds relative to the same arena origin. */
    public record Foot(double x,double y,double z,boolean grounded,double minX,double maxX,double minZ,double maxZ) {
        public Foot(double x,double y,double z,boolean grounded){
            this(x,y,z,grounded,x-.3,x+.3,z-.3,z+.3);
        }
    }
    public record Field(String id,String label,String value,String icon,String region) {
        public Field(String id,String label,String value,String icon){this(id,label,value,icon,"right");}
    }
    public record Button(String label,String action,String icon) {}
    public record View(String key,String page,String title,List<Field> fields,List<Button> buttons,
        long now,long deadline,long started) {}
    private Api(){}
}
