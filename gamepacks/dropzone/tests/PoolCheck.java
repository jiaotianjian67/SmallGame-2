package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

// 输入顺序为临时目录、新包、含 1.0.1 的旧十包目录。只写入新建夹具。
public final class PoolCheck {
    static void health(Api.Pack pack,Room.Mode mode,List<UUID> ids,int scenario){
        var game=new Game(pack,ids,0,1,mode);
        var fx=new SeatCheck.Paint();
        var a=ids.get(0);
        var b=ids.get(1);
        var idle=new Api.Foot(.5,41,-5.5,true);
        var feet=new HashMap<UUID,Api.Foot>();
        for(var id:ids) feet.put(id,idle);
        assert PackCheck.value(game,a,"lives").equals("20");
        // 0: 完全同分但余血不同；1: 截止刻高分者死亡；2: 同刻全灭；3: 仅一人存活。
        for(int t=1;t<=1800;t++){
            int step=t-(scenario==3?1700:1756);
            if(step>0 && step<=44){
                int turn=(step-1)/2;
                boolean jump=step%2==1;
                for(var id:ids){
                    boolean bad=turn>=12 && switch(scenario){
                        case 0 -> id.equals(a) && turn==12;
                        case 1 -> id.equals(a);
                        case 2 -> true;
                        default -> !id.equals(b);
                    };
                    boolean scoring=scenario==0 ? turn==13 && !id.equals(ids.get(2)) : turn<12 && id.equals(a);
                    double x=turn%11-4.5,z=turn/11-4.5;
                    if(bad){
                        x=turn%2==0?-6.5:-4.5; // 交替出界和已封格
                        z=-4.5;
                    }
                    feet.put(id,bad||scoring?new Api.Foot(x,jump?2:1,z,!jump):idle);
                }
            } else feet.replaceAll((id,f)->idle);
            game.tick(t,feet,fx);
            if(step==26){
                assert PackCheck.value(game,a,"lives").equals("18");
                assert game.landing.player(a).points==(scenario==0?0:11);
            }
            if(step==28 && scenario==0){
                assert PackCheck.value(game,a,"rank").equals("1");
                assert PackCheck.value(game,b,"rank").equals("1");
            }
            if(step==44 && scenario==3) assert PackCheck.value(game,b,"rank").equals("1");
            assert game.done()==(t==1800);
        }
        if(scenario==0){
            assert game.landing.player(a).lives==18 && game.landing.player(b).lives==20;
            assert game.champions.equals(List.of(a,b)):game.champions;
        }else{
            assert !game.alive(a) && game.landing.player(a).points==2;
            assert game.champions.equals(scenario==2?List.of():scenario==3?List.of(b):ids.subList(1,3)):game.champions;
        }
    }

    public static void main(String[] args)throws Exception {
        if(!PoolCheck.class.desiredAssertionStatus()) throw new AssertionError("-ea");
        var root=Files.createTempDirectory(Path.of(args[0]),"pool-");
        var dir=Files.createDirectory(root.resolve("packs"));
        try(var zips=Files.newDirectoryStream(Path.of(args[2]),"*.zip")){
            for(var zip:zips) PackCheck.copy(zip,dir);
        }
        var loader=new Packs(root);
        var report=loader.reload();
        var before=new HashMap<>(loader.all());
        var old=before.get("dropzone");
        assert before.size()==10 && old.version().equals("1.0.1"):report;
        for(var mode:Room.modes(old)) SeatCheck.mixed(old,mode,true);
        var file=dir.resolve("dropzone.zip");
        Files.copy(Path.of(args[1]),file,StandardCopyOption.REPLACE_EXISTING);
        report=loader.reload();
        if(args.length==4 && args[3].equals("reject")){
            assert report.contains("缺少必需能力") && loader.all().equals(before):report;
            System.out.println("PASS rejected, original 10 retained");
            return;
        }
        var pack=loader.all().get("dropzone");
        assert pack.version().equals("1.0.2") && loader.all().size()==10:report;
        before.forEach((k,v)->{
            if(!k.equals("dropzone")) assert loader.all().get(k).hash().equals(v.hash());
        });
        var ids=List.of(new UUID(0,1),new UUID(0,2),new UUID(0,3));
        assert Room.modes(pack).stream().map(Room.Mode::id).toList().equals(List.of("classic","one","race"));
        for(var mode:Room.modes(pack)){
            SeatCheck.mixed(pack,mode,false);
            var timeout=new Game(pack,ids,0,1,mode);
            var idle=new Api.Foot(.5,41,-5.5,true);
            var fx=new SeatCheck.Paint();
            var first=ids.getFirst();
            timeout.tick(1,Map.of(first,new Api.Foot(.5,2,.5,false)),fx);
            timeout.tick(2,Map.of(first,new Api.Foot(.5,1,.5,true)),fx);
            var p=timeout.landing.player(first);
            assert p.points==1;
            for(int t=3;t<=102;t++) timeout.tick(t,Map.of(first,idle),fx);
            assert p.points==0 && p.failures==1 && p.lives==(mode.id().equals("one")?20:-1);
            MixedCheck.mixed(new Game(pack,ids,0,1,mode).landing.round,false);
            for(int n=1;n<=16;n++){
                PackCheck.pool(pack,mode,n);
                PackCheck.sides(pack,mode,n);
            }
            if(mode.id().equals("one")) for(int i=0;i<4;i++) health(pack,mode,ids,i);
            for(int n=0;n<=3;n++)
                MixedCheck.deadline(new Game(pack,ids,0,1,mode).landing.round,n,
                        n==0?List.of(0,1,2):java.util.stream.IntStream.range(0,n).boxed().toList());
        }
        Files.copy(Path.of(args[2]).resolve("dropzone.zip"),file,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        assert loader.all().get("dropzone").hash().equals(old.hash());
        System.out.println("PASS mixed footprint, simultaneous retry, deadline, 10 packs and rollback");
    }
}
