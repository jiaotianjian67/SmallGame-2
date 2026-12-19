package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.Hit.*;

public class CaptureProbe {
    static void play(Api.Pack pack,Room.Mode mode,int n,boolean all){
        var ids=new ArrayList<UUID>();
        for(int j=0;j<n;j++)ids.add(new UUID(0,j));
        var g=new Game(pack,ids,0,23,mode);
        var m=g.search;
        var r=m.round;
        boolean small=n<=5;
        assert r.scored&&r.extra&&r.infection==mode.id().equals("infection");
        assert g.board().size()==(small?49:63);
        assert m.town.blocks.size()==(small?3935:5914)&&m.decor.size()==(small?144:192);
        assert g.board().cells().keySet().containsAll(m.decor.keySet());
        var targets=new ArrayList<Integer>();
        int hunter=0;
        for(int j=0;j<n;j++)if(r.hiding(j))targets.add(j);else hunter=j;
        int h=hunter,v=targets.getFirst(),last=targets.getLast();
        var seat=r.seats[h];
        m.input=()->{
            int t=r.tick;
            if(t==699)assert !r.activate(h,3,true);
            if(t==700){
                assert r.activate(h,3,true)&&seat.boostUntil==760&&!r.activate(h,3,true);
                assert !r.activate(h,4,false)&&r.activate(h,4,true)&&!r.activate(h,4,true);
                assert r.activate(last,4,true)&&!r.activate(last,4,true);
                assert r.activate(last,5,true)&&r.seats[last].smokeUntil==740&&!r.activate(last,5,true);
                assert r.inspect(h,v,false,3.01,true)==REJECT&&r.inspect(h,v,false,3,false)==REJECT;
                assert r.inspect(h,-1,false,3,true)==MISS&&seat.energy==4;
                assert m.value("captureScore",ids.get(h)).equals("-2")&&seat.nextCheck==760;
            }
            if(t==759)assert r.inspect(h,v,false,3,true)==REJECT;
            if(t==760&&targets.size()>1){
                assert r.inspect(h,v,false,3,true)==FOUND&&seat.points==3&&seat.nextCheck==780;
                assert seat.found==1&&seat.energy==5;
                for(int j=0;j<n;j++)if(r.seeking(j))assert r.inspect(j,v,false,3,true)==REJECT;
            }
            if(t==779&&targets.size()>1)assert r.inspect(h,last,false,3,true)==REJECT;
            if(t==780&&targets.size()>1)assert r.inspect(h,-1,false,3,true)==MISS&&seat.points==1;
            if(t==919)assert !r.seeking(v);
            if(t==920&&targets.size()>1)assert r.seeking(v)==r.infection;
            if(t==1900)assert !r.autoBell(last);
            if(t==3100)assert r.autoBell(last);
            int left=5500-t;
            if(all&&left%20==0&&left/20<Math.max(1,targets.size()-1)){
                assert r.inspect(h,targets.get(targets.size()-1-left/20),false,3,true)==FOUND;
            }
        };
        g.tick(5499,Map.of(),null);
        assert !g.done();
        g.tick(5500,Map.of(),null);
        assert g.done()&&seat.points==5*seat.found-2*seat.misses;
        assert seat.misses==(targets.size()>1?2:1);
        assert seat.found==(all?targets.size():Math.min(1,targets.size()-1));
        for(int i=0;i<n;i++){
            boolean expected=all?!targets.contains(i):targets.contains(i)&&(i!=v||targets.size()==1||r.infection);
            assert g.champions.contains(ids.get(i))==expected;
        }
    }
    public static void main(String[] args)throws Exception{
        if(!CaptureProbe.class.desiredAssertionStatus())throw new AssertionError();
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        var before=new TreeMap<String,String>();
        packs.all().forEach((id,p)->before.put(id,p.hash()));
        assert before.size()==10:log;
        var zip=RuntimeProbe.zip;
        var old=Files.readAllBytes(zip);
        RuntimeProbe.pack(Path.of(args[0]),"");
        var good=Files.readAllBytes(zip);
        log=packs.reload();
        var pack=packs.all().get("blockhide");
        if(args.length>1){
            assert log.contains("blockhide")&&pack.hash().equals(before.get("blockhide")):log;
            System.out.println(log);
        }else{
            assert !pack.hash().equals(before.get("blockhide")):log;
            assert Room.modes(pack).size()==2;
            for(var mode:Room.modes(pack))for(int n=2;n<=16;n++)for(boolean all:List.of(false,true))play(pack,mode,n,all);
            for(String fault:List.of("index","duplicate","size")){
                RuntimeProbe.pack(Path.of(args[0]),fault);
                log=packs.reload();
                assert log.contains("blockhide")&&packs.all().get("blockhide").hash().equals(pack.hash()):log;
            }
            Files.write(zip,good);
            var cold=new Packs(Path.of("."));
            cold.reload();
            assert cold.all().size()==10&&cold.all().get("blockhide").hash().equals(pack.hash());
            Files.write(Path.of("candidate.zip"),good,StandardOpenOption.CREATE_NEW);
            System.out.println("PASS dev15 60 games, 3 rejects, cold reload "+pack.hash());
        }
        Files.write(zip,old);
        packs.reload();
        assert packs.all().size()==10;
        before.forEach((id,sha)->{assert packs.all().get(id).hash().equals(sha);});
    }
}
