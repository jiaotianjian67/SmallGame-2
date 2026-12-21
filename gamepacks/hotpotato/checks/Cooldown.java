package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

public class Cooldown {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception{
        var path=Path.of("packs/hotpotato.zip");
        var loader=new Packs(Path.of("."));
        String initial=loader.reload();
        check(loader.all().size()==4,initial);
        var prior=loader.all().get("hotpotato").hash();
        check(prior.equalsIgnoreCase("06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD"),prior);
        Files.copy(Path.of(args[0]),path,StandardCopyOption.REPLACE_EXISTING);
        String response=loader.reload();
        System.out.println(response);
        check(response.contains("模式数量")&&prior.equals(loader.all().get("hotpotato").hash()),response);
        // Isolated parameter checks against actual Ownership. This does not load a fifth mode into a room.
        try(var zip=new ZipFile(path.toFile())){
            var rules=JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("rules.json")).readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var modes=rules.getAsJsonArray("modes");
            check(modes.size()==5,"count");
            for(var entry:modes){
                var m=entry.getAsJsonObject();
                String id=m.get("id").getAsString();
                var config=m.getAsJsonObject("ownership");
                for(int seed=0;seed<64;seed++){
                    var ids=List.of(new UUID(0,1),new UUID(0,2),new UUID(0,3));
                    var s=new Ownership(config,ids,0,seed);
                    UUID a=s.holders().iterator().next();
                    var free=ids.stream().filter(x->!x.equals(a)).toList();
                    UUID b=free.get(0),c=free.get(1);
                    long deadline=s.visibleDeadline();
                    check(s.transfer(a,b,1)&&!s.transfer(b,c,1),id);
                    if(id.equals("classic"))check(s.transfer(b,c,2),id);
                    else check(!s.transfer(b,c,10)&&s.transfer(b,c,11),id);
                    check(!s.transfer(c,a,30)&&s.transfer(c,a,31)&&s.visibleDeadline()==deadline,id);
                    var duel=new Ownership(config,ids.subList(0,2),0,seed);
                    UUID x=duel.holders().iterator().next(),y=ids.get(0).equals(x)?ids.get(1):ids.get(0);
                    check(duel.transfer(x,y,1)&&!duel.transfer(y,x,15)&&duel.transfer(y,x,16),id);
                }
                System.out.println("PASS isolated "+id);
            }
        }
        Files.copy(Path.of(args[1]),path,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        check(loader.all().size()==4&&prior.equals(loader.all().get("hotpotato").hash()),"restore");
    }
}
