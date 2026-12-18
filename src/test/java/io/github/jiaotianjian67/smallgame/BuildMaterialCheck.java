package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import static io.github.jiaotianjian67.smallgame.Api.Pos;

public class BuildMaterialCheck {
    public static void main(String[] args){
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var empty=EmptyBlockGetter.INSTANCE;var at=BlockPos.ZERO;
        var keys=new TreeSet<>(SupplyPlan.ordinary);
        for(var color:net.minecraft.world.item.DyeColor.values()){
            keys.add(color.getName()+"_wool");keys.add(color.getName()+"_concrete");
        }
        int cases=0;
        for(var name:keys)if(SupplyRuntime.solid(name)&&!name.equals("ladder")){
            var state=Arenas.material(name,empty,at);
            assert state!=null&&!state.hasBlockEntity()&&!state.isAir():name;
            if(name.equals("ice"))assert state.is(Blocks.PACKED_ICE);
            cases++;
        }
        assert !Blocks.HONEY_BLOCK.defaultBlockState().isCollisionShapeFullBlock(empty,at);
        assert Arenas.material("honey_block",empty,at).is(Blocks.HONEY_BLOCK);
        for(String bad:List.of("air","chest","water_bucket","command_block","ladder","ladder:UP","ladder:WEST"))
            assert Arenas.material(bad,empty,at)==null;
        var placed=new HashMap<Pos,String>();
        var ledger=new BuildLedger(20,Set.of(),new BuildLedger.World(){
            public boolean empty(Pos p){return true;}
            public boolean accepts(Pos p,String name){return Arenas.material(name,empty,at)!=null;}
            public void place(Pos p,String name){placed.put(p,name);}
            public void erase(Pos p){placed.remove(p);}
        });
        var bag=new MatchStorage(Map.of("honey_block",new MatchStorage.Item(64,0)),new MatchStorage.Backup(){
            public boolean save(UUID id){return true;}public boolean restore(UUID id){return true;}
        });
        var id=UUID.randomUUID();var stack=new MatchStorage.Stack("honey_block",2);
        assert bag.enter(id)&&bag.grant(id,stack);
        var pos=new Pos(0,1,0);
        var batch=new LinkedHashMap<Pos,String>();batch.put(pos,"honey_block");batch.put(new Pos(1,1,0),"chest");
        assert !bag.spend(id,0,stack,()->ledger.place(id,batch,1,0));
        assert placed.isEmpty()&&ledger.cells.isEmpty()&&stack.equals(bag.get(id,0));
        assert bag.spend(id,0,stack,()->ledger.place(id,Map.of(pos,"honey_block"),1,0));
        assert placed.size()==1&&bag.get(id,0).count()==1;
        assert ledger.dismantle(id,pos,2)&&placed.isEmpty();
        System.out.println("BuildMaterialCheck PASS "+cases+" materials");
    }
}