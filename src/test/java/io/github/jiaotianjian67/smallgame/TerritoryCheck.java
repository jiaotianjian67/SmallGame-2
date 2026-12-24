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
                if(policy.startsWith("expand")){
                    body=body.replace("\"policy\":\""+policy+"\"","\"policy\":\"neutral\",\"expandFromSpawn\":true");
                    if(!policy.equals("expandMissing"))body=body.replace("rules:territory","rules:territory\",\"rules:territory_expansion");
                }
                if(policy.equals("party"))body=body.replace("rules:territory","rules:territory\",\"items:area_tools\",\"rules:area_events")
                    .replace("\"policy\":\"party\"","\"policy\":\"steal\",\"festival\":\"party\"");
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
        write(path,"square",45,"expandMissing",0);
        packs.reload();assert packs.all().isEmpty();
        for(var shape:List.of("circle","square")){
            write(path,shape,45,"expand",0);
            var loaded=packs.reload();
            assert packs.all().size()==1:loaded;
            var pack=packs.all().values().iterator().next();
            var mode=Room.modes(pack).getFirst();
            var pair=ids.subList(0,2);
            var a0=pair.getFirst();var b0=pair.getLast();
            var game=new Game(pack,pair,0,1,mode,null,(i,p)->new Pos(i*4,0,0));
            var area=game.territory;
            var origin=new net.minecraft.core.BlockPos(1024,160,2048);
            assert area.localHit(origin,1024,2048).equals(cell);
            assert area.localHit(origin.above(),1024,2048)==null;
            assert area.localHit(origin,512,2048)==null;
            assert area.expansion&&area.owners.size()==2&&area.points(a0)==1&&area.points(b0)==1;
            assert game.board().cells().get(cell).equals(area.colors.getFirst());
            int step=0;
            var active=Set.copyOf(pair);
            var gap=new Pos(2,0,0);
            sink.tills.clear();
            assert area.offer(a0,gap,0);
            assert area.step(++step,active,sink).isEmpty();
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0){
                var q=new Pos(x,0,z);
                assert area.offer(a0,q,2)&&!area.offer(a0,gap,1);
                assert area.offer(b0,q,0);
                assert area.step(++step,active,sink).size()==1&&area.owners.get(q)==0;
            }
            assert sink.tills.equals(Collections.nCopies(8,a0));
            assert area.points(a0)==9&&area.points(b0)==1;
            assert area.offer(b0,new Pos(3,0,0),1);
            area.step(++step,active,sink);
            assert area.offer(b0,gap,1)&&area.offer(a0,gap,1);
            assert area.step(++step,active,sink).isEmpty();
            assert area.offer(b0,gap,1)&&area.offer(a0,gap,2);
            assert area.step(++step,active,sink).size()==1&&area.owners.get(gap)==1;
            assert area.offer(a0,gap,0)&&area.step(++step,active,sink).isEmpty();
            assert sink.tills.size()==10&&sink.tills.get(8).equals(b0)&&sink.tills.get(9).equals(b0);
            assert new Game(pack,pair,0,1).territory.owners.size()==2;
            write(path,shape,45,"expand",2);
            packs.reload();assert packs.all().get(pack.id()).hash().equals(pack.hash());
        }
        write(path,"square",45,"party",-1);
        var first=packs.reload();
        assert packs.all().size()==1:first;
        var party=new Game(packs.all().values().iterator().next(),ids,0,1);
        var board=party.territory;
        var tools=board.tools;
        var a=ids.get(0);
        var b=ids.get(1);
        var f=new Foot(.5,1,.5,true);
        var feet=Map.of(a,f,b,f);
        tools.drops.put(cell,AreaTools.Tool.BUCKET);
        party.tick(1,feet,sink);
        assert tools.held.size()==1&&tools.use(a)&&!tools.use(a)&&!board.offer(a,cell,0);
        assert board.offer(b,cell,.25);
        party.tick(2,feet,sink);
        assert board.owners.size()==24&&!board.owners.containsKey(cell)&&board.points(a)==24;
        tools.held.put(a,AreaTools.Tool.BRUSH);
        assert !tools.use(a);
        var last=AreaTools.Event.NONE;
        for(int tick=3;tick<=2400;tick++){
            if(tick==43||tick==90){
                boolean shot=tick==43;
                tools.held.put(a,shot?AreaTools.Tool.SHOT:AreaTools.Tool.DASH);
                assert !tools.use(a);
                tools.paths.put(a,new AreaTools.Path(List.of(new Pos(8,0,0),new Pos(9,0,0)),tick+1));
                assert tools.use(a);
            }
            party.tick(tick,feet,sink);
            if(tick==43)assert tools.airborne.containsKey(a);
            if(tick==44)assert tools.airborne.isEmpty()&&board.points(a)==33;
            if(tick==90)assert board.owners.containsKey(new Pos(8,0,0));
            assert tools.drops.size()<=8;
            if(tick%400==0&&tick<2200){
                assert tools.event!=AreaTools.Event.NONE&&tools.event!=last;
                last=tools.event;
            }
            if(tick>=2200&&tick<2400)assert tools.event==AreaTools.Event.FINAL;
        }
        assert party.done()&&tools.drops.isEmpty()&&tools.held.isEmpty();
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
            assert game.rankingPoints(ids.get(0))==1;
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
