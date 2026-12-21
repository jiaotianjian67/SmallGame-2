package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;

public class PinProbe {
    static void camera(){
        for(boolean shift:new boolean[]{true,false}){
            var c=new SearchCamera(shift);
            for(int t=0;t<140;t++)assert !c.update(shift)&&c.flying;
            assert !c.update(false);
            for(int t=1;t<=99;t++)assert !c.update(true)&&!c.flying;
            assert !c.update(false);
            for(int t=1;t<=100;t++)assert c.update(true)==(t==100);
        }
        for(int edge:new int[]{24,31}){
            assert SearchCamera.inside(-edge,1,edge,edge)&&SearchCamera.inside(edge,12,-edge,edge);
            assert !SearchCamera.inside(0,12.01,0,edge)&&!SearchCamera.inside(0,.99,0,edge);
            assert !SearchCamera.inside(edge+1,2,0,edge)&&!SearchCamera.inside(0,2,-edge-1,edge);
        }
    }
    static void verify(Api.Pack pack){
        camera();
        assert Room.modes(pack).size()==2;
        for(var mode:Room.modes(pack))for(int n=2;n<=16;n++){
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++)ids.add(new UUID(0,i));
            var m=new Game(pack,ids,0,23,mode).search;
            assert m.town.edge==(n<=5?24:31);
            assert m.freeLook&&m.extendedShapes&&m.pool.size()==36;
            assert new HashSet<>(m.decor.values()).containsAll(m.pool);
            int h=0;
            while(!m.round.hiding(h))h++;
            var seat=m.round.seats[h];
            for(var shape:m.pool){
                boolean different=!shape.equals(seat.shape);
                assert m.round.copy(h,shape)==different;
                assert seat.shape.equals(shape)&&!m.round.copy(h,shape);
            }
            for(boolean all:new boolean[]{true,false})CaptureProbe.play(pack,mode,n,all);
        }
    }
    public static void main(String[] args)throws Exception{
        if(!PinProbe.class.desiredAssertionStatus())throw new AssertionError();
        var packs=new Packs(Path.of("."));
        String log=packs.reload();
        var before=new TreeMap<String,String>();
        packs.all().forEach((id,p)->before.put(id,p.hash()));
        assert before.size()==11:log;
        var zip=RuntimeProbe.zip;
        byte[] old=Files.readAllBytes(zip);
        RuntimeProbe.pack(Path.of(args[0]),"");
        byte[] good=Files.readAllBytes(zip);
        log=packs.reload();
        var pack=packs.all().get("blockhide");
        if(args.length>1){
            assert log.contains("views:extended_shapes")&&pack.hash().equals(before.get("blockhide")):log;
            System.out.println(log);
        }else{
            assert !pack.hash().equals(before.get("blockhide")):log;
            verify(pack);
            for(String fault:List.of("index","duplicate","size","facing","overflow")){
                RuntimeProbe.pack(Path.of(args[0]),fault);
                log=packs.reload();
                assert log.contains("blockhide")&&packs.all().get("blockhide").hash().equals(pack.hash()):log;
            }
            Files.write(zip,good);
            var cold=new Packs(Path.of("."));
            cold.reload();
            assert cold.all().size()==11&&cold.all().get("blockhide").hash().equals(pack.hash());
            Files.write(Path.of("candidate.zip"),good,StandardOpenOption.CREATE_NEW);
            System.out.println("PASS 60 games, 30 x 36 copies, camera, 5 rejects, cold reload "+pack.hash());
        }
        Files.write(zip,old);
        packs.reload();
        assert packs.all().size()==11;
        before.forEach((id,hash)->{assert packs.all().get(id).hash().equals(hash);});
    }
}
