package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

// #170 只改终局的内存夹具，独立于地形与道具，不作为发布包。
public final class LastAliveCheck {
    static final UUID A=HOST,B=new UUID(0,2),C=new UUID(0,3);
    static final Foot FALL=new Foot(0,-8,0,false);
    static byte[] fixture(Path path)throws Exception {
        var bytes=new ByteArrayOutputStream();
        try(var in=new ZipFile(path.toFile());var out=new ZipOutputStream(bytes)){
            for(String name:List.of("manifest.json","rules.json","arena.json","views.json")){
                var data=read(in,name);
                if(name.equals("manifest.json"))data.getAsJsonArray("requires").add("rules:finish_on_last_alive");
                if(name.equals("rules.json"))data.getAsJsonObject("end").addProperty("finishOnLastAlive",true);
                out.putNextEntry(new ZipEntry(name));
                out.write(data.toString().getBytes(UTF_8));
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    static void scenarios(Pack p,boolean immediate){
        var solo=new Game(p,List.of(A),0,42);
        solo.tick(1,Map.of(),null);
        check(!solo.done()&&solo.winner()==null,"solo autowin");
        for(int t:new int[]{1,2399,2400}){
            var duel=new Game(p,List.of(A,B),0,42);
            duel.tick(t,Map.of(A,FALL),null);
            check(B.equals(duel.winner()) && duel.done()==(immediate||t==2400),"duel "+t);
            var tie=new Game(p,List.of(A,B),0,42);
            tie.tick(t,Map.of(A,FALL,B,FALL),null);
            check(tie.done()&&tie.winner()==null,"same tick "+t);
        }
        var trio=new Game(p,List.of(A,B,C),0,42);
        trio.tick(1,Map.of(C,FALL),null);
        check(!trio.done()&&trio.winner()==null,"two left");
        trio.tick(2,Map.of(B,FALL),null);
        check(trio.done()&&A.equals(trio.winner()),"trio");
        var timeout=new Game(p,List.of(A,B),0,42);
        timeout.tick(2399,Map.of(),null);
        check(!timeout.done(),"early timeout");
        timeout.tick(2400,Map.of(),null);
        check(timeout.done()&&timeout.winner()==null,"timeout");
        var quit=new Game(p,List.of(A,B),0,42);
        quit.quit(A,1);
        quit.tick(1,Map.of(),null);
        check(B.equals(quit.winner())&&quit.done()==immediate,"quit");
    }
    public static void main(String[] args)throws Exception {
        check(args.length==1 && Set.of("accept","reject").contains(args[0]),"accept|reject");
        boolean enabled=args[0].equals("accept");
        Path original=Path.of("releases/1.3.0/candidate-02/snowfight.zip");
        byte[] old=Files.readAllBytes(original),sample=fixture(original);
        String hash=digest(old);
        check(hash.equals("016f3e6e70a6e85548b475758589f31d0b300f7764da412115ea7aa449d1a3cc"),"archive");
        var root=Files.createTempDirectory(Path.of("checks/build"),"end-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var loader=new Packs(root);
            var pinned=load(loader,file,old,hash);
            scenarios(pinned,false);
            var candidate=load(loader,file,sample,enabled?digest(sample):hash);
            var cold=new Packs(root);
            var msg=cold.reload();
            if(enabled){
                check(cold.all().get("snowfight").hash().equals(digest(sample)),msg);
                scenarios(candidate,true);
            }else check(cold.all().isEmpty()&&msg.contains("finish_on_last_alive"),msg);
            scenarios(load(loader,file,old,hash),false);
            System.out.println("PASS legacy, "+args[0]+", rollback: "+msg);
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
