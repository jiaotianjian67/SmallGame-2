package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.*;

public final class SearchProbe {
    static final List<Shape> pool=new ArrayList<>();
    static int seat(SearchRound r,boolean hunter,int skip){
        for(int i=0;i<r.seats.length;i++)
            if(r.seats[i].initialSeeker==hunter && skip--==0)return i;
        throw new AssertionError();
    }
    static void run(int n,boolean infection,int seed){
        var r=new SearchRound(n,infection,seed,pool);
        int s=seat(r,true,0),h=seat(r,false,0);
        assert Arrays.stream(r.seats).filter(p->p.initialSeeker).count()==(n<=5?1:n<=10?2:3);
        int other=n>2?seat(r,false,1):-1;
        boolean capture=seed%2==0;
        for(int t=1;t<=5500;t++){
            r.begin(t);
            if(t==699){
                assert r.view(s,h)==null && r.inspect(s,h,false,1,true)==Hit.REJECT;
                if(other>=0)assert r.view(h,other).marked();
            }
            if(t==700){
                assert !r.view(s,h).marked();
                assert r.inspect(s,h,false,3.001,true)==Hit.REJECT;
                assert r.inspect(s,h,false,2,false)==Hit.REJECT;
                if(n>2){
                    assert r.inspect(s,h,false,3,true)==Hit.FOUND;
                    if(n>5){
                        int second=seat(r,true,1);
                        assert r.inspect(second,h,false,2,true)==Hit.REJECT && r.seats[second].energy==5;
                    }
                    assert r.seats[h].role==(infection?Role.WAIT:Role.WATCH);
                    assert r.view(h,other)==null||!r.view(h,other).marked();
                }
            }
            if(n>2&&t==859)assert !r.seeking(h);
            if(n>2&&t==860)assert r.seeking(h)==infection&&!r.view(h,other).marked();
            if(capture && t>=5350 && t%10==0){
                int remaining=0,target=-1;
                for(int i=0;i<n;i++)if(r.hiding(i)){remaining++;target=i;}
                if(remaining==(5500-t)/10+1)assert r.inspect(s,target,false,3,true)==Hit.FOUND;
            }
            r.settle();
            if(t<5500)assert r.finish<0;
        }
        assert r.finish==5500 && r.seekersWon==capture && r.won(s)==capture && r.won(h)!=capture;
        assert r.view(s,h)==null;
    }
    static void tools(){
        var r=new SearchRound(6,true,37,pool);
        int h=seat(r,false,0),b=seat(r,false,1),s=seat(r,true,0);
        Cell pos=new Cell(-2,1,3),fake=new Cell(-1,1,3);
        int bells=0,warnings=0;
        for(int t=1;t<=5500;t++){
            r.begin(t);
            if(t<=pool.size()){
                var next=pool.get(t-1);
                boolean changed=!r.seats[h].shape.equals(next);
                assert r.copy(h,next)==changed && r.seats[h].shape.equals(next) && !r.seats[h].copied;
            }
            if(t==40){
                r.pose(h,true,false,pos,true);
                r.pose(b,true,false,pos,true);
                assert r.view(s,h)==null&&pos.equals(r.view(b,h).fixed())&&r.seats[b].fixed==null;
            }
            if(t==41){r.pose(h,false,false,pos,true);assert r.seats[h].fixed!=null;}
            if(t==42){r.pose(h,true,false,pos,true);assert r.seats[h].fixed==null;}
            if(t==700){
                assert r.copy(h,pool.get(0))&&!r.copy(h,pool.get(1));
                assert r.decoy(h,fake,true)&&!r.decoy(h,pos,true);
                assert r.boost(h)&&!r.boost(h)&&r.seats[h].boostUntil==780;
                assert r.inspect(s,h,true,2,true)==Hit.DECOY && r.seats[h].echo==null;
                assert r.decoy(b,fake,true);
                assert r.probe(s,false,64)==0;
            }
            if(t>700&&t<=740&&t%10==0)assert r.inspect(s,-1,false,1,true)==Hit.MISS;
            if(t==759)assert r.seats[s].energy==0&&r.inspect(s,b,false,2,true)==Hit.REJECT;
            if(t==760)assert r.seats[s].energy==1;
            if(t==939)assert r.seats[b].echo!=null;
            if(t==940)assert r.seats[b].echo==null;
            if(t==1099)assert r.probe(s,false,256)==-1;
            if(t==1100)assert r.probe(s,false,256)==1;
            if(t==1500)assert r.probe(s,false,257)==2;
            if(t==1900)assert r.ring(h)&&!r.ring(h);
            if(r.scheduled(h,false))bells++;
            if(r.scheduled(h,true))warnings++;
            if(t==4899)assert r.probe(s,true,64)==-1;
            if(t==4900)assert r.probe(s,true,64)==1&&r.probe(s,true,64)==-1;
            r.settle();
        }
        assert bells==3 && warnings==3 && r.stats(h).bells()==1;
        var same=new SearchRound(2,false,1,pool);
        int id=seat(same,false,0);
        for(int t=1;t<=700;t++){
            same.begin(t);
            if(t==700){
                assert !same.copy(id,same.seats[id].shape) && !same.seats[id].copied;
            }
            same.settle();
        }
    }
    public static void main(String[] args)throws Exception{
        if(!SearchProbe.class.desiredAssertionStatus())throw new AssertionError();
        for(String block:Files.readAllLines(Path.of("pool.txt"))){
            var faces=switch(block){
                case "spruce_log" -> List.of("x","y","z");
                case "chest","barrel","furnace" -> List.of("north","east","south","west");
                default -> List.of("");
            };
            for(String face:faces)pool.add(new Shape(block,face));
        }
        assert pool.size()==23;
        for(int n=2;n<=16;n++)for(int seed=0;seed<8;seed++)for(boolean mode:List.of(false,true))run(n,mode,seed);
        tools();
        int rotations=0;
        for(Shape initial:pool)for(Shape rotated:pool){
            if(!initial.block().equals(rotated.block())||initial.equals(rotated))continue;
            var round=new SearchRound(2,false,1,pool);
            int id=seat(round,false,0);
            for(int t=1;t<=703;t++){
                round.begin(t);
                if(t==699&&!initial.equals(round.seats[id].shape))assert round.copy(id,initial);
                if(t==700)assert !round.copy(id,new Shape(initial.block(),initial.facing()))&&!round.seats[id].copied;
                if(t==701)assert round.copy(id,rotated)&&round.seats[id].copied;
                if(t==702)assert !round.copy(id,initial);
                if(t==703)assert !round.copy(id,pool.getFirst())&&rotated.equals(round.seats[id].shape);
                round.settle();
            }
            rotations++;
        }
        assert rotations==42;
        System.out.println("PASS 42 orientation changes, same-state rejects and second-use rejects");
        System.out.println("PASS 240 rounds + tools, 23 states");
    }
}
