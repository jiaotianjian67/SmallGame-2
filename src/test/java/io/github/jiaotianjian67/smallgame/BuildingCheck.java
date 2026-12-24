package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

public final class BuildingCheck {
    static BuildLedger.World bWorld(){
        return new BuildLedger.World(){
            public boolean empty(Pos p){return true;}
            public void place(Pos p,String name){throw new AssertionError();}
            public void erase(Pos p){throw new AssertionError();}
        };
    }
    public static void main(String[] args){
        var block=new Pos(0,2,0);
        var original=new BuildLedger.Cell(UUID.randomUUID(),0);
        var tool=new MatchStorage.Stack("stone_pickaxe",1);
        var dig=SupplyRuntime.Dig.start(null,block,1,0,tool,original);
        assert SupplyRuntime.Dig.start(dig,block,7,0,tool,original)==dig;
        assert SupplyRuntime.Dig.start(dig,block,7,1,tool,original).since()==7;
        assert SupplyRuntime.Dig.start(dig,block,7,0,null,original).since()==7;
        assert SupplyRuntime.Dig.start(dig,block,7,0,tool,new BuildLedger.Cell(original.owner(),0)).since()==7;
        assert SupplyRuntime.Dig.start(dig,new Pos(1,2,0),7,0,tool,original).since()==7;
        assert SupplyRuntime.Dig.start(dig,block,7,8,tool,original)==null;
        assert SupplyRuntime.Dig.start(dig,block,7,0,tool,null)==null;
        var columns=new BuildLedger(30,Set.of(new Pos(0,-25,0),new Pos(9,0,0)),bWorld(),true);
        assert columns.legal(new Pos(30,159,0))&&!columns.legal(new Pos(30,159,1));
        assert !columns.legal(new Pos(0,160,0))&&!columns.legal(new Pos(9,0,0));
        columns.advance(100,4); // advancing must never erase fixed glass or bedrock
        var cells=new HashSet<Pos>();
        var fixed=new HashSet<Pos>();
        for(int i=0;i<300;i++)fixed.add(new Pos(i%20-10,-6,i/20-7));
        cells.addAll(fixed);
        var b=new BuildLedger(31,fixed,new BuildLedger.World(){
            public boolean empty(Pos p){return !cells.contains(p);}
            public void place(Pos p,String block){assert cells.add(p);}
            public void erase(Pos p){assert cells.remove(p);}
        });
        var water=new BuildLedger(31,Set.of(),bWorld());
        var source=new Pos(1,16,1);
        var owner=UUID.randomUUID();
        assert water.flow(owner,source,1)&&water.water.equals(Set.of(source));
        assert !water.flow(owner,source,2);
        water.advance(101,-24);assert water.water.size()==1;
        var down=new Pos(1,15,1);var side=new Pos(2,15,1);
        assert water.liquid(source,down,8,106)&&water.liquid(down,side,1,111);
        assert !water.liquid(side,new Pos(30,15,1),1,111);
        assert water.dismantle(owner,source,112)&&!water.liquid(source,down,8,113);
        assert water.liquid(down,down,-1,117)&&water.liquid(side,side,-1,122);
        assert water.water.isEmpty()&&water.cells.isEmpty();
        var a=UUID.randomUUID();var c=UUID.randomUUID();
        var p=new Pos(0,0,0);
        assert !b.legal(new Pos(28,0,0))&&!b.legal(new Pos(0,-9,0))&&!b.legal(new Pos(0,17,0));
        assert b.place(a,Map.of(p,"stone"),0,0);
        assert !b.place(c,Map.of(p,"stone"),0,0)&&!b.dismantle(a,p,0);
        assert b.dismantle(c,p,1)&&b.place(a,Map.of(p,"stone"),2,100);
        b.advance(3,-5);assert cells.size()==173;
        b.advance(3,-5);assert cells.size()==173;
        b.advance(4,-5);assert cells.size()==45;
        b.advance(5,0);assert cells.size()==1&&!b.legal(new Pos(0,-1,0));
        b.advance(102,0);assert cells.isEmpty();
        for(int i=0;i<512;i++)assert b.place(a,Map.of(new Pos(i%24-12,1,i/24-12),"stone"),103+i,0);
        assert !b.place(a,Map.of(p,"stone"),700,0)&&b.place(c,Map.of(p,"stone"),700,0);
        System.out.println("BUILDING PASS ownership 512 / 128, shared removal, expiry");
    }
}
