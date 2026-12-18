package io.github.jiaotianjian67.smallgame;

final class TerrainBudget {
    private TerrainBudget(){}

    // Replace demands with grants. Defer the unvisited suffix to the front of the next tick.
    static int allocate(int[] demand,int count,int budget){
        int active=0;
        for(int i=0;i<count;i++)if(demand[i]>0)active++;
        if(active==0)return count;
        int floor=Math.max(3,budget/active);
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
                grant=Math.min(grant,Math.max(3,free/large--));
                free-=grant;
            }
            demand[i]=grant;
            budget-=grant;
        }
        return count;
    }
}
