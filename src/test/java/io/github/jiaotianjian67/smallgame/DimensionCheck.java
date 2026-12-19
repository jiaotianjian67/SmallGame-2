package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.util.Arrays;

public final class DimensionCheck {
    static byte[] resource(String id)throws IOException{
        try(var in=DimensionCheck.class.getResourceAsStream("/data/smallgame/dimension/"+id+".json")){
            assert in!=null:id;
            return in.readAllBytes();
        }
    }
    // Synthetic post-inspection queue, with one write per small cell and three per large cell.
    static int completion(int large,boolean shared){
        int[] placed=new int[32], grants=new int[32];
        int active=32;
        for(int tick=0;tick<1000;tick++){
            for(int i=0;i<32;i++){
                int cells=i<large?8173:361;
                grants[i]=(Arenas.placementTarget(cells,0,tick)-placed[i])*(i<large?3:1);
            }
            if(shared)assert TerrainBudget.allocate(grants,32,1024,large==32)==32;
            else for(int i=0;i<32;i++)grants[i]=Math.min(1024/active,grants[i]);
            int writes=0;
            active=0;
            for(int i=0;i<32;i++){
                int cost=i<large?3:1, cells=i<large?8173:361;
                int count=Math.min(Arenas.placementTarget(cells,0,tick)-placed[i],grants[i]/cost);
                placed[i]+=count;
                writes+=count*cost;
                if(placed[i]!=cells)active++;
            }
            assert writes<=1024;
            if(active==0)return tick;
            if(large==32&&shared){
                int first=placed[0];
                System.arraycopy(placed,1,placed,0,31);
                placed[31]=first;
            }
        }
        throw new AssertionError("建场未完成");
    }

    static void margins(){
        long prior=0,iterations=0,reads=0;
        for(int[] spec:new int[][]{{51,1,7,3,0,1},{20,1,4,0,0,0},{17,1,4,0,1,0},{17,1,4,0,2,0},{13,6,7,4,0,1}}){
            int r=spec[0],layers=spec[1],spacing=spec[2],margin=spec[3],inner=spec[4],under=spec[5];
            var board=new Api.Board(2*r+1,layers,spacing,java.util.Map.of(),under==0?"":"tnt",r,margin,inner);
            int limit=r+margin+(inner>0?1:2),height=(layers-1)*spacing+8;
            for(int x=-limit;x<=limit;x++)for(int z=-limit;z<=limit;z++){
                int resume=0;
                for(int offset=0;offset<height;offset++){
                    int y=4-offset;
                    boolean rail=inner>0&&y>0&&ArenaGeometry.rail(x,z,ArenaGeometry.playRadius(board));
                    boolean check=rail||ArenaGeometry.tile(x,z,limit)&&(!ArenaGeometry.tile(x,z,r)||y< -(layers-1)*spacing-under);
                    int skip=ArenaGeometry.marginSkip(board,x,z,limit,height,offset);
                    assert (skip==0)==check&&skip<=height-offset;
                    if(offset>=resume){resume=offset+Math.max(1,skip);iterations++;}
                    else assert !check;
                    prior++;
                    if(check)reads++;
                }
            }
        }
        assert iterations<prior;
        System.out.printf("Margin iterations %d to %d eligible %d%n",prior,iterations,reads);
    }
    public static void main(String[] args)throws IOException{
        margins();
        assert Arenas.DEFAULT_CAPACITY==32;
        int mixedTicks=completion(1,true),fixedTicks=completion(1,false),heavyTicks=completion(32,true);
        assert mixedTicks==100&&fixedTicks>mixedTicks&&heavyTicks>100&&heavyTicks<818;
        System.out.println("32 jobs, synthetic ticks: mixed="+mixedTicks+" fixed="+fixedTicks+" heavy="+heavyTicks);
        var limits=new java.util.Properties();
        for(String value:new String[]{"","0","-1","65","3.5","bad"}){
            limits.setProperty("capacity",value);
            try{Arenas.capacity(limits);throw new AssertionError(value);}
            catch(IllegalArgumentException expected){assert expected.getMessage().contains("capacity");}
        }
        for(int n=1;n<=64;n++){
            limits.setProperty("capacity"," "+n+" ");
            assert Arenas.capacity(limits)==n;
        }
        int[] mixed={0,4,4,3000};
        assert TerrainBudget.allocate(mixed,4,1024)==4;
        assert Arrays.equals(mixed,new int[]{0,4,4,1016});
        int[] crowded=new int[256];
        Arrays.fill(crowded,500);
        assert TerrainBudget.allocate(crowded,256,8)==2;
        assert crowded[0]==3&&crowded[1]==3&&crowded[2]==500;
        var random=new java.util.Random(160);
        for(int n:new int[]{1,4,40,128,256})for(int budget=0;budget<=1024;budget++){
            int[] demand=random.ints(n,0,6).map(v->v==5?24519:v).toArray();
            int[] grants=demand.clone();
            int count=TerrainBudget.allocate(grants,n,budget);
            int sum=0;
            for(int i=0;i<count;i++){
                assert demand[i]==0?grants[i]==0:grants[i]>=3&&grants[i]<=Math.max(3,demand[i]);
                sum+=grants[i];
            }
            assert sum<=budget;
            assert count==n||budget-sum<3;
        }
        byte[] first=resource("arena_1");
        for(int n=2;n<=Arenas.DEFAULT_CAPACITY;n++)
            assert Arrays.equals(first,resource("arena_"+n)):n;
        assert !Arrays.equals(first,resource("winter_hub"));
    }
}
