package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import com.google.gson.JsonObject;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class LargeCheck {
    static JsonObject sample() throws Exception {
        return Schema.parse("""
            {"manifest":{"format":1,"level":"L1","requires":["core:1","arena:circle","arena:underlay",
              "room:large","arena:radius_steps","arena:cover","room:modes","items:loadout","items:knockback_snowball"],
              "optional":[],"depends":[],"id":"sample","alias":"sample","name":"sample","mode":"solo",
              "version":"1.0.0","icon":"minecraft:snowball","description":"test","min":2,"max":16,"countdown":5,"grace":0},
             "views":{"title":"test","goal":"test","buttons":[],
               "fields":[{"id":"target","label":"target"},{"id":"time","label":"time"},{"id":"alive","label":"alive"}]},
             "arena":{"shape":"circle","layers":1,"spacing":4,"outerMargin":3,
                "radiusSteps":[{"from":2,"radius":12},{"from":9,"radius":13},{"from":11,"radius":14},
                               {"from":12,"radius":15},{"from":14,"radius":16},{"from":16,"radius":17}],
                "cover":{"material":"minecraft:snow","min":1,"max":8,"cooldownTicks":8},
                "underlay":"minecraft:snow_block","palette":{"snow":"ground"}},
             "rules":{"end":{"type":"survival","timeout":2400},"tie":"none","variables":{},
                 "modes":[{"id":"basic","label":"basic","loadout":{"tool":"wooden_shovel","toolSlot":1,
                    "item":"knockback_snowball","firstSlot":2,"lastSlot":8,"initial":8,"yield":2}}],
                 "events":[{"on":"fall","actions":[{"op":"eliminate"}]}]}}
            """).getAsJsonObject();
    }

    private static void reject(JsonObject source,Consumer<JsonObject> edit){
        var data=source.deepCopy();
        edit.accept(data);
        try{ Schema.validate(data,"test"); throw new AssertionError("accepted "+data); }
        catch(IllegalArgumentException expected){}
    }
    private static JsonObject step(JsonObject d,int index){
        return d.getAsJsonObject("arena").getAsJsonArray("radiusSteps").get(index).getAsJsonObject();
    }
    private static JsonObject kit(JsonObject d){
        return d.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("loadout");
    }
    private static void archive(Path path,JsonObject data) throws Exception {
        try(var out=new ZipOutputStream(Files.newOutputStream(path))){
            for(var entry:data.entrySet()){
                out.putNextEntry(new ZipEntry(entry.getKey()+".json"));
                out.write(entry.getValue().toString().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
    }
    private static void reload() throws Exception {
        var root=Files.createTempDirectory("sg-loadout-");
        var dir=Files.createDirectory(root.resolve("packs"));
        var path=dir.resolve("sample.zip");
        try{
            var data=sample();
            var loader=new Packs(root);
            archive(path,data);
            loader.reload();
            var original=Objects.requireNonNull(loader.all().get("sample"));
            var pinned=new Room(original,1);
            kit(data).addProperty("initial",113);
            archive(path,data);
            loader.reload();
            assert loader.all().get("sample").hash().equals(original.hash());
            kit(data).addProperty("initial",12);
            archive(path,data);
            loader.reload();
            var latest=loader.all().get("sample");
            assert !latest.hash().equals(original.hash());
            assert pinned.selectedMode().loadout().initial()==8;
            assert new Room(latest,2).selectedMode().loadout().initial()==12;
        }finally{
            Files.deleteIfExists(path);
            Files.delete(dir);
            Files.delete(root);
        }
    }
    public static void main(String[] args) throws Exception {
        reload();
        var d=sample();
        var pack=Schema.validate(d,"v1");
        for(int i=1;i<9;i++){
            int at=i;
            reject(d,x->x.getAsJsonObject("manifest").getAsJsonArray("requires").remove(at));
        }
        reject(d,x->x.getAsJsonObject("manifest").addProperty("max",17));
        var segmented=d.deepCopy();
        var cover=segmented.getAsJsonObject("arena").getAsJsonObject("cover");
        cover.remove("cooldownTicks");
        cover.addProperty("lowerLayers",8);
        cover.addProperty("holdTicks",8);
        reject(segmented,x->{});
        segmented.getAsJsonObject("manifest").getAsJsonArray("requires").add("arena:segmented_cover");
        Schema.validate(segmented,"segmented");
        reject(d,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("layersPerHarvest",2));
        for(double n:new double[]{0,1.5,3})
            reject(segmented,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("layersPerHarvest",n));
        cover.addProperty("layersPerHarvest",2);
        cover.addProperty("holdTicks",1);
        Schema.validate(segmented,"batch");
        for(int ticks:new int[]{0,41})
            reject(segmented,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("holdTicks",ticks));
        for(String key:List.of("lowerLayers","holdTicks"))
            reject(segmented,x->x.getAsJsonObject("arena").getAsJsonObject("cover").remove(key));
        reject(segmented,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("lowerLayers",7));
        reject(segmented,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("cooldownTicks",1));
        for(int ticks=1;ticks<=40;ticks++){
            assert DigProgress.progress(ticks-1,ticks)<10;
            assert DigProgress.progress(ticks,ticks)==10;
        }
        reject(d,x->x.getAsJsonObject("arena").addProperty("layers",2));
        reject(d,x->x.getAsJsonObject("arena").addProperty("radius",12));
        reject(d,x->x.getAsJsonObject("arena").addProperty("maxLayers",1));
        reject(d,x->step(x,0).addProperty("from",3));
        reject(d,x->step(x,1).addProperty("from",2));
        reject(d,x->step(x,1).addProperty("radius",11));
        reject(d,x->step(x,5).addProperty("radius",18));
        reject(d,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("cooldownTicks",0));
        reject(d,x->x.getAsJsonObject("arena").getAsJsonObject("cover").addProperty("max",9));
        reject(d,x->kit(x).addProperty("toolSlot",2));
        reject(d,x->kit(x).addProperty("lastSlot",9));
        reject(d,x->kit(x).addProperty("initial",113));
        reject(d,x->kit(x).addProperty("yield",17));
        reject(d,x->x.getAsJsonObject("rules").remove("modes"));
        reject(d,x->x.getAsJsonObject("views").addProperty("hotbar","target"));
        int[] radii={0,0,12,12,12,12,12,12,12,13,13,14,15,15,16,16,17};
        for(int n=2;n<=16;n++){
            var room=new Room(pack,1);
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++){
                var id=new UUID(0,i);
                ids.add(id);
                room.add(id,"p"+i,pack);
                room.ready(id,true,0);
            }
            if(n==16){
                try{ room.add(new UUID(0,16),"extra",pack); throw new AssertionError("17th seat"); }
                catch(IllegalStateException expected){assert room.members.size()==16;}
            }
            room.begin(100);
            var game=room.game;
            var board=game.board();
            ArenaGeometry.validate(board);
            assert board.radius()==radii[n] && board.layers()==1;
            assert ArenaGeometry.inside(board,radii[n]+3.5,.5)&&!ArenaGeometry.inside(board,radii[n]+3.51,.5);
            if(n==16)assert board.cells().size()==901;
            var seen=new HashSet<Pos>();
            for(int i=0;i<n;i++){
                var pos=ArenaGeometry.spawn(board,i,n);
                assert board.cells().containsKey(pos)&&seen.add(pos);
            }
            assert game.fields(ids.getFirst()).get(2).value().equals(n+" / "+n);
            for(int i=0;i<n-1;i++)game.tick(101+i,Map.of(ids.get(i),new Foot(.5,-3,.5,false)),null);
            assert game.board()==board&&game.winner().equals(ids.getLast());
            for(int i=0;i<n;i++)assert MatchReport.create(room,ids.get(i),120).place().equals("第 "+(n-i)+" 名");
            var other=new Room(pack,2);
            for(var id:ids){other.add(id,"p",pack);other.ready(id,true,0);}
            other.begin(100);
            other.remove(ids.getLast(),101);
            assert other.game.board().radius()==radii[n]&&other.game.board()!=board;
        }
        System.out.println("LargeCheck PASS 2..16, radius steps, spawns, margins, ranks, room isolation, invalid inputs");
    }
}
