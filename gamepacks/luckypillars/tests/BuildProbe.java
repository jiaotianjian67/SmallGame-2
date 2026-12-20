package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;

// In-memory blocks only. Reach, aiming and packet handling require a real player.
final class BuildProbe implements BuildLedger.World {
    final Map<Pos,String> blocks;
    BuildProbe(Api.Board board){blocks=new HashMap<>(board.cells());}
    public boolean empty(Pos p){return !blocks.containsKey(p);}
    public void place(Pos p,String block){assert blocks.putIfAbsent(p,block)==null;}
    public void erase(Pos p){assert blocks.remove(p)!=null;}

    static int check(Game game,List<UUID> seats){
        var board=game.board();
        var plan=game.supply;
        assert plan.building;
        var world=new BuildProbe(board);
        var ledger=new BuildLedger(board.islandBoundary(),board.cells().keySet(),world);
        var bags=new MatchStorage(plan.allowed,new FoundationProbe.Snapshot());
        var ids=new ArrayList<>(seats);
        for(int i=0;i<ids.size();i++){
            var id=ids.get(i);
            var start=board.starts().get(i);
            var initial=plan.initial(i);
            assert initial.size()==1;
            var stack=initial.getFirst();
            assert stack.count()==16;
            assert board.cells().get(start).equals("minecraft:"+stack.key().replace("_concrete","_wool"));
            assert bags.enter(id);
            assert bags.issue(id,0,initial,-1)==MatchStorage.Result.APPLIED;
            int dx=Math.abs(start.x())>=Math.abs(start.z())?-Integer.signum(start.x()):0;
            int dz=dx==0?-Integer.signum(start.z()):0;
            var first=new Pos(start.x()+dx*2,0,start.z()+dz*2);
            var second=new Pos(start.x()+dx*3,0,start.z()+dz*3);
            assert !ledger.legal(start) && !ledger.legal(new Pos(0,0,0));
            assert !bags.spend(id,0,stack,()->ledger.place(id,Map.of(start,stack.key()),0,0));
            assert bags.get(id,0).equals(stack);
            assert bags.spend(id,0,stack,()->ledger.place(id,Map.of(first,stack.key()),0,0)):first;
            var remaining=bags.get(id,0);
            assert remaining.count()==15;
            assert !bags.spend(id,0,remaining,()->ledger.place(id,Map.of(second,stack.key()),0,0));
            assert !bags.spend(id,0,stack,()->ledger.place(id,Map.of(second,stack.key()),1,0));
            assert bags.get(id,0).equals(remaining);
            assert ledger.cells.get(first).owner().equals(id);
        }
        assert ledger.cells.size()==ids.size();
        assert !ledger.dismantle(ids.getFirst(),board.starts().getFirst(),1);
        for(var entry:Map.copyOf(ledger.cells).entrySet()){
            var other=ids.get((ids.indexOf(entry.getValue().owner())+1)%ids.size());
            assert ledger.dismantle(other,entry.getKey(),10);
            assert bags.get(other,0).count()==15;
        }
        assert world.blocks.equals(board.cells()) && ledger.cells.isEmpty();
        int radius=board.islandBoundary()-4;
        assert ledger.legal(new Pos(radius,16,0)) && !ledger.legal(new Pos(radius+1,16,0));
        assert ledger.legal(new Pos(0,-8,0)) && !ledger.legal(new Pos(0,-9,0));
        assert !ledger.legal(new Pos(0,17,0));
        for(var e:plan.entries)if(e.category().equals("build")||e.category().equals("utility"))
            assert SupplyRuntime.solid(e.key()):e.key();
        if(plan.allowed.containsKey("water_bucket")){
            assert !ledger.flow(ids.getFirst(),new Pos(0,0,0),11);
            assert ledger.flow(ids.getFirst(),new Pos(0,4,0),11);
            if(Boolean.getBoolean("scheduledWater")){
                var source=new Pos(0,4,0);
                assert ledger.water.equals(Set.of(source));
                ledger.advance(111,-24);
                assert ledger.water.equals(Set.of(source));
                assert ledger.dismantle(ids.getFirst(),source,112);
                assert ledger.water.isEmpty() && ledger.cells.isEmpty() && world.blocks.equals(board.cells());
                return ids.size();
            }
            assert ledger.water.size()==4 && world.blocks.equals(board.cells());
            ledger.advance(110,-24);
            assert ledger.water.size()==4;
            ledger.advance(111,-24);
            assert ledger.water.isEmpty() && ledger.cells.isEmpty();
            if(ids.size()==16){
                for(int i=0;i<8;i++)assert ledger.flow(ids.get(i),new Pos(i,16,0),112);
                assert ledger.water.size()==128;
                assert !ledger.flow(ids.get(8),new Pos(8,16,0),113);
                assert !ledger.legal(new Pos(1,15,0));
                assert world.blocks.equals(board.cells());
                ledger.advance(212,-24);
                assert ledger.water.isEmpty() && ledger.cells.isEmpty() && world.blocks.equals(board.cells());
                assert ledger.legal(new Pos(1,15,0));
            }
        }
        return ids.size();
    }
}
