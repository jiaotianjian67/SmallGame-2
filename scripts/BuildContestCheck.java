package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.zip.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.PlotField.Plot;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

public final class BuildContestCheck implements BuildRound.Host {
    final Set<UUID> enabled=new HashSet<>(),paid=new HashSet<>();
    final List<Integer> alerts=new ArrayList<>();
    boolean ready;
    int writes,failures,notices;
    public void floorNotice(UUID owner,String message){notices++;}
    public boolean prepared(UUID p,Plot plot,String template){return ready;}
    public boolean reviewReady(Plot p){return ready;}
    public void creative(UUID p,boolean on){if(on)enabled.add(p);else enabled.remove(p);}
    public boolean allowed(String state,boolean floor){return Set.of("minecraft:stone","minecraft:glass",PlotField.BASE).contains(state);}
    public boolean write(Plot plot,Pos pos,String state){writes++;if(failures>0){failures--;return false;}return true;}
    public boolean restore(Plot plot,String template,int budget){return ready;}
    public void alert(int s,boolean title){assert title==(s!=30);alerts.add(s);}
    public void award(UUID match,String topic,int players,BuildRound.Result r){assert paid.add(r.owner());}
    static JsonObject fixture(Path dir)throws Exception{
        var data=new JsonObject();
        for(var part:PARTS)data.add(part,parse(Files.readString(dir.resolve("src/"+part+".json"))));
        var m=data.getAsJsonObject("manifest");
        if(!m.has("version"))m.addProperty("version","0.0.0");
        return data;
    }
    static void put(Path path,JsonObject data)throws IOException{
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(String key:PARTS){
                zip.putNextEntry(new ZipEntry(key+".json"));zip.write(data.get(key).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(!BuildContestCheck.class.desiredAssertionStatus())throw new AssertionError("需要 -ea");
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path tmp=Files.createTempDirectory("contest-test-");
        try{new BuildContestCheck().run(args,tmp);}
        finally{try(var paths=Files.walk(tmp)){for(var f:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(f);}}
    }
    void run(String[] args,Path tmp)throws Exception{
        var dir=Files.createDirectory(tmp.resolve("packs"));
        if(args.length>1)try(var files=Files.newDirectoryStream(Path.of(args[1]),"*.zip")){
            for(var f:files)Files.copy(f,dir.resolve(f.getFileName()));
        }
        var packs=new Packs(tmp,true);packs.reload();int old=packs.all().size();
        var data=fixture(Path.of(args[0]));var file=dir.resolve("contest.zip");put(file,data);
        String status=packs.reload();assert packs.all().size()==old+1:status;
        var pack=packs.all().get("buildmaster");var plan=BuildPlan.read(pack);
        var legacy=new Packs(tmp);legacy.reload();assert legacy.all().size()==old;
        var topics=data.getAsJsonObject("rules").getAsJsonObject("topics");
        for(var mode:List.of("生电","节日","普通")){
            topics.addProperty("mode",mode);var bank=new ThemeBank(topics);
            assert bank.rows.size()==500;
            for(int i=0;i<64;i++)assert bank.draw(new Random(i),Set.of(),List.of()).stream().map(ThemeBank.Topic::group).distinct().count()==5;
        }
        var rows=topics.getAsJsonArray("rows");rows.add(rows.get(0));put(file,data);packs.reload();
        assert packs.all().get(pack.id()).hash().equals(pack.hash());
        for(int size:List.of(4,6,32))round(plan,size,tmp);
        for(int failures:new int[]{0,7,8})new BuildContestCheck().deadline(plan,failures);
        System.out.println("PASS packs="+old+"+1, 500 topics, 192 draws, rollback, 4/6/32, jury, awards, archive, projection");
    }
    void deadline(BuildPlan plan,int misses){
        ready=true;
        var ids=java.util.stream.IntStream.range(0,4).mapToObj(i->new UUID(0,i)).toList();
        var r=new BuildRound(UUID.randomUUID(),plan,ids,new Random(269),this,Set.of(),List.of());
        for(int i=0;i<=plan.voteTicks();i++)r.tick();
        var a=ids.getFirst();
        for(int i=1;i<=5;i++)assert r.field.edit(a,0,new Pos(0,i,0),"minecraft:stone");
        for(int i=plan.buildTicks();i>24;i--)r.tick();
        failures=misses;
        assert r.field.floor(a,0,"minecraft:glass");
        for(int t=24;t>0;t--){
            if(t==23||t==2||t==1){
                assert !r.field.floor(a,0,"minecraft:stone");
                assert r.field.menu(a,0,List.of(),"全部","",0).current().equals("minecraft:glass");
            }
            writes=0;r.tick();assert writes<=32;
        }
        assert notices>=3&&enabled.isEmpty();
        if(misses<=7){
            assert r.phase()==BuildRound.Phase.TRANSFER;
            assert Collections.frequency(r.field.snapshot(a).values(),"minecraft:glass")==729;
        }else{
            assert r.phase()==BuildRound.Phase.CANCELLED&&r.restore()&&paid.isEmpty();
        }
    }
    void round(BuildPlan plan,int n,Path tmp)throws Exception{
        paid.clear();alerts.clear();ready=false;
        var seats=java.util.stream.IntStream.rangeClosed(1,n).mapToObj(i->new UUID(0,i)).toList();
        UUID a=seats.getFirst(),b=seats.getLast();
        var r=new BuildRound(UUID.randomUUID(),plan,seats,new Random(n),this,Set.of(),List.of());
        assert r.pollDisplay().orElseThrow().size()==7&&r.pollDisplay().isEmpty();
        assert r.vote(a,2)&&r.vote(a,4)&&r.screen(a).votes().get(4)==1;
        for(int i=0;i<601;i++)r.tick();
        assert enabled.isEmpty()&&!r.vote(a,1)&&r.theme().equals(r.options.get(4).title());
        ready=true;r.tick();assert enabled.size()==n;
        var f=r.field;String stone="minecraft:stone";
        assert !f.edit(a,1,new Pos(0,1,0),stone)&&!f.floor(a,1,stone);
        assert !f.edit(a,0,new Pos(0,0,0),stone)&&!f.edit(a,0,new Pos(14,1,0),stone);
        assert !f.edit(a,0,new Pos(0,1,0),"minecraft:command_block");
        int elapsed=0;
        for(var p:seats){
            int seat=f.plot(p).seat();
            if(seat==20){r.tick();elapsed++;}
            assert f.edit(p,seat,new Pos(0,0,0),PlotField.AIR);
            assert f.floor(p,seat,"minecraft:glass")&&f.floor(p,seat,stone);
            for(int i=0;i<5;i++)assert f.edit(p,seat,new Pos(i,1,0),stone);
        }
        var menu=f.menu(a,0,List.of(new PlotField.Material(stone,"岩石","石头")),"最近","石",0);
        assert menu.items().size()==1&&menu.current().equals(stone);
        r.disconnect(b,false);
        for(int i=0;i<599;i++){writes=0;r.tick();assert writes<=1024;}
        assert r.reconnect(b);
        if(n==4)r.disconnect(b,false);
        for(int i=599+elapsed;i<4800;i++)r.tick();
        assert !r.reconnect(b)&&enabled.isEmpty()&&!f.edit(a,0,new Pos(0,1,0),PlotField.AIR);
        assert alerts.equals(List.of(60,30,10,9,8,7,6,5,4,3,2,1,0));
        assert f.snapshot(a).size()==734;
        int total=n==4?3:n;
        ready=false;r.tick();assert r.phase()==BuildRound.Phase.TRANSFER;ready=true;
        for(int i=1;i<=total;i++){
            r.tick();int owners=0;
            for(var p:seats){
                var s=r.screen(p);assert s.revealed()==null&&s.number()==i&&s.remaining()==200;
                if(!s.canRate()){owners++;assert !r.rate(p,i,4);continue;}
                assert !r.rate(p,i+1,1);
                if(p!=b){assert r.rate(p,i,1)&&r.rate(p,i,p==a?0:4);}
            }
            assert owners==(n==4?2:1);
            for(int t=0;t<200;t++)r.tick();
            assert !r.rate(a,i,3);
        }
        assert !BuildRound.penalized(6,8)&&BuildRound.penalized(7,8)&&!BuildRound.penalized(4,4);
        for(int i=0;i<100;i++)r.tick();
        for(int rank=3;rank>0;rank--){
            assert r.screen(a).rank()==rank;
            for(int i=0;i<160;i++)r.tick();
        }
        r.settle();r.settle();assert paid.size()==total;
        assert r.results().stream().filter(x->x.owner().equals(a)).findFirst().orElseThrow().penalty()==(n>=6);
        var root=tmp.resolve("works"+n);var time=Instant.now();
        var store=new ExhibitStore(root,a::equals,Clock.fixed(time,ZoneOffset.UTC),1L<<30);
        store.save(r);store.save(r);assert store.gallery(a).size()==3;
        var e=store.pin(a,store.gallery(a).getFirst());
        try{store.export(b,e);throw new AssertionError();}catch(IllegalArgumentException expected){}
        var projection=Files.write(tmp.resolve("test.litematic"),store.export(a,e));
        assert Projection.read(projection).blocks().size()==734;
        var later=new ExhibitStore(root,a::equals,Clock.fixed(time.plus(Duration.ofDays(30)),ZoneOffset.UTC),1L<<30);
        assert later.expire()==2&&later.gallery(a).equals(List.of(e));
        ready=false;assert !r.restore();ready=true;assert r.restore();
    }
}
