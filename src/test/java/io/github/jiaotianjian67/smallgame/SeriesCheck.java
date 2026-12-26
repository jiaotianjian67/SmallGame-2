package io.github.jiaotianjian67.smallgame;

import java.util.*;

public final class SeriesCheck {
    private static final UUID A=id(1),B=id(2),C=id(3),D=id(4);
    private static final List<String> ALL=List.of("alpha","beta","gamma","delta");
    private static UUID id(long n){return new UUID(5,n);}
    private static void invalid(Runnable r){
        try{r.run();throw new AssertionError("expected rejection");}
        catch(IllegalArgumentException expected){}
    }
    private static void immutable(Runnable r){
        try{r.run();throw new AssertionError("expected immutable data");}
        catch(UnsupportedOperationException expected){}
    }
    private static void roster(){
        invalid(()->new Series(A,4,false,ALL));
        invalid(()->new Series(A,5,false,List.of()));
        invalid(()->new Series(A,3,false,List.of("bad game")));
        var s=new Series(A,5,false,ALL);
        assert s.host().equals(A)&&s.members().size()==1&&!s.join(A);
        for(int i=2;i<=32;i++)assert s.canJoin(id(i))&&s.join(id(i));
        assert !s.canJoin(id(33))&&!s.join(id(33))&&!s.leave(id(33));
        assert s.leave(A)&&s.host().equals(B)&&!s.canJoin(A)&&!s.join(A);
        assert s.join(id(33))&&s.points(id(33))==0;
        immutable(()->s.members().clear());
        immutable(()->s.pool.clear());
        for(UUID who:List.copyOf(s.members()))assert s.leave(who);
        assert s.done()&&s.host()==null&&!s.canJoin(id(34));
    }
    private static void ballot(){
        var rng=new Random(99);
        var s=new Series(A,3,true,ALL);
        assert s.join(B)&&s.join(C);
        var choices=s.offer(ALL,1,rng);
        assert choices.size()==3&&new HashSet<>(choices).size()==3;
        immutable(()->choices.clear());
        assert s.offer(ALL,2,rng).equals(choices);
        String x=choices.get(0),y=choices.get(1),z=choices.get(2);
        assert !s.vote(D,x)&&!s.vote(A,"missing")&&s.vote(A,x)&&s.vote(B,y)&&s.vote(C,z);
        assert s.vote(A,y)&&s.votes(x)==0&&s.votes(y)==2;
        assert s.leave(C)&&s.votes(z)==0;
        assert s.offer(List.of(x,z),3,rng).equals(List.of(x,z))&&s.votes(y)==0;
        assert s.vote(B,x)&&x.equals(s.pick(rng));
        assert s.active().equals(x)&&s.pick(rng)==null&&!s.vote(A,x);
        assert !s.canJoin(D)&&!s.join(D)&&s.offer(ALL,4,rng).isEmpty();
        s.abort();
        assert s.completed()==0&&s.active()==null&&s.choices().isEmpty();
        assert !s.settle(id(100),Map.of());
        assert s.offer(List.of(x),5,rng).equals(List.of(x))&&s.pick(rng).equals(x);
        assert s.leave(B)&&s.settle(id(101),Map.of(A,75,B,100));
        assert s.history().getFirst().points().get(B)==0&&s.standings().equals(List.of(A));
        assert s.join(D)&&s.points(D)==0&&!s.join(B);
        assert !s.offer(ALL,6,rng).contains(x);
    }
    private static void ties(){
        var rng=new Random(123);
        var seen=new HashSet<String>();
        var none=new HashSet<String>();
        for(int i=0;i<200;i++){
            var s=new Series(A,3,true,ALL);
            assert s.join(B);
            s.offer(ALL.subList(0,3),0,rng);
            assert s.vote(A,"alpha")&&s.vote(B,"beta");
            seen.add(s.pick(rng));
            s.abort();
            s.offer(ALL.subList(0,3),0,rng);
            none.add(s.pick(rng));
        }
        assert seen.equals(Set.of("alpha","beta"))&&none.equals(Set.copyOf(ALL.subList(0,3)));
    }
    private static void waitLimit(){
        var s=new Series(A,3,true,ALL);
        var rng=new Random(4);
        assert s.offer(List.of("not_in_pool"),30,rng).isEmpty();
        assert s.pick(rng)==null;
        assert s.offer(List.of(),1229,rng).isEmpty()&&!s.done();
        assert !s.offer(List.of("beta"),1230,rng).isEmpty();
        assert s.pick(rng).equals("beta")&&s.settle(id(100),Map.of(A,80));
        assert s.offer(List.of(),8000,rng).isEmpty()&&!s.done();
        assert s.offer(List.of(),9199,rng).isEmpty()&&!s.done();
        assert s.offer(List.of(),9200,rng).isEmpty()&&s.done();
        assert s.points(A)==80&&s.completed()==1&&!s.join(C);
        assert s.offer(ALL,9300,rng).isEmpty()&&s.pick(rng)==null;
    }
    private static void score(){
        assert Series.outcome(true,false)==100&&Series.outcome(false,true)==50&&Series.outcome(false,false)==0;
        assert Series.rankPoints(1,1)==100&&Series.rankPoints(2,4)==67&&Series.rankPoints(3,4)==33;
        invalid(()->Series.rankPoints(0,3));
        invalid(()->Series.rankPoints(4,3));
        for(int n=2;n<=32;n++){
            assert Series.rankPoints(1,n)==100&&Series.rankPoints(n,n)==0;
            for(int i=1;i<n;i++)assert Series.rankPoints(i,n)>Series.rankPoints(i+1,n);
        }
        var rng=new Random(42);
        var s=new Series(A,3,false,List.of("alpha"));
        assert s.join(B)&&s.join(C);
        var values=new HashMap<>(Map.of(A,100,B,100));
        for(int i=0;i<3;i++){
            assert s.offer(ALL,i,rng).equals(List.of("alpha"))&&!s.vote(A,"alpha");
            assert s.pick(rng).equals("alpha");
            if(i>0)assert !s.settle(id(100),Map.of());
            assert !s.settle(id(100+i),Map.of(A,101))&&!s.settle(id(100+i),Map.of(D,70));
            assert !s.settle(id(100+i),Map.of(C,-1))&&s.completed()==i;
            assert s.settle(id(100+i),values)&&!s.settle(id(100+i),values);
            assert s.points(A)==100*(i+1)&&s.points(C)==0;
        }
        values.clear();
        assert s.done()&&s.completed()==3&&s.standings().equals(List.of(A,B,C));
        assert s.rank(A)==1&&s.rank(B)==1&&s.rank(C)==3;
        assert s.history().getFirst().points().get(A)==100;
        immutable(()->s.history().clear());
        immutable(()->s.history().getFirst().points().clear());
        assert s.offer(ALL,4,rng).isEmpty()&&s.pick(rng)==null&&!s.join(D);
    }
    private static void cycles(){
        for(boolean vote:List.of(false,true))for(int count=1;count<=4;count++){
            var rng=new Random(2026);
            var pool=ALL.subList(0,count);
            var s=new Series(A,10,vote,pool);
            for(int i=2;i<=32;i++)assert s.join(id(i));
            var played=new HashSet<String>();
            for(int i=0;i<10;i++){
                if(played.size()==count)played.clear();
                var choices=s.offer(ALL,i,rng);
                assert pool.containsAll(choices)&&Collections.disjoint(played,choices);
                assert choices.size()==Math.min(vote?3:1,count-played.size());
                var selected=s.pick(rng);
                assert played.add(selected)&&choices.contains(selected);
                var points=new HashMap<UUID,Integer>();
                for(int j=1;j<=32;j++)points.put(id(j),Series.rankPoints(j,32));
                assert s.settle(id(100+i),points);
            }
            assert s.done()&&s.history().size()==10&&s.points(A)==1000;
            for(var who:s.members()){
                assert s.history().stream().mapToInt(r->r.points().get(who)).sum()==s.points(who);
                assert s.rank(who)==who.getLeastSignificantBits();
            }
        }
    }
    private static void roomBoundary()throws Exception{
        var data=new com.google.gson.JsonObject();
        for(var key:List.of("manifest","arena","rules","views"))
            data.add(key,Schema.parse(java.nio.file.Files.readString(java.nio.file.Path.of("gamepacks/colorparty/src/"+key+".json"))));
        var pack=Schema.validate(data,"series");
        Room room=new Room(pack,1);
        for(int i=1;i<=32;i++)room.add(id(i),"P"+i,pack);
        room.series=true;
        for(boolean enhanced:List.of(true,false)){
            var buttons=new ArrayList<Api.Button>();
            Pages.preparation(room,A,new ArrayList<>(),buttons,enhanced);
            assert buttons.stream().noneMatch(b->Set.of("ready","unready","mode","limits","pvp","species","host","eventmenu").contains(b.action().split(" ")[0]));
            assert buttons.stream().anyMatch(b->b.action().equals("leave"));
        }
        for(int i=3;i<=32;i++)room.remove(id(i),1);
        assert !room.permits(C,1,false)&&!room.accepts(new Room(pack,2),1,true);
        for(UUID id:room.members.keySet())room.ready(id,true,5);
        room.begin(200);
        room.game.eliminate(B,201,"fall");
        assert room.game.participants()==2;
        assert SeriesHost.points(room,B,MatchReport.Result.LOSS)==0;
        assert SeriesHost.points(room,A,MatchReport.Result.WIN)==100;
        assert room.retainSeriesSeat(B)&&!room.retainSeriesSeat(A)&&!room.retainSeriesSeat(C);
        room.returnAt=500;
        assert room.retainSeriesSeat(A);
        room.series=false;
        assert !room.retainSeriesSeat(B);
    }
    public static void main(String[] args)throws Exception{
        roomBoundary();
        if(!SeriesCheck.class.desiredAssertionStatus())throw new AssertionError("-ea required");
        roster();ballot();ties();waitLimit();score();cycles();
        System.out.println("SeriesCheck PASS 32 seats, 3/5/10 rounds, ballots, pool cycles, retries, timeout, score replay");
    }
}
