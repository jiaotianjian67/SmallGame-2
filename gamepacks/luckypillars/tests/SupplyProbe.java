package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;

public final class SupplyProbe {
    public static void main(String[] args) throws Exception {
        var catalogs=new HashMap<String,Map<String,Item>>();
        for(String line:Files.readAllLines(Path.of("items.txt"))){
            var a=line.split(" ");
            catalogs.computeIfAbsent(a[0],k->new HashMap<>())
                    .put(a[1],new Item(Integer.parseInt(a[2]),Integer.parseInt(a[3])));
        }
        var rooms=new HashMap<String,MatchStorage>();
        catalogs.forEach((mode,items)->rooms.put(mode,new MatchStorage(items,new FoundationProbe.Snapshot())));
        int grants=0, notices=0;
        for(String line:Files.readAllLines(Path.of("supply.txt"))){
            var a=line.split(" ");
            var bag=rooms.get(a[0]);
            var player=new UUID(0,Long.parseLong(a[1])+1);
            int id=Integer.parseInt(a[2]);
            if(id==0)assert bag.enter(player);
            var batch=List.of(new Stack(a[3],Integer.parseInt(a[4])));
            var result=bag.issue(player,id,batch,-1);
            long notice=Long.parseLong(a[5]);
            if(notice!=-1){
                assert result==Result.NOTICE_REQUIRED && bag.oldest(player)==notice;
                result=bag.issue(player,id,batch,notice);
                notices++;
            }
            assert result.name().equals(a[6]) && bag.oldest(player)==Long.parseLong(a[7]);
            assert bag.issue(player,id,batch,-1)==Result.REJECTED;
            var actual=new StringJoiner(",");
            for(int s=0;s<=CURSOR;s++){
                var item=bag.get(player,s);
                if(item==null)continue;
                assert s<OFFHAND && s!=MENU;
                actual.add(item.key()+":"+item.count());
            }
            assert actual.toString().equals(a[8]):a[0]+" seat "+a[1]+" event "+id;
            grants++;
        }
        assert grants==5440 && notices>0 && rooms.size()==4;
        // Same synthetic UUID across independent rooms, disjoint item identities.
        var p=new UUID(0,1);
        var source=rooms.get("classic");
        var drop=source.drop(p,0,5500,source.revision(p)).orElseThrow();
        var target=rooms.get("sync");
        assert target.leave(p) && target.enter(p);
        assert !target.pickup(p,drop,5500,target.revision(p));
        assert target.get(p,0)==null;
        var receiver=new UUID(0,17);
        assert source.enter(receiver) && source.pickup(receiver,drop,5500,source.revision(receiver));
        assert source.get(receiver,0)!=null && source.leave(receiver);
        for(var room:rooms.values())for(int i=1;i<=16;i++){
            var id=new UUID(0,i);
            assert room.leave(id);
            assert room.issue(id,1000,List.of(new Stack("stone",1)),-1)==Result.REJECTED;
        }
        System.out.println("PASS 4 storage rooms, "+grants+" awards, "+notices+" notices, replay and leave");
    }
}
