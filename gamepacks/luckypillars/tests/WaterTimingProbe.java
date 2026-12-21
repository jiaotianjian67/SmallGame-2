package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

// Explicit callbacks test ledger bounds. Only a live world can test scheduled tick timing.
public class WaterTimingProbe {
    public static void main(String[] args){
        Set<Pos> wet=new HashSet<>();
        var ledger=new BuildLedger(30,Set.of(),new BuildLedger.World(){
            public boolean empty(Pos p){return !wet.contains(p);}
            public void place(Pos p,String b){throw new AssertionError();}
            public void erase(Pos p){throw new AssertionError();}
            public void water(Pos p,int depth){wet.add(p);}
            public void dry(Pos p){wet.remove(p);}
        },true);
        var owner=new UUID(0,1);
        var source=new Pos(1,0,1);
        assert ledger.flow(owner,source,0);
        assert ledger.water.equals(Set.of(source)) && ledger.water.equals(wet);
        for(int n=1;n<=16;n++){
            assert ledger.liquid(new Pos(1,1-n,1),new Pos(1,-n,1),8,5*n);
            assert wet.size()==n+1;
        }
        assert ledger.liquid(new Pos(1,-16,1),new Pos(2,-16,1),1,85);
        assert ledger.dismantle(owner,source,90);
        assert !ledger.liquid(source,new Pos(2,0,1),1,91);
        for(var p:List.copyOf(wet))assert ledger.liquid(p,p,-1,100);
        assert wet.isEmpty() && ledger.water.isEmpty() && ledger.cells.isEmpty();
        for(int i=0;i<128;i++)assert ledger.flow(owner,new Pos(0,i,0),101+i);
        assert !ledger.liquid(new Pos(0,1,0),new Pos(1,1,0),1,230);
        assert wet.size()==128;
        System.out.println("PASS water source, down, side, removal and 128 limit");
    }
}
