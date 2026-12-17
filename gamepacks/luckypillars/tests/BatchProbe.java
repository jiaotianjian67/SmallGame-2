package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

public final class BatchProbe {
    static Stack parse(String str){
        var p=str.split(":");
        return new Stack(p[0],Integer.parseInt(p[1]));
    }
    public static void main(String[] args) throws Exception {
        var p=FoundationProbe.PLAYER;
        var bag=new MatchStorage(Map.of("stone",new Item(64,0),"white_wool",new Item(64,0),
                "egg",new Item(16,0)),new FoundationProbe.Snapshot());
        assert bag.enter(p);
        int tick=0;
        for(String line:Files.readAllLines(Path.of("batch.txt"))){
            tick++;
            var a=line.split(" ");
            long rev=bag.revision(p);
            String status=switch(a[0]){
                case "issue" -> bag.issue(p,Long.parseLong(a[1]),
                    Arrays.stream(a[3].split(",")).map(BatchProbe::parse).toList(),Long.parseLong(a[2])).name();
                case "move" -> Boolean.toString(bag.move(p,Integer.parseInt(a[1]),Integer.parseInt(a[2]),
                    Integer.parseInt(a[3].replace("s","")),tick,a[3].endsWith("s")?rev-1:rev));
                default -> throw new AssertionError();
            };
            assert status.equals(a[4]) && bag.oldest(p)==Long.parseLong(a[5]):line;
            int index=6;
            for(int slot=0;slot<=CURSOR;slot++){
                Stack stack=bag.get(p,slot);
                if(slot==MENU||slot>=HEAD&&slot<CURSOR){assert stack==null;continue;}
                assert a[index++].equals(stack==null?"-":stack.key()+":"+stack.count()):tick+" slot "+slot;
            }
            assert index==a.length;
        }
        assert tick==52;
        var stale=bag.revision(p);
        var drop=bag.drop(p,0,++tick,stale).orElseThrow();
        assert bag.oldest(p)==37 && bag.get(p,0).equals(parse("stone:64"));
        assert !bag.quickMove(p,1,tick,stale) && !bag.swap(p,1,2,tick,stale);
        assert bag.drop(p,0,tick,stale).isEmpty() && !bag.pickup(p,drop,tick,stale);
        assert bag.drop(p,0,++tick,bag.revision(p)).isPresent();
        assert bag.oldest(p)==-1;
        assert bag.drop(p,0,++tick,bag.revision(p)).isPresent();
        assert bag.pickup(p,drop,tick,bag.revision(p));
        assert bag.get(p,0).equals(parse("egg:16")) && !bag.pickup(p,drop,tick,bag.revision(p));
        assert bag.issue(p,39,List.of(parse("stone:1"),parse("egg:17")),-1)==Result.REJECTED;
        assert bag.issue(p,38,List.of(parse("stone:1")),-1)==Result.QUEUED;
        assert bag.issue(p,37,List.of(parse("stone:1")),-1)==Result.REJECTED;
        var old=bag.revision(p);
        assert bag.leave(p)&&bag.enter(p)&&bag.oldest(p)==-1;
        assert bag.revision(p)!=old && !bag.swap(p,0,1,tick,old);
        System.out.println("PASS 52 batch snapshots, stale actions, FIFO, pickup once and reentry");
    }
}
