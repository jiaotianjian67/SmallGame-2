package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class TerritoryCheck {
    static void write(Path path,String shape,int size,String policy,int teams)throws Exception{
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(String part:Schema.PARTS){
                String body=switch(part){
                    case "arena" -> """
                        {"layers":1,"spacing":4,"palette":{"stone":"空","red_wool":"红","blue_wool":"蓝","lime_wool":"绿","white_wool":"白"},
                        "territory":{"shape":"%s","steps":[{"from":1,"size":21},{"from":3,"size":%d}],
                        "base":"stone","colors":["red_wool","blue_wool","lime_wool","white_wool"]}}
                        """.formatted(shape,size);
                    case "rules" -> """
                        {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],"end":"lastAlive","tie":"none",
                         "modes":[{"id":"classic","label":"经典","territory":{"policy":"%s","duration":2400,"teams":%d}}]}
                        """.formatted(policy,teams);
                    default -> Files.readString(Path.of("examples/TNTRun",part+".json"))
                        .replace("arena:underlay","arena:territory\",\"rules:territory\",\"items:floor_tool\",\"room:modes")
                        .replace("\"max\": 8","\"max\": 4");
                };
                zip.putNextEntry(new ZipEntry(part+".json"));
                zip.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        for(int n=2;n<=16;n++){
            assert Territory.teamCount(-1,n)==(n<=5?2:n<=8?3:4);
            assert Territory.teamCount(4,n)==Math.min(n,4);
        }
        var root=Files.createTempDirectory("territory");
        var packs=new Packs(root);
        packs.reload();
        var path=root.resolve("packs/test.zip");
        var ids=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        var sink=new PacksCheck.Stub();
        var cell=new Pos(0,0,0);
        for(String shape:List.of("circle","square"))for(String policy:List.of("neutral","steal","fade")){
            int side=shape.equals("circle")?51:45;
            write(path,shape,side,policy,0);
            var report=packs.reload();
            assert packs.all().size()==1:report;
            var pack=packs.all().values().iterator().next();
            var game=new Game(pack,ids,0,1);
            var t=game.territory;
            assert t.share(ids.getFirst()).equals("0.0%")&&t.lead(ids.getFirst())==0;
            ArenaGeometry.validate(game.board());
            assert t.cells.size()==(side==51?1961:2025);
            assert new Game(pack,ids.subList(0,2),0,1).board().size()==21;
            assert !t.offer(ids.get(0),cell,Double.NaN);
            assert t.offer(ids.get(0),cell,1)&&!t.offer(ids.get(0),cell,0);
            assert t.offer(ids.get(1),cell,1);
            game.tick(1,Map.of(),sink);
            assert t.owners.isEmpty();
            t.offer(ids.get(1),cell,2);
            t.offer(ids.get(0),cell,1);
            game.tick(2,Map.of(),sink);
            assert t.points(ids.get(0))==1;
            t.offer(ids.get(1),cell,1);
            game.tick(3,Map.of(),sink);
            assert t.points(ids.get(1))==(policy.equals("steal")?1:0);
            if(policy.equals("fade")){
                t.offer(ids.get(0),cell,1);
                game.tick(4,Map.of(),sink);
                game.tick(302,Map.of(),sink);
                assert t.owners.size()==1;
                game.tick(304,Map.of(),sink);
                assert t.owners.isEmpty();
            }
            game.tick(2400,Map.of(),sink);
            assert game.done()&&!t.offer(ids.getFirst(),cell,1);
            write(path,shape,side+2,policy,0);
            packs.reload();
            assert packs.all().get(pack.id()).hash().equals(pack.hash());
        }
    }
}
