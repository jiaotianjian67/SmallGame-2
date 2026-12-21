package io.github.jiaotianjian67.smallgame;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.HashMap;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

// Isolate authoritative slot transactions from packet projection and world writes.
public final class GrantPlacementProbe {
    public static void main(String[] args) {
        var id=new UUID(1,2);
        var bag=new MatchStorage(Map.of("stone",new Item(64,0),"iron_helmet",new Item(1,HEAD),
            "glass",new Item(64,0)),new Backup(){
                public boolean save(UUID p){return true;}
                public boolean restore(UUID p){return true;}
            });
        assert bag.enter(id);
        var hat=new Stack("iron_helmet",1,3);
        assert bag.grant(id,hat);
        assert bag.click(id,0,false,1,bag.revision(id));
        long pending=bag.revision(id);
        boolean legacy=args.length==1 && args[0].equals("rc5");
        var grant=List.of(new Stack("stone",3));
        assert bag.issue(id,1,grant,-1)==(legacy?Result.APPLIED:Result.QUEUED);
        if(!legacy){
            assert bag.revision(id)==pending && bag.oldest(id)==1 && bag.get(id,0)==null;
            assert bag.issue(id,1,grant,-1)==Result.REJECTED;
        }
        boolean accepted=bag.click(id,HEAD,false,2,pending);
        assert accepted!=legacy;
        if(legacy){
            assert hat.equals(bag.get(id,CURSOR)) && bag.get(id,HEAD)==null;
            assert bag.click(id,HEAD,false,3,bag.revision(id));
        }
        assert bag.oldest(id)==-1 && grant.getFirst().equals(bag.get(id,0));
        assert !bag.click(id,HEAD,false,3,pending);
        assert hat.equals(bag.get(id,HEAD)) && bag.get(id,CURSOR)==null;
        assert bag.move(id,0,OFFHAND,1,4,bag.revision(id));
        for(int i=2;i<=101;i++){
            assert bag.issue(id,i,List.of(new Stack("glass",1)),-1)==Result.APPLIED;
            assert hat.equals(bag.get(id,HEAD)) && new Stack("stone",1).equals(bag.get(id,OFFHAND));
        }
        var blocks=new HashMap<Pos,String>();
        var ledger=new BuildLedger(30,Set.of(),new BuildLedger.World(){
            public boolean empty(Pos p){return !blocks.containsKey(p);}
            public boolean accepts(Pos p,String key){return key.equals("stone");}
            public void place(Pos p,String key){assert blocks.putIfAbsent(p,key)==null;}
            public void erase(Pos p){blocks.remove(p);}
        });
        var cell=new Pos(1,0,1);
        var stack=new Stack("stone",2);
        assert stack.equals(bag.get(id,0));
        assert !bag.spend(id,0,stack,()->ledger.place(id,Map.of(cell,"chest"),102,0));
        assert blocks.isEmpty() && stack.equals(bag.get(id,0));
        assert bag.spend(id,0,stack,()->ledger.place(id,Map.of(cell,"stone"),103,0));
        assert !bag.spend(id,0,bag.get(id,0),()->ledger.place(id,Map.of(cell,"stone"),104,0));
        assert new Stack("stone",1).equals(bag.get(id,0)) && blocks.size()==1;
        assert hat.equals(bag.get(id,HEAD)) && bag.leave(id);
        System.out.println("interleaved equip accepted="+accepted+"; equipped x100, offhand, rejected and duplicate spend PASS");
    }
}
