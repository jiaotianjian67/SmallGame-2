package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class IslandPackCheck {
    static JsonObject arena(){
        var arena=new JsonObject();
        arena.addProperty("layers",1);
        arena.addProperty("spacing",4);
        arena.addProperty("center","gold_block");
        arena.addProperty("body","stone");
        var colors=new JsonObject();
        colors.addProperty("gold_block","中心");
        colors.addProperty("stone","柱身");
        var tops=new JsonArray();
        for(String s:"red blue yellow lime white black purple cyan orange magenta green gray brown light_blue pink light_gray".split(" ")){
            colors.addProperty(s+"_wool",s);
            tops.add(s+"_wool");
        }
        arena.add("palette",colors);
        arena.add("tops",tops);
        var plans=new JsonArray();
        for(int n=1;n<=16;n++){
            var p=new JsonObject();
            int r=8+n;
            p.addProperty("radius",r);
            p.addProperty("width",n<=4?5:n<=8?7:9);
            var seats=new JsonArray();
            for(int i=0;i<n;i++){
                var pos=new JsonObject();
                pos.addProperty("x",Math.round(r*Math.cos(2*Math.PI*i/n)));
                pos.addProperty("z",Math.round(r*Math.sin(2*Math.PI*i/n)));
                seats.add(pos);
            }
            p.add("seats",seats);
            plans.add(p);
        }
        arena.add("islands",plans);
        return arena;
    }
    static void write(Path path,JsonObject arena)throws Exception{
        write(path,arena,null);
    }
    static void write(Path path,JsonObject arena,JsonObject supply)throws Exception{
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(var part:Schema.PARTS){
                String value=switch(part){
                    case "arena"->arena.toString();
                    case "rules"->"""
                        {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
                        "end":{"type":"survivalGoal","soloTicks":4800},"tie":"none"}
                        """;
                    default->Files.readString(Path.of("examples/TNTRun",part+".json"))
                            .replace("arena:underlay","arena:islands\",\"rules:survival_goal")
                            .replace("\"max\": 8","\"max\": 16");
                };
                if(part.equals("manifest")&&arena.has("pillars"))value=value.replace("arena:islands","arena:islands\",\"arena:pillars");
                if(supply!=null){
                    if(part.equals("rules")){
                        var rules=JsonParser.parseString(value).getAsJsonObject();
                        rules.add("supply",supply);
                        value=rules.toString();
                    }
                    if(part.equals("manifest"))value=value.replace("arena:islands","arena:islands\",\"items:rewards\",\"rules:survival_curve\",\"items:building\",\"items:storage\",\"items:supply");
                }
                zip.putNextEntry(new ZipEntry(part+".json"));
                zip.write(value.getBytes(UTF_8));
                zip.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(!IslandPackCheck.class.desiredAssertionStatus())throw new AssertionError();
        var root=Files.createTempDirectory("sg-islands");
        var packs=new Packs(root);
        packs.reload();
        var path=root.resolve("packs/geometry.zip");
        var columns=arena();
        columns.addProperty("pillars",true);
        for(String key:List.of("body","tops","center"))columns.remove(key);
        for(var layout:columns.getAsJsonArray("islands"))layout.getAsJsonObject().addProperty("width",0);
        write(path,columns);
        var load=packs.reload();
        assert packs.all().size()==1:load;
        var roster=new ArrayList<UUID>();
        for(int n=1;n<=16;n++){
            roster.add(UUID.randomUUID());
            var board=new Game(packs.all().values().iterator().next(),roster,0,0).board();
            ArenaGeometry.validate(board);
            assert board.pillars()&&board.cells().size()==2821+20*n;
            assert board.cells().entrySet().stream().allMatch(e->ArenaGeometry.contains(board,e.getKey())
                &&e.getValue().equals(e.getKey().y()==-25?"minecraft:glass":"minecraft:bedrock"));
            assert !board.cells().containsKey(new Pos(0,0,0));
            for(var floor:Room.Floor.values()){
                assert Room.Floor.parse(floor.name().toLowerCase(Locale.ROOT))==floor;
                var game=new Game(packs.all().values().iterator().next(),roster,0,0);
                game.floor(floor);
                var layout=game.board();
                ArenaGeometry.validate(layout);
                assert layout.cells().size()==20*n+(floor==Room.Floor.VOID?0:2821);
                assert layout.cells().entrySet().stream().allMatch(e->e.getKey().y()!=-25
                    ||e.getValue().equals(floor==Room.Floor.LAVA?"minecraft:lava":"minecraft:glass"));
            }
            for(int i=0;i<n;i++)assert board.cells().get(ArenaGeometry.spawn(board,i,n)).equals("minecraft:bedrock");
        }
        write(path,arena());
        String result=packs.reload();
        assert packs.all().size()==1:result;
        var pack=packs.all().values().iterator().next();
        var ids=new ArrayList<UUID>();
        int count=0;
        for(int n=1;n<=16;n++){
            ids.add(UUID.randomUUID());
            Game game=new Game(pack,ids,0,0);
            Board b=game.board();
            ArenaGeometry.validate(b);
            assert b.islandBoundary()==20+n && b.starts().size()==n;
            assert b.cells().keySet().stream().allMatch(p->ArenaGeometry.contains(b,p));
            count+=b.cells().size();
            for(int i=0;i<n;i++){
                Pos p=ArenaGeometry.spawn(b,i,n);
                assert b.cells().get(p).endsWith("_wool");
                assert b.cells().get(new Pos(p.x(),-19,p.z())).equals("minecraft:stone");
            }
            var fx=new PacksCheck.Stub();
            UUID id=ids.getFirst();
            game.tick(1,Map.of(id,new Foot(0,-24,0,false)),fx);
            assert game.alive(id);
            game.tick(2,Map.of(id,new Foot(0,-24.01,0,false)),fx);
            assert !game.alive(id);
        }
        assert count==25424:count;
        var invalid=arena();
        invalid.getAsJsonArray("islands").get(0).getAsJsonObject().getAsJsonArray("seats").remove(0);
        write(path,invalid);
        packs.reload();
        assert packs.all().get(pack.id()).hash().equals(pack.hash());
        System.out.println("OFFLINE island ZIP, 16 layouts, 25424 blocks, 136 spawns, void and rollback");
    }
}
