package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class Check {
    static final UUID A=new UUID(0,1), B=new UUID(0,2);
    static final String[] LABEL={"热身","加速","密集","极限","决胜"};
    static final int[] FROM={0,400,900,1500,2400,3600};
    // Per-cell material rolls must not change danger timing, positions or coverage.
    static final java.security.MessageDigest schedule=digest();
    static java.security.MessageDigest digest(){
        try{return java.security.MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static void recordBatch(int n,int seed,Zones.Batch b){
        var bytes=java.nio.ByteBuffer.allocate(32+8*b.cells().size());
        bytes.putInt(n).putInt(seed).putLong(b.start()).putLong(b.due()).putInt(b.descent()).putInt(b.cells().size());
        b.cells().stream().sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z))
            .forEach(p->bytes.putInt(p.x()).putInt(p.z()));
        schedule.update(bytes.array());
    }
    static int duplicateCells;
    static final int SEEDS=12;
    static int[] radii={8,8,9,9,10,10,10,10,11,11,11,12,12,13,13,13};
    static final int[] CELLS={113,149,197,253,317,377,441,529,613,709,797,901};
    static final int[][] coverage=new int[6][5];
    static final int[] runs=new int[6];
    static int peak, skipped, batches, pairs, longest;
    static int phase(long t){
        int i=0;
        while(i<4&&t>=FROM[i+1])i++;
        return i;
    }
    static final class Probe implements Zones.Sink {
        final Map<Long,Integer> reserved=new HashMap<>();
        final Map<Long,Set<Pos>> expected=new TreeMap<>();
        final Map<Pos,Long> seen=new HashMap<>();
        final Board board;
        List<Zones.Batch> active=List.of();
        boolean accept=true;
        long previous=-8;
        int clears;
        Probe(Game game){board=game.board();}
        public boolean reserve(Zones.Batch b){
            if(!accept)return false;
            assert b.cells().size()<=32 && b.due()-b.start()>=16;
            assert !b.red(b.due()-b.descent()-1)&&b.red(b.due()-b.descent());
            reserved.merge(b.due(),b.cells().size(),Integer::sum);
            expected.computeIfAbsent(b.due(),k->new HashSet<>()).addAll(b.cells());
            for(var p:b.cells()){
                assert board.cells().containsKey(p);
                assert reachable(p,board.radius());
                longest=Math.max(longest,(int)(b.start()-seen.getOrDefault(p,0L)));
                seen.put(p,b.start());
            }
            return true;
        }
        public void frame(long t,List<Zones.Batch> list,Set<Pos> landed){
            var due=expected.remove(t);
            assert landed.equals(due==null?Set.of():due);
            if(due!=null){
                duplicateCells+=reserved.remove(t)-landed.size();
                assert t-previous>=8;
                previous=t;
                for(var p:landed){
                    boolean exit=false;
                    for(int d:new int[]{1,-1})for(Pos q:List.of(new Pos(p.x()+d,0,p.z()),new Pos(p.x(),0,p.z()+d)))
                        if(!landed.contains(q)&&board.cells().containsKey(q)&&ArenaGeometry.supported(board,q.x()+.5,q.z()+.5))exit=true;
                    assert exit;
                }
            }
            active=list;
            int total=0,created=0;
            for(var b:list){
                assert t>=b.start()&&t<b.due();
                total+=b.cells().size();
                if(b.start()==t)created++;
            }
            assert total<=64&&list.size()<=8&&created<=1;
            peak=Math.max(peak,total);
        }
        public boolean shown(UUID id,long start){return B.equals(id)||start>=visibleFrom;}
        long visibleFrom;
        public void clear(){clears++;active=List.of();expected.clear();reserved.clear();}
        Foot target(long due,double y){
            var p=expected.get(due).stream().filter(q->ArenaGeometry.supported(board,q.x()+.5,q.z()+.5)).findFirst().orElseThrow();
            return new Foot(p.x()+.5,y,p.z()+.5,y==1);
        }
    }
    static boolean reachable(Pos p,int limit){
        return p.x()*p.x()+p.z()*p.z()<=limit*limit;
    }
    // Walk one block in eight ticks, starting only after the warning has been visible for eight ticks.
    static class Walker {
        Pos here=new Pos(0,0,0), target=here;
        int remaining;
        Foot step(int t,Probe s){
            if(remaining==0){
                var danger=s.expected.get((long)t+7);
                if(danger!=null&&danger.contains(here)){
                    for(int d:new int[]{1,-1})for(Pos q:List.of(new Pos(here.x()+d,0,here.z()),new Pos(here.x(),0,here.z()+d)))
                        if(ArenaGeometry.supported(s.board,q.x()+.5,q.z()+.5)&&!danger.contains(q))target=q;
                    assert !target.equals(here);
                    remaining=8;
                }
            }
            if(remaining>0)remaining--;
            double f=remaining/8.0;
            double x=target.x()*(1-f)+here.x()*f, z=target.z()*(1-f)+here.z()*f;
            if(remaining==0)here=target;
            return new Foot(x+.5,1,z+.5,true);
        }
    }
    static void endurance(Pack pack,int n,int seed){
        var ids=IntStream.rangeClosed(1,n).mapToObj(i->new UUID(0,i)).toList();
        var room=new Room(pack,1);
        var g=room.game=new Game(pack,ids,0,seed);
        var board=g.board();
        ArenaGeometry.validate(board);
        assert board.radius()==radii[n-1]&&board.layers()==1;
        if(radii[0]==12){
            assert board.innerMargin()==0&&board.outerMargin()==4&&!board.perimeter();
            assert !board.cells().containsKey(new Pos(board.radius()+1,0,0));
            assert ArenaGeometry.inside(board,board.radius()+3.5,.5);
        }else assert board.innerMargin()==1;
        var s=new Probe(g);
        g.project(s);
        var walker=new Walker();
        int tier=board.radius()-radii[0];
        assert board.cells().size()==CELLS[board.radius()-6];
        if(n>1)runs[tier]++;
        int end=n==1?2400:3600;
        for(int t=0;t<end;t++){
            if(t>0)g.tick(t,Map.of(A,walker.step(t,s)),null);
            assert g.alive(A);
            assert !g.done();
            if(t==FROM[phase(t)]||t+1==FROM[phase(t)+1]){
                String label=LABEL[phase(t)];
                assert g.fields(A).stream().anyMatch(f->f.id().equals("phase")&&f.value().equals(label));
            }
            int same=0;
            for(var b:s.active){
                if(b.start()==t){
                    if(n>1)coverage[tier][phase(t)]+=b.cells().size();
                    recordBatch(n,seed,b);
                    batches++;
                }
                if(b.due()==2416)same++;
            }
            if(t==2400&&same==2)pairs++;
        }
        for(var p:board.cells().keySet())if(reachable(p,board.radius())){
            assert s.seen.containsKey(p):List.of(n,seed,p);
            longest=Math.max(longest,end-s.seen.get(p).intValue());
        }
        skipped+=g.zones.skipped;
        if(n==1){
            g.tick(end,Map.of(A,walker.step(end,s)),null);
            assert g.done()&&A.equals(g.winner())&&g.score(A)==2400;
            assert MatchReport.create(room,A,end).personal().equals("限时挑战成功");
        }else{
            assert room.finish()&&!room.finish();
        }
        assert s.clears==1&&s.active.isEmpty();
    }
    static void cases(Pack pack){
        assert Zones.cell(-.001,0).x()==-1&&Zones.cell(0,0).x()==0;
        for(int i=0;i<6;i++){
            var g=new Game(pack,List.of(A,B),0,17);
            var s=new Probe(g);
            if(i==5)s.accept=false;
            g.project(s);
            Foot hit=i==5?new Foot(.5,1,.5,true):s.target(40,1);
            for(int t=1;t<40;t++)g.tick(t,Map.of(A,hit),null);
            assert g.alive(A);
            if(i==3)s.visibleFrom=1;
            Foot a=switch(i){
                case 1->s.target(40,1.8);
                case 2->s.target(40,Math.nextDown(1.8));
                case 4->{
                    Pos p=g.board().cells().keySet().stream().filter(q->!s.expected.get(40L).contains(q)
                        &&ArenaGeometry.supported(g.board(),q.x()+.5,q.z()+.5)).findFirst().orElseThrow();
                    yield new Foot(p.x()+.5,1,p.z()+.5,true);
                }
                default->hit;
            };
            g.tick(40,Map.of(A,a,B,hit),null);
            if(i==5){
                assert !g.done()&&g.zones.skipped==2;
                g.quit(B,41);g.tick(41,Map.of(),null);
                assert A.equals(g.winner());
            }else{
                boolean dodge=i==1||i==3||i==4;
                assert g.done()&&!g.alive(B)&&g.reason(B).equals("方块击中");
                var room=new Room(pack,1);
                room.game=g;
                var report=MatchReport.create(room,B,40);
                assert report.personal().equals("方块击中")&&report.result()==(dodge?MatchReport.Result.LOSS:MatchReport.Result.DRAW);
                assert g.alive(A)==dodge&&Objects.equals(g.winner(),dodge?A:null);
            }
            assert s.clears==1;
        }
        var l=new Room(pack,1);
        var r=new Room(pack,2);
        var one=l.game=new Game(pack,List.of(A,B),0,13);
        var two=r.game=new Game(pack,List.of(A,B),0,13);
        var left=new Probe(one);
        var right=new Probe(two);
        one.project(left);two.project(right);
        for(int tick=1;tick<40;tick++){
            one.tick(tick,Map.of(),null);
            two.tick(tick,Map.of(),null);
            assert left.active.equals(right.active);
        }
        assert l.finish()&&left.active.isEmpty()&&!right.active.isEmpty();
        two.tick(40,Map.of(A,right.target(40,1)),null);
        assert B.equals(two.winner())&&one.alive(A)&&right.clears==1;
        for(int seed=0;seed<64;seed++){
            var g=new Game(pack,List.of(A),0,seed);
            var s=new Probe(g);g.project(s);
            for(int t=1;t<2400;t++)g.tick(t,Map.of(),null);
            if(!s.expected.containsKey(2400L))continue;
            g.tick(2400,Map.of(A,s.target(2400,1)),null);
            assert g.done()&&!g.alive(A)&&g.winner()==null&&g.score(A)==2400;
            assert s.clears==1;
            return;
        }
        throw new AssertionError("deadline impact not exercised");
    }
    public static void main(String[] args)throws Exception{
        if(!Check.class.desiredAssertionStatus())throw new IllegalStateException("enable assertions");
        var root=Files.createTempDirectory(Path.of("tests"),"check-");
        var packs=Files.createDirectory(root.resolve("packs"));
        var zip=packs.resolve("blockrain.zip");
        try{
            Files.copy(Path.of(args[0]),zip);
            var loader=new Packs(root);
            var status=loader.reload();
            var pack=Objects.requireNonNull(loader.all().get("blockrain"),status);
            assert pack.min()==1&&pack.max()==16&&pack.version().equals("1.0.0");
            boolean legacy=pack.hash().equalsIgnoreCase("3f3d136418aafc1973dbfbbb5a39f24aeba17fb6813bdbea852f41245400ada2")
                ||pack.hash().equalsIgnoreCase("47774a2196040e506a94060224eadedfc15eeb2b8b6eb81bc40554a899cc7a80");
            if(legacy)radii=new int[]{6,6,6,6,7,7,7,7,8,8,8,8,9,9,9,9};
            boolean expanded=!legacy&&!pack.hash().equalsIgnoreCase("7a6040a72f6a78059f09b96ef8bd805bc9d0291fedf4d79a073ea89c5c4b30a4");
            if(expanded){
                radii=new int[]{12,12,14,14,15,15,15,15,17,17,17,17,17,17,17,17};
                var edge=new Game(pack,List.of(A,B),0,17);
                assert edge.board().outerMargin()==4&&!edge.board().perimeter();
                edge.tick(1,Map.of(A,new Foot(14.5,-2,.5,false)),null);
                assert edge.alive(A);
                edge.tick(2,Map.of(A,new Foot(14.5,-2.01,.5,false)),null);
                assert !edge.alive(A)&&B.equals(edge.winner());
            }
            cases(pack);
            for(int n=1;n<=16;n++)for(int seed=0;seed<SEEDS;seed++)endurance(pack,n,seed);
            assert pairs>0;
            String trace=HexFormat.of().formatHex(schedule.digest());
            assert trace.equals(expanded?"cd7049ca75d5c8c75fe0f9928628f94c5bd0132a0d6be48980beb9041f2761cd":
                legacy?"3ecac3f9226aa56643633c6d6560b4b973dc2524935134c0cf95ca6593ae9a13":
                "8aa1e5b080c47ec01fbe87f67dfcd7adb03d44ca375a49e70e87bdcc2c01b8bc"):trace;
            assert duplicateCells>0;
            System.out.println("schedule SHA256 "+trace+" duplicate cells="+duplicateCells);
            System.out.println("pack "+pack.hash()+" batches="+batches+" peak="+peak+" skipped="+skipped+
                " paired="+pairs+" maxGap="+longest);
            for(int r=0;r<=radii[15]-radii[0];r++){
                if(runs[r]==0)continue;
                System.out.print("radius "+(r+radii[0]));
                for(int i=0;i<5;i++)System.out.printf(Locale.ROOT," %.2f",coverage[r][i]*20.0/runs[r]/(FROM[i+1]-FROM[i]));
                System.out.println();
            }
            for(var row:coverage)if(row[0]>0)for(int i=1;i<5;i++)
                assert row[i]*(FROM[i]-FROM[i-1])>row[i-1]*(FROM[i+1]-FROM[i]):Arrays.toString(row);
            System.out.println("PASS arena, schedule and outcomes");
        }finally{
            Files.deleteIfExists(zip);Files.deleteIfExists(packs);Files.deleteIfExists(root);
        }
    }
}
