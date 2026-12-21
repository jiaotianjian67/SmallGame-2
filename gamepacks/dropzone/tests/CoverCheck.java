package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

// 实际 Game，合成脚底样本。由可见方块颜色独立核对归属与分数。
public final class CoverCheck implements Effects {
    final Game game;
    final List<UUID> ids;
    final Map<Pos,String> board=new HashMap<>();
    final Set<Pos> changed=new HashSet<>();
    int tick;

    CoverCheck(Pack pack,Room.Mode mode,int n){
        ids=new ArrayList<>();
        for(int i=0;i<n;i++) ids.add(new UUID(0,i+1));
        game=new Game(pack,ids,0,1,mode);
    }
    public void particle(Pos p){}
    public void block(Pos pos,String key){
        assert Math.abs(pos.x())<=5 && Math.abs(pos.z())<=5 && pos.y()==0;
        assert changed.add(pos):pos;
        assert game.landing.seatSeals.contains(key):key;
        board.put(pos,key);
    }
    void step(Map<UUID,Foot> feet){
        changed.clear();
        game.tick(++tick,feet,this);
        assert changed.size()<=ids.size();
        int total=0;
        for(int i=0;i<ids.size();i++){
            int score=Collections.frequency(board.values(),game.landing.seatSeals.get(i));
            assert game.landing.player(ids.get(i)).points==score:tick+" seat "+i;
            assert PackCheck.value(game,ids.get(i),"points").equals(""+score);
            total+=score;
        }
        assert total==board.size();
    }
    record Dive(int seat,double x,double z){}
    void dive(Dive... events){
        for(int y=2;y>=1;y--){
            var feet=new LinkedHashMap<UUID,Foot>();
            for(var id:ids) feet.put(id,new Foot(.5,41,-5.5,true));
            for(var d:events) feet.put(ids.get(d.seat),new Foot(d.x,y,d.z,y==1));
            step(feet);
        }
    }
    void owner(int x,int z,int seat){
        assert Objects.equals(board.get(new Pos(x,0,z)),seat<0?null:game.landing.seatSeals.get(seat)):tick+" "+board;
    }
    void changes(){
        dive(new Dive(0,.5,.5),new Dive(1,1.5,.5));
        owner(0,0,0);
        dive(new Dive(1,.5,.5));
        owner(0,0,1);
        dive(new Dive(1,.5,.5));
        assert board.size()==2;
        dive(new Dive(0,1.5,.5));
        dive(new Dive(1,1.5,.5),new Dive(0,.5,.5));
        owner(0,0,0);
        owner(1,0,1);
        dive(new Dive(0,.25,.5),new Dive(2,.55,.5));
        owner(0,0,2);
        dive(new Dive(2,7,.5),new Dive(1,-6,.5));
        for(int t=0;t<100;t++) dive();
        assert board.size()==2;
    }

    void ties(){
        dive(new Dive(1,.25,.5),new Dive(2,.75,.5));
        owner(0,0,-1);
        dive(new Dive(0,.5,.5));
        dive(new Dive(2,.75,.5),new Dive(1,.25,.5));
        owner(0,0,0);
        while(tick<1798) dive();
        dive(new Dive(2,1.5,.5));
        assert game.done() && game.champions.equals(List.of(ids.get(0),ids.get(2)));
    }
    void deadline(){
        for(int i=0;i<121;i++) dive(new Dive(i%2,i%11-4.5,i/11-4.5));
        assert board.size()==121 && !game.done();
        assert game.landing.player(ids.get(0)).points==61;
        while(tick<1798) dive();
        assert !game.done();
        dive(new Dive(1,-4.5,-4.5));
        owner(-5,-5,1);
        assert game.landing.player(ids.get(1)).points==61;
        assert game.done() && game.champions.equals(List.of(ids.get(1)));
    }
    void many(){
        int[] owners=new int[121];
        Arrays.fill(owners,-1);
        for(int t=0;t<900;t++){
            var events=new Dive[ids.size()];
            for(int i=0;i<ids.size();i++){
                int k=(t*17+i*7)%121;
                owners[k]=i;
                events[i]=new Dive(i,k%11-4.5,k/11-4.5);
            }
            dive(events);
            for(int k=0;k<121;k++)owner(k%11-5,k/11-5,owners[k]);
            assert game.done()==(t==899);
        }
        assert board.size()==121;
        int[] scores=new int[ids.size()];
        for(int i:owners)scores[i]++;
        int top=Arrays.stream(scores).max().orElseThrow();
        var best=new HashSet<UUID>();
        if(ids.size()>1) for(int i=0;i<scores.length;i++)if(scores[i]==top)best.add(ids.get(i));
        assert new HashSet<>(game.champions).equals(best);
    }

    public static void main(String[] args)throws Exception {
        if(!CoverCheck.class.desiredAssertionStatus()) throw new AssertionError("-ea");
        var root=Files.createTempDirectory(Path.of(args[0]),"cover-");
        var dir=Files.createDirectory(root.resolve("packs"));
        try(var zips=Files.newDirectoryStream(Path.of(args[2]),"*.zip")){
            for(var zip:zips) PackCheck.copy(zip,dir);
        }
        var loader=new Packs(root);
        var report=loader.reload();
        var before=new HashMap<>(loader.all());
        assert before.size()==10 && before.get("dropzone").version().equals("1.0.2"):report;
        var file=dir.resolve("dropzone.zip");
        Files.copy(Path.of(args[1]),file,StandardCopyOption.REPLACE_EXISTING);
        report=loader.reload();
        if(args.length==4 && args[3].equals("reject")){
            assert report.contains("缺少必需能力") && loader.all().equals(before):report;
            System.out.println("PASS rejected, original 10 retained");
            return;
        }
        var pack=loader.all().get("dropzone");
        var modes=Room.modes(pack);
        assert modes.stream().map(Room.Mode::id).toList().equals(List.of("classic","one","race","cover")):report;
        assert pack.version().equals("1.1.0") && loader.all().size()==10:report;
        before.forEach((k,v)->{
            if(!k.equals("dropzone")) assert loader.all().get(k).hash().equals(v.hash());
        });
        var mode=modes.getLast();
        new CoverCheck(pack,mode,3).changes();
        new CoverCheck(pack,mode,3).ties();
        new CoverCheck(pack,mode,2).deadline();
        for(int n=1;n<=16;n++) new CoverCheck(pack,mode,n).many();
        var ids=List.of(new UUID(0,1),new UUID(0,2),new UUID(0,3));
        for(var other:modes.subList(0,3)){
            SeatCheck.mixed(pack,other,false);
            MixedCheck.mixed(new Game(pack,ids,0,1,other).landing.round,false);
            for(int n=1;n<=16;n++){
                PackCheck.pool(pack,other,n);
                PackCheck.sides(pack,other,n);
            }
            if(other.id().equals("one"))for(int i=0;i<4;i++) PoolCheck.health(pack,other,ids,i);
        }
        Files.copy(Path.of(args[2]).resolve("dropzone.zip"),file,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        assert loader.all().get("dropzone").hash().equals(before.get("dropzone").hash());
        System.out.println("PASS capture, score conservation and rollback");
    }
}
