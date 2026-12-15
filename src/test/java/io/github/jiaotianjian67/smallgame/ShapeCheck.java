package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class ShapeCheck {
    private static String edit(Packs packs,String op,String args){
        String result=packs.edit("tntrun",op,args);
        assert !result.startsWith("编辑失败"):result;
        return result;
    }
    private static void reject(Packs packs,String args){
        String result=packs.edit("tntrun","shape",args);
        assert result.startsWith("编辑失败"):result;
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("sg-shape-");
        Path dir=Files.createDirectory(root.resolve("packs"));
        Path file=dir.resolve("TNTRun.zip"), backup=dir.resolve("TNTRun.zip.bak");
        Files.copy(Path.of("build/packs/TNTRun.zip"),file);
        Files.copy(Path.of("build/packs/ColorParty.zip"),dir.resolve("ColorParty.zip"));
        var packs=new Packs(root);
        packs.reload();
        Pack original=packs.all().get("tntrun");
        var pinned=new Room(original,1);
        var players=List.of(UUID.randomUUID(),UUID.randomUUID());
        edit(packs,"set","arena.spacing 6");
        assert edit(packs,"shape","circle 16").contains("8人:16→16");
        assert packs.all().get("tntrun")==original&&!Files.exists(backup);
        for(String bad:List.of("","hex 10","square","square 8","square 18","square 27","square 9 3",
            "circle 3","circle 17","circle 4 -1","circle 4 7","circle 6 0 0","circle 6 0 21","circle 6 3 20 4"))
            reject(packs,bad);
        edit(packs,"validate","");
        edit(packs,"save","");
        assert Files.mismatch(backup,Path.of("build/packs/TNTRun.zip"))==-1;
        Pack circle=packs.all().get("tntrun");
        Board board=new Game(circle,players,0,0).board();
        assert board.radius()==16&&board.outerMargin()==3&&board.spacing()==6&&board.layers()==4;
        assert pinned.unavailable(circle).equals("旧版房间");
        assert new Game(pinned.pack,players,0,0).board().size()==17;
        edit(packs,"shape","circle 4 0 1");
        edit(packs,"set","arena.layers \"players * 3\"");
        reject(packs,"square 17"); // 两人合法，但八人超过方形上限
        edit(packs,"validate","");
        edit(packs,"save","");
        var capped=new Game(packs.all().get("tntrun"),players,0,0).board();
        assert capped.radius()==4&&capped.outerMargin()==0&&capped.layers()==1;
        edit(packs,"set","arena.layers \"players * 2\"");
        assert edit(packs,"shape","square 25").contains("8人:1→16");
        edit(packs,"save","");
        var square=packs.all().get("tntrun").data();
        var arena=square.getAsJsonObject("arena");
        assert arena.keySet().equals(Set.of("size","layers","spacing","underlay","palette"));
        assert arena.get("size").getAsInt()==25&&arena.get("spacing").getAsInt()==6;
        assert square.getAsJsonObject("manifest").getAsJsonArray("requires").size()
            ==original.data().getAsJsonObject("manifest").getAsJsonArray("requires").size()+1;
        for(String part:List.of("rules","views"))assert square.get(part).equals(original.data().get(part));
        edit(packs,"shape","circle 16 6");
        edit(packs,"discard","");
        Files.copy(backup,file,StandardCopyOption.REPLACE_EXISTING);
        reject(packs,"square 9"); // 磁盘变更
        packs.reload();
        assert packs.all().get("tntrun").data().getAsJsonObject("arena").get("radius").getAsInt()==4;

        var patterned=packs.all().get("colorparty").data();
        assert !packs.edit("colorparty","set","manifest.requires [\"core:1\",\"views:hotbar\",\"arena:patterns\"]").startsWith("编辑失败");
        for(var event:patterned.getAsJsonObject("rules").getAsJsonArray("events")){
            var actions=event.getAsJsonObject().getAsJsonArray("actions");
            actions.asList().removeIf(a->a.getAsJsonObject().get("op").getAsString().equals("restore"));
            for(var item:actions){
                var action=item.getAsJsonObject();
                if(action.get("op").getAsString().equals("choose"))
                    action.add("patterns",Schema.parse("[\"rings\"]"));
            }
        }
        assert !packs.edit("colorparty","set","rules.events "+patterned.getAsJsonObject("rules").get("events")).startsWith("编辑失败");
        assert packs.edit("colorparty","validate","").equals("校验通过");
        assert packs.edit("colorparty","shape","circle 16").contains("图案仅允许方形");
        assert packs.edit("colorparty","validate","").equals("校验通过");
        System.out.println("ShapeCheck PASS");
    }
}
