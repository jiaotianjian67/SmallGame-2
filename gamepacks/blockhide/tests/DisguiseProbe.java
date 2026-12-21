package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class DisguiseProbe {
    public static void main(String[] args)throws Exception{
        if(!DisguiseProbe.class.desiredAssertionStatus())throw new AssertionError();
        var names=new HashSet<String>();
        for(var f:Class.forName("net.minecraft.world.level.block.Blocks",false,DisguiseProbe.class.getClassLoader()).getFields())
            names.add(f.getName().toLowerCase(Locale.ROOT));
        var shapes=Schema.parse(Files.readString(Path.of("shapes.json"))).getAsJsonArray();
        int allowed=0, rejected=0;
        for(var entry:shapes){
            var o=entry.getAsJsonObject();
            var block=o.get("block").getAsString();
            assert names.contains(block):block;
            try{
                new SearchRound.Shape(block,o.has("facing")?o.get("facing").getAsString():"");
                allowed++;
            }catch(IllegalArgumentException ex){rejected++;}
        }
        assert allowed==12&&rejected==24;
        var packs=new Packs(Path.of("."));
        var log=packs.reload();
        assert packs.all().size()==11:log;
        var previous=packs.all().get("blockhide").hash();
        var file=Path.of("packs/blockhide.zip");
        var original=Files.readAllBytes(file);
        try(var input=new ZipInputStream(new java.io.ByteArrayInputStream(original));
            var output=new ZipOutputStream(Files.newOutputStream(file))){
            for(ZipEntry e;(e=input.getNextEntry())!=null;){
                byte[] content=input.readAllBytes();
                if(e.getName().equals("rules.json")){
                    var rules=Schema.parse(new String(content,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    rules.getAsJsonObject("search").add("pool",shapes);
                    content=rules.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                output.putNextEntry(new ZipEntry(e.getName()));
                output.write(content);
                output.closeEntry();
            }
        }
        log=packs.reload();
        assert log.contains("外观材质")&&packs.all().get("blockhide").hash().equals(previous):log;
        System.out.println("PASS 36 vanilla fields, 12 accepted, 24 rejected, retained revision. "+log);
    }
}
