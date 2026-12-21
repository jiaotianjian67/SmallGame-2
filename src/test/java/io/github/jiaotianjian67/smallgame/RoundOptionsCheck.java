package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class RoundOptionsCheck {
    private static final UUID A=new UUID(0,1),B=new UUID(0,2);
    private static final Effects FX=new Effects(){
        public void block(Pos pos,String id){}
        public void particle(Pos pos){}
    };
    private static JsonObject mode(JsonObject data){
        return data.getAsJsonObject("rules").getAsJsonArray("modes").get(1).getAsJsonObject();
    }
    private static JsonArray stages(JsonObject data){return mode(data).getAsJsonArray("sparseStages");}
    private static JsonArray actions(JsonObject data,int i){
        return data.getAsJsonObject("rules").getAsJsonArray("events").get(i).getAsJsonObject().getAsJsonArray("actions");
    }
    private static JsonObject choose(JsonObject data,int i){return actions(data,i).get(0).getAsJsonObject();}
    private static JsonObject fixture()throws Exception{
        var d=CapabilitiesCheck.fixture();
        var m=d.getAsJsonObject("manifest");
        var caps=m.getAsJsonArray("requires");
        caps.remove(new JsonPrimitive("rules:exclude_previous"));
        for(var cap:List.of("arena:scatter","items:repeat_from","rules:repeat_chance","room:sparse_stages"))caps.add(cap);
        var palette=d.getAsJsonObject("arena").getAsJsonObject("palette");
        palette.addProperty("orange_wool","橙");palette.addProperty("white_wool","白");palette.addProperty("purple_wool","紫");
        for(int i=0;i<2;i++){
            var choice=choose(d,i);
            choice.remove("excludePrevious");choice.remove("sparseFrom");
            choice.add("patterns",Schema.parse("[\"scatter\",\"stripes\",\"checker\",\"rings\"]"));
            choice.addProperty("repeatChance",5);
            actions(d,i).get(1).getAsJsonObject().addProperty("after",1);
        }
        var grant=mode(d).getAsJsonObject("grant");
        grant.addProperty("from",11);grant.addProperty("repeatFrom",16);grant.addProperty("every",3);
        mode(d).add("sparseStages",Schema.parse("""
            [{"from":21,"safeCells":36},{"from":26,"safeCells":24},{"from":31,"safeCells":16}]
            """));
        return d;
    }
    private static void reject(JsonObject data,Consumer<JsonObject> change){
        var d=data.deepCopy();change.accept(d);
        try{Schema.validate(d,"bad");throw new AssertionError(d);}
        catch(IllegalArgumentException expected){}
    }
    private static Room start(Pack pack,int slot){
        var r=new Room(pack,slot);
        r.add(A,"a",pack);r.add(B,"b",pack);
        if(slot==2)r.selectMode(A,"push");
        r.ready(A,true,0);r.ready(B,true,0);r.begin(r.countdown);
        return r;
    }
    private static int count(Game g){
        return Collections.frequency(g.board().cells().values(),"minecraft:"+g.hotbarTarget());
    }
    private static int repeats(JsonObject original,int chance,int trials,boolean mono){
        var d=original.deepCopy();
        mode(d).remove("sparseStages");
        if(mono)d.getAsJsonObject("arena").add("palette",JsonParser.parseString("{\"stone\":\"s\"}"));
        for(int i=0;i<2;i++){
            choose(d,i).remove("patterns");choose(d,i).addProperty("repeatChance",chance);
        }
        var g=new Game(Schema.validate(d,"rng"),List.of(A,B),0,85);
        int repeated=0;
        for(int tick=1;tick<=trials;tick++){
            var prev=g.hotbarTarget();g.tick(tick,Map.of(),FX);
            if(prev.equals(g.hotbarTarget()))repeated++;
        }
        return repeated;
    }
    public static void main(String[] args)throws Exception{
        var d=fixture();
        for(var cap:List.of("arena:scatter","items:repeat_from","rules:repeat_chance","room:sparse_stages"))
            reject(d,x->x.getAsJsonObject("manifest").getAsJsonArray("requires").remove(new JsonPrimitive(cap)));
        for(int chance:new int[]{-1,101})reject(d,x->choose(x,0).addProperty("repeatChance",chance));
        reject(d,x->choose(x,1).addProperty("excludePrevious",false));
        reject(d,x->choose(x,1).addProperty("sparseFrom",21));
        reject(d,x->mode(x).getAsJsonObject("grant").addProperty("repeatFrom",11));
        reject(d,x->stages(x).get(1).getAsJsonObject().addProperty("from",21));
        for(int count:new int[]{15,36,49})reject(d,x->stages(x).get(1).getAsJsonObject().addProperty("safeCells",count));
        reject(d,x->mode(x).add("sparseStages",new JsonArray()));
        var distance=d.deepCopy();
        stages(distance).get(0).getAsJsonObject().addProperty("minDistanceTenths",20);
        reject(distance,x->{});
        distance.getAsJsonObject("manifest").getAsJsonArray("requires").add("room:target_distance");
        Schema.validate(distance,"distance");
        for(int n:new int[]{-1,29})
            reject(distance,x->stages(x).get(0).getAsJsonObject().addProperty("minDistanceTenths",n));
        reject(d,x->{for(int i=0;i<2;i++)choose(x,i).remove("patterns");});
        reject(d,x->x.getAsJsonObject("arena").add("palette",JsonParser.parseString("{\"stone\":\"s\"}")));
        assert repeats(d,0,1000,false)==0 && repeats(d,100,1000,false)==1000 && repeats(d,0,100,true)==100;
        int repeats=repeats(d,5,100000,false);
        assert repeats>4600&&repeats<5400 : repeats;
        var pack=Schema.validate(d,"rounds");
        Room normal=start(pack,1),staged=start(pack,2);
        for(int n=1;n<=40;n++)for(Room r:List.of(normal,staged)){
            long now=r.start+n-1;
            r.game.tick(now,Map.of(),FX);
            assert r.game.round()==n && r.game.pattern().equals("scatter")==(n%2==1);
            boolean due=r==staged&&(n==11||n>=16&&(n-16)%3==0);
            assert r.grantItems(now)==due && r.hasItem(A)==due;
            if(due)assert r.consumeItem(A,now);
            assert !r.grantItems(now);
            int count=count(r.game);
            if(r==normal)assert count>16;
            else if(n<21)assert count>48;
            else assert count==(n<26?36:n<31?24:16);
        }
        // Slow clock for the fixed-server visual fixture. No removal, so observers can stand still.
        d.getAsJsonObject("rules").getAsJsonObject("variables").addProperty("round",0);
        d.getAsJsonObject("views").getAsJsonArray("fields").add(Schema.parse("""
                {"id":"round","label":"轮次"}
                """));
        for(int i=0;i<2;i++){
            actions(d,i).get(1).getAsJsonObject().addProperty("after",60);
            actions(d,i).add(Schema.parse("""
                    {"op":"increment","key":"round","amount":1}
                    """));
        }
        Path root=Files.createDirectories(Path.of("build/api3plus/packs"));
        CapabilitiesCheck.write(root.resolve("tiles_sample.zip"),d);
        var loader=new Packs(root.getParent());loader.reload();
        assert loader.all().containsKey("tiles_sample");
        System.out.println("RoundOptionsCheck PASS normal/staged x40, independent grants, repeat 0/100, 5% measured "+repeats+"/100000");
    }
}
