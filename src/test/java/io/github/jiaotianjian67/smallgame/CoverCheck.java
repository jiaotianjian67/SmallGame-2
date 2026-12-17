package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class CoverCheck {
    private static Cover create(Board board,int min,int max,long seed){
        var config=new JsonObject();
        config.addProperty("min",min);
        config.addProperty("max",max);
        config.addProperty("cooldownTicks",8);
        return new Cover(board,config,seed);
    }

    public static void main(String[] args){
        var cells=new HashMap<Pos,String>();
        for(int z=-17;z<=17;z++)for(int x=-17;x<=17;x++)
            if(ArenaGeometry.tile(x,z,17))cells.put(new Pos(x,0,z),"minecraft:snow");
        var board=new Board(35,1,4,cells,"minecraft:snow_block",17,3);
        assert cells.size()==901;
        Pos center=new Pos(0,0,0);
        for(int start:new int[]{1,2,8}){
            checkSegmented(board,center,start);
            var cover=create(board,start,start,7);
            var other=create(board,start,start,7);
            assert cover.cooldownTicks()==8;
            assert !cover.segmented() && cover.holdTicks()==0 && cover.targetY(center)==0;
            try {
                cover.harvest(center,n->{throw new IllegalStateException("injected");});
                throw new AssertionError("missing failure");
            }catch(IllegalStateException expected){assert expected.getMessage().equals("injected");}
            assert cover.layers(center)==start;
            var writes=new ArrayList<Integer>();
            for(int i=start;i>0;i--){
                assert cover.harvest(center,writes::add);
                assert cover.layers(center)==i-1;
                assert writes.getLast()==i-1;
            }
            assert !cover.harvest(center,writes::add);
            assert !cover.harvest(new Pos(0,-1,0),writes::add);
            assert !cover.harvest(new Pos(17,0,17),writes::add);
            assert writes.size()==start;
            assert other.layers(center)==start;
        }
        for(int seed=0;seed<32;seed++){
            var cover=create(board,1,8,seed);
            var replay=create(board,1,8,seed);
            Set<Integer> heights=new HashSet<>();
            for(Pos p:cells.keySet()){
                int h=cover.layers(p);
                assert h>=1 && h<=8 && h==replay.layers(p);
                heights.add(h);
                for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                    int adjacent=cover.layers(new Pos(p.x()+x,0,p.z()+z));
                    assert adjacent==0 || Math.abs(h-adjacent)<=2;
                }
            }
            assert heights.size()==8;
        }
        System.out.println("CoverCheck PASS 901 cells, 32 seeds, adjacency, 1/2/8 and 9/10/16 digs, exhaustion, failed writes, isolation");
    }

    private static void checkSegmented(Board board,Pos cell,int start){
        var config=new JsonObject();
        config.addProperty("min",start);
        config.addProperty("max",start);
        config.addProperty("lowerLayers",8);
        config.addProperty("holdTicks",8);
        var cover=new Cover(board,config,7);
        assert cover.segmented() && cover.holdTicks()==8 && cover.cooldownTicks()==0;
        Pos adjacent=new Pos(1,0,0);
        for(int i=0;i<start+8;i++)assert cover.harvest(adjacent,n->{});
        var writes=new ArrayList<Integer>();
        for(int n=start+8;n>0;n--){
            assert cover.layers(cell)==n && cover.layers(adjacent)==0;
            assert cover.targetY(cell)==(n>8?0:-1);
            assert cover.upper(n)==Math.max(0,n-8);
            assert cover.lower(n)==(n>8?0:n);
            assert !cover.harvest(new Pos(0,-1,0),writes::add);
            try {
                cover.harvest(cell,next->{throw new IllegalStateException("conflict");});
                throw new AssertionError("accepted failed write");
            }catch(IllegalStateException expected){assert expected.getMessage().equals("conflict");}
            assert cover.layers(cell)==n;
            assert cover.harvest(cell,writes::add) && writes.getLast()==n-1;
        }
        assert !cover.harvest(cell,writes::add) && writes.size()==start+8;
        config.addProperty("layersPerHarvest",2);
        config.addProperty("holdTicks",1);
        var batch=new Cover(board,config,7);
        var belt=new Loadout.Belt(new Loadout(1,2,8,8,2));
        int count=0;
        while(batch.layers(cell)>0){
            int before=batch.layers(cell);
            try{
                batch.harvest(cell,next->{throw new IllegalStateException("rollback");});
                throw new AssertionError();
            }catch(IllegalStateException expected){assert batch.layers(cell)==before;}
            assert batch.harvest(cell,writes::add);
            int n=batch.layers(cell);
            assert n==Math.max(0,before-2)&&n==writes.getLast();
            if(before==9)assert batch.targetY(cell)==-1&&batch.lower(n)==7;
            for(int i=n;i<before;i++)belt.harvest();
            count++;
        }
        assert count==(start+9)/2&&belt.total()==8+2*(start+8);
        config.addProperty("baseLayers",8);
        var deep=new Cover(board,config,7);
        assert deep.layers(cell)==start+16;
        while(deep.layers(cell)>8)assert deep.harvest(cell,writes::add);
        for(int left=8;left>0;left-=2){
            assert deep.layers(cell)==left&&deep.targetY(cell)==-2;
            assert deep.upper(left)==0&&deep.lower(left)==0&&deep.base(left)==left;
            assert deep.harvest(cell,writes::add);
        }
        assert deep.layers(cell)==0&&!deep.harvest(cell,writes::add);
        assert batch.layers(adjacent)==start+8&&!batch.harvest(cell,writes::add);
    }
}
