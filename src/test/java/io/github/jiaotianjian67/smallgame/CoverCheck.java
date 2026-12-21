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

    private static void terrain(){
        var spec=com.google.gson.JsonParser.parseString("""
            {"baseLayers":8,"lowerLayers":8,"min":1,"max":8,"holdTicks":1,"layersPerHarvest":2,
             "terrain":{"hills":[2,4],"spires":[3,6]}}
            """).getAsJsonObject();
        for(int r:new int[]{36,39,42,45,48,51}){
            var cells=new LinkedHashMap<Pos,String>();
            for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)if(ArenaGeometry.tile(x,z,r))
                cells.put(new Pos(x,0,z),"minecraft:snow");
            var b=new Board(2*r+1,1,4,cells,"minecraft:snow_block",r,3);
            var hashes=new HashSet<Integer>();
            for(long seed=0;seed<8;seed++){
                var c=new Cover(b,spec,seed);
                var replay=new Cover(b,spec,seed);
                int hash=0;
                Pos peak=null,ice=null;
                for(var p:cells.keySet()){
                    assert replay.layers(p)==c.layers(p)&&replay.ice(p)==c.ice(p);
                    hash=31*hash+c.layers(p)+100*c.ice(p);
                    if(c.ice(p)>0){ice=p;assert c.ice(p)>=3&&c.ice(p)<=6;}
                    else if(peak==null||c.layers(p)>c.layers(peak))peak=p;
                }
                var pool=new FieldPickups(new FieldPickups.Spec(100,300,2,5,List.of("guard")),b,16,seed);
                pool.advance(c,99);
                assert pool.drops.isEmpty();
                pool.advance(c,100);
                assert pool.drops.size()==5;
                var id=new UUID(0,1);
                for(var point:List.copyOf(pool.drops.keySet())){
                    var f=new Foot(point.x()+.5,pool.drops.get(point).floor(),point.z()+.5,true);
                    if(!pool.item(id).isEmpty()){
                        assert !pool.take(id,f)&&pool.drops.size()==4;
                        break;
                    }
                    assert pool.take(id,f)&&!pool.take(new UUID(0,2),f);
                }
                assert pool.item(id).equals("guard");
                pool.use(id,100);
                assert pool.scale(id,159)==.2&&pool.scale(id,160)==1;
                var hole=pool.drops.keySet().iterator().next();
                var other=new Cover(b,spec,seed);
                while(other.layers(hole)>0)assert other.harvest(hole,n->{});
                pool.advance(other,399);
                assert !pool.drops.containsKey(hole)&&pool.drops.size()==3;
                pool.advance(other,400);
                assert pool.drops.size()==5;
                pool.clear();
                assert pool.drops.isEmpty()&&pool.scale(id,159)==1;
                assert hashes.add(hash)&&c.height(peak)>=2&&c.height(peak)<=4&&ice!=null;
                for(int n=1;n<=16;n++)for(int i=0;i<n;i++)assert c.height(ArenaGeometry.spawn(b,i,n))==0;
                for(int i=1;i<40;i++)assert c.stood(Set.of(ice)).isEmpty();
                assert c.stood(Set.of(ice)).equals(List.of(ice));
                assert !c.harvest(ice,n->{throw new AssertionError();});
                c.broken(ice);
                assert c.height(ice)==0&&c.layers(ice)==24;
                while(c.layers(peak)>0){
                    int old=c.layers(peak),y=c.targetY(peak);
                    assert c.harvest(peak,n->{});
                    assert c.layers(peak)<old&&c.layers(peak)>=old-2&&c.targetY(peak)>=y-1;
                }
            }
        }
    }

    public static void main(String[] args){
        CoverPlanCheck.run();
        terrain();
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
