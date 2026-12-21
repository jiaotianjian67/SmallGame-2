package io.github.jiaotianjian67.smallgame;

final class TerrainBudget {
    private TerrainBudget(){}

    // Replace demands with grants. Defer the unvisited suffix to the front of the next tick.
    static int allocate(int[] demand,int count,int budget){
        return allocate(demand,count,budget,false);
    }
    static int allocate(int[] demand,int count,int budget,boolean triple){
        int active=0;
        for(int i=0;i<count;i++)if(demand[i]>0)active++;
        if(active==0)return count;
        int floor=Math.max(3,budget/active);
        // Reclaim the remainders of whole three-write columns. Only enable this when
        // explicitly requested by every active job; mixed queues keep their original units.
        int large=0,free=budget;
        for(int i=0;i<count;i++){
            if(demand[i]>floor)large++;
            else if(demand[i]>0)free-=Math.max(3,demand[i]);
        }
        for(int i=0;i<count;i++){
            if(demand[i]==0)continue;
            if(budget<3)return i;
            int grant=Math.max(3,demand[i]);
            if(grant>floor){
                int share=free/large--;
                if(triple)share-=share%3;
                grant=Math.min(grant,Math.max(3,share));
                free-=grant;
            }
            demand[i]=grant;
            budget-=grant;
        }
        return count;
    }
}
