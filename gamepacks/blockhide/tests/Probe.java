package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

public class Probe {
    static void fixture(int size,boolean large,String change) throws Exception {
        try(var z=new ZipOutputStream(Files.newOutputStream(Path.of("packs/checksize.zip")))){
            for(String name:List.of("manifest","arena","rules","views")){
                String json=switch(name){
                    case "manifest" -> """
                        {"format":1,"id":"checksize","alias":"checksize","name":"尺寸对照","version":"1.0.0",
                         "mode":"经典","description":"仅作场地边界验证","icon":"minecraft:stone","min":2,"max":16,
                         "countdown":5,"grace":0,"level":"L1","requires":["core:1","room:large","arena:enclosure","room:modes"],"optional":[],"depends":[]}
                        """;
                    case "arena" -> Files.readString(Path.of(size+".json"));
                    case "rules" -> """
                        {"variables":{},"modes":[{"id":"classic","label":"经典","description":"对照一"},{"id":"infection","label":"感染","description":"对照二"}],
                        "events":[{"on":"fall","actions":[{"op":"eliminate"}]}],"end":{"type":"survival","timeout":1800},"tie":"none"}
                        """;
                    default -> """
                        {"title":"尺寸对照","goal":"留在场地内","fields":[{"id":"target","label":"目标"},{"id":"alive","label":"存活"},{"id":"time","label":"时间"}],
                         "buttons":[{"label":"离开房间","action":"leave","icon":"minecraft:barrier"}]}
                        """;
                };
                if(large && name.equals("manifest"))json=json.replace("room:modes\"","room:modes\",\"arena:large_enclosure\"");
                if(name.equals("arena"))json=switch(change){
                    case "even" -> json.replace("\"size\":39","\"size\":38");
                    case "oversize" -> json.replace("\"size\":39","\"size\":41");
                    case "layers" -> json.replace("\"layers\":1","\"layers\":2");
                    case "budget" -> json.replace("\"wall\":4","\"wall\":5");
                    default -> json;
                };
                var entry=new ZipEntry(name+".json");
                entry.setTimeLocal(java.time.LocalDateTime.of(2020,1,1,0,0));
                z.putNextEntry(entry);
                z.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
    }
    public static void main(String[] args) throws Exception {
        if(!Probe.class.desiredAssertionStatus()) throw new IllegalStateException("需要 -ea");
        boolean dev=Boolean.parseBoolean(args[2]);
        var plans=new HashMap<Integer,EnclosedLayout>();
        for(int n:new int[]{2,6})try(var input=new Scanner(Path.of(n+".txt"))){
            int r=input.nextInt(), count=input.nextInt();
            var rects=new ArrayList<EnclosedLayout.Rect>();
            for(int i=0;i<count;i++)rects.add(new EnclosedLayout.Rect(input.nextInt(),input.nextInt(),
                input.nextInt(),input.nextInt(),input.nextInt()));
            var seats=new ArrayList<Pos>();
            while(input.hasNextInt())seats.add(new Pos(input.nextInt(),0,input.nextInt()));
            var map=new EnclosedLayout(r,4,rects,seats);
            plans.put(2*r+3,map);
            assert map.blocks.size()==(n==2?1815:3111);
            assert map.roads.size()==(n==2?744:1128);
            System.out.println("PASS enclosure "+map.blocks.size()+" blocks "+map.roads.size()+" roads");
        }
        int expected=Integer.parseInt(args[1]);
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        assert packs.all().size()==expected:log;
        var original=new TreeMap<String,String>();
        packs.all().forEach((id,p)->original.put(id,p.hash()));
        try(var zip=new ZipOutputStream(Files.newOutputStream(Path.of("packs/blockhide.zip"),StandardOpenOption.CREATE_NEW))){
            zip.putNextEntry(new ZipEntry("manifest.json"));
            Files.copy(Path.of(args[0]),zip);
            zip.closeEntry();
        }
        log=packs.reload();
        assert log.contains("arena") && log.contains("rules") && log.contains("views"):log;
        assert log.contains("blockhide") && !packs.all().containsKey("blockhide");
        assert packs.all().size()==expected;
        original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
        if(expected==7){
            Files.delete(Path.of("packs/blockhide.zip"));
            fixture(25,false,"");
            log=packs.reload();
            if(!packs.all().containsKey("checksize"))throw new AssertionError(log);
            String prior=packs.all().get("checksize").hash();
            for(int size:List.of(31,39)){
                fixture(size,false,"");
                log=packs.reload();
                assert (dev?log.contains("arena:large_enclosure"):log.contains("size")&&log.contains("25")):log;
                assert packs.all().get("checksize").hash().equals(prior);
                fixture(size,true,"");
                log=packs.reload();
                var current=packs.all().get("checksize");
                if(dev){
                    assert !current.hash().equals(prior):log;
                    prior=current.hash();
                    // rc.39 has no enclosure parser. Resolve only when exercising dev.3.
                    var parser=Schema.class.getDeclaredMethod("enclosure",com.google.gson.JsonObject.class,int.class);
                    var actual=(EnclosedLayout)parser.invoke(null,current.data().getAsJsonObject("arena"),16);
                    var plan=plans.get(size);
                    assert actual.blocks.equals(plan.blocks) && actual.spawns.equals(plan.spawns)
                        && actual.roads.equals(plan.roads) && actual.wide.equals(plan.wide);
                    System.out.println("PASS exact "+size+" "+prior);
                }else assert log.contains("arena:large_enclosure")&&current.hash().equals(prior):log;
                original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
            }
            if(dev)for(String change:List.of("even","oversize","layers","budget")){
                fixture(39,true,change);
                log=packs.reload();
                String reason=switch(change){
                    case "even" -> "奇数";
                    case "oversize" -> "39";
                    case "layers" -> "layers";
                    default -> "3200";
                };
                assert log.contains(reason)&&packs.all().get("checksize").hash().equals(prior):log;
                original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
                System.out.println("PASS rejection "+change);
            }
        }
        System.out.println("PASS "+expected+" originals retained, incomplete draft rejected");
    }
}
