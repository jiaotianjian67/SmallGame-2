package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

// 仅在临时目录运行。拒绝时不把测试夹具交付为正式包。
public final class LargeSnowCheck {
    static final String OLD="cca3f551965f40412a4b98af471d7e86346431f747b24e0fce02c30366bec7b1";
    static final int[] RADII={36,39,42,45,48,51};
    static final int[] COUNTS={4053,4777,5525,6361,7213,8173};

    static byte[] enlarged(Path source) throws Exception {
        var bytes=new ByteArrayOutputStream();
        try(var input=new ZipFile(source.toFile());var output=new ZipOutputStream(bytes)){
            for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                var data=read(input,name);
                if(name.equals("arena.json")){
                    for(var step:data.getAsJsonArray("radiusSteps")){
                        var obj=step.getAsJsonObject();
                        obj.addProperty("radius",3*obj.get("radius").getAsInt());
                    }
                }
                output.putNextEntry(new ZipEntry(name));
                output.write(data.toString().getBytes(UTF_8));
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        var source=Path.of("releases/1.2.0/snowfight.zip");
        var old=Files.readAllBytes(source);
        check(digest(old).equals(OLD),"1.2.0 changed");
        var root=Files.createTempDirectory(Path.of("checks/build"),"wide-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var loader=new Packs(root);
            var baseline=load(loader,file,old,OLD);
            for(int n=2;n<=16;n++){
                int i=n<=8?0:n<=10?1:n==11?2:n<=13?3:n<=15?4:5;
                var ids=new ArrayList<UUID>();
                for(int j=1;j<=n;j++)ids.add(new UUID(0,j));
                var game=new Game(baseline,ids,0,42);
                int radius=3*game.board().radius();
                check(radius==RADII[i] && ArenaGeometry.count(radius)==COUNTS[i],"radius "+n);
                var cover=game.cover();
                var seen=new HashSet<Integer>();
                for(var p:game.board().cells().keySet()){
                    int start=cover.layers(p);
                    if(!seen.add(start)) continue;
                    int bottom=0;
                    while(cover.layers(p)>0){
                        int before=cover.layers(p);
                        if(cover.targetY(p)==-1)bottom++;
                        check(cover.harvest(p,left->check(left==Math.max(0,before-2),"batch")),"harvest");
                    }
                    check(bottom==4,"1.2.0 lower actions");
                }
                check(seen.size()==8,"missing thickness");
            }
            load(loader,file,enlarged(source),OLD);
            var cold=new Packs(root);
            String reason=cold.reload();
            check(cold.all().isEmpty() && (reason.contains("radius")||reason.contains("半径")),reason);
            System.out.println("PASS old radii x3, cold rejection and hot fallback: "+reason);
            Path zip=Path.of("releases/1.3.0/candidate-01/snowfight.zip");
            byte[] candidate=Files.readAllBytes(zip);
            check(digest(candidate).equals("a2df633620862accac73084a7d44d8f9731e3e9f341081b2dfdb75aa15d518c0"),"candidate changed");
            load(loader,file,candidate,OLD);
            Path second=zip.resolveSibling("../candidate-02/snowfight.zip").normalize();
            candidate=Files.readAllBytes(second);
            check(digest(candidate).equals("016f3e6e70a6e85548b475758589f31d0b300f7764da412115ea7aa449d1a3cc"),"candidate 02 changed");
            try(var archive=new ZipFile(second.toFile())){
                check(archive.size()==4,"count");
                for(String name:List.of("manifest.json","arena.json","rules.json","views.json")){
                    try(var in=archive.getInputStream(archive.getEntry(name))){
                        check(Arrays.equals(in.readAllBytes(),Files.readString(Path.of("src",name))
                            .replace("\r\n","\n").getBytes(UTF_8)),name+" source mismatch");
                    }
                }
            }
            load(loader,file,candidate,OLD);
            var rejected=new Packs(root);
            String result=rejected.reload();
            check(rejected.all().isEmpty() && result.contains("large_cover"),result);
            System.out.println("PASS candidate fallback: "+result);
        }finally{
            Files.deleteIfExists(file);
            Files.delete(root.resolve("packs"));
            Files.delete(root);
        }
    }
}
