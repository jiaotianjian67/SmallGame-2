package io.github.jiaotianjian67.smallgame;

public final class ArenaLeaseCheck {
    static void rejected(Runnable operation){
        try{operation.run();throw new AssertionError("必须拒绝");}
        catch(IllegalArgumentException|IllegalStateException expected){ }
    }
    private static void surfaces(){
        var s=new RoomSurface<Integer,Integer>();
        var world=new java.util.HashMap<Integer,Integer>();
        int[] writes={0};
        java.util.function.BiConsumer<Integer,Integer> write=(key,value)->{world.put(key,value);writes[0]++;};
        for(int i=0;i<200;i++)s.put(i,0,1,true,write);
        for(int i=0;i<100;i++)s.put(i,1,0,false,write);
        s.put(201,0,3,false,write);
        while(!s.drain(RoomSurface.Phase.RESET,3,world::get,write)){}
        assert s.size()==200&&world.get(201)==0&&writes[0]==402;
        s.next();
        for(int i=0;i<200;i++)s.put(i,world.get(i),1,true,write);
        while(!s.drain(RoomSurface.Phase.RETIRE,4,world::get,write)){}
        assert writes[0]==402;
        s.next();
        for(int i=0;i<199;i++)s.put(i,world.get(i),i==4?2:1,true,write);
        while(!s.drain(RoomSurface.Phase.RETIRE,4,world::get,write)){}
        assert writes[0]==404&&world.get(199)==0&&world.get(4)==2;
        s.put(5,1,0,false,write);world.put(5,7);
        try{s.drain(RoomSurface.Phase.RESET,5,world::get,write);throw new AssertionError();}
        catch(IllegalStateException expected){assert world.get(5)==7;}
        world.put(5,0);
        while(!s.drain(RoomSurface.Phase.RELEASE,3,world::get,write)){}
        assert s.size()==0&&world.values().stream().allMatch(v->v==0);
    }
    public static void main(String[] args){
        surfaces();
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
