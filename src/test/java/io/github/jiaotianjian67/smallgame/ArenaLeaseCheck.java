package io.github.jiaotianjian67.smallgame;

public final class ArenaLeaseCheck {
    static void rejected(Runnable operation){
        try{operation.run();throw new AssertionError("必须拒绝");}
        catch(IllegalArgumentException|IllegalStateException expected){ }
    }
    public static void main(String[] args){
        var pool=new ArenaLeases<String>();
        var region=new ArenaLeases.Region<>("a",0,0,10,10);
        var first=pool.acquire(region);
        rejected(()->pool.acquire(region));
        rejected(()->pool.acquire(new ArenaLeases.Region<>("a",10,10,12,12)));
        rejected(()->pool.acquire(new ArenaLeases.Region<>("a",-1,-1,11,11)));
        rejected(()->pool.acquire(new ArenaLeases.Region<>("a",1,1,0,0)));
        rejected(()->pool.acquire(new ArenaLeases.Region<>("a",0,0,Integer.MAX_VALUE,9)));
        var adjacent=pool.acquire(new ArenaLeases.Region<>("a",11,0,21,10));
        var other=pool.acquire(new ArenaLeases.Region<>("b",0,0,10,10));
        pool.release(first);
        var next=pool.acquire(region);
        rejected(()->pool.release(first));
        rejected(()->pool.acquire(region));
        pool.release(next);
        pool.release(adjacent);
        pool.release(other);
        for(int n=0;n<256;n++)pool.acquire(new ArenaLeases.Region<>("a",n,0,n,0));
        rejected(()->pool.acquire(new ArenaLeases.Region<>("b",0,0,1,1)));
        System.out.println("ArenaLeaseCheck PASS");
    }
}
