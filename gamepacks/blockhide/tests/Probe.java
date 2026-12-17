package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

public class Probe {
    public static void main(String[] args) throws Exception {
        if(!Probe.class.desiredAssertionStatus()) throw new IllegalStateException("需要 -ea");
        for(int n:new int[]{2,6})try(var input=new Scanner(Path.of(n+".txt"))){
            int r=input.nextInt(), count=input.nextInt();
            var rects=new ArrayList<EnclosedLayout.Rect>();
            for(int i=0;i<count;i++)rects.add(new EnclosedLayout.Rect(input.nextInt(),input.nextInt(),
                input.nextInt(),input.nextInt(),input.nextInt()));
            var seats=new ArrayList<Pos>();
            while(input.hasNextInt())seats.add(new Pos(input.nextInt(),0,input.nextInt()));
            var map=new EnclosedLayout(r,4,rects,seats);
            assert map.blocks.size()==(n==2?1815:3111);
            assert map.roads.size()==(n==2?744:1128);
            System.out.println("PASS enclosure "+map.blocks.size()+" blocks "+map.roads.size()+" roads");
        }
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        assert packs.all().size()==5:log;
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
        assert packs.all().size()==5;
        original.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
        System.out.println("PASS old five retained, incomplete draft rejected");
    }
}
