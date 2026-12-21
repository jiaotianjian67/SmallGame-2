package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.MatchStorage.*;

public final class FoundationProbe {
    static final UUID PLAYER=new UUID(0,1);
    static final class Snapshot implements Backup {
        boolean ready=true;
        public boolean save(UUID id){return ready;}
        public boolean restore(UUID id){return ready;}
    }

    static void terrain() throws Exception {
        var centers=Files.readAllLines(Path.of("centers.txt"));
        var expected=Files.readAllLines(Path.of("cells.txt"));
        assert centers.size()==16 && expected.size()==16;
        int total=0;
        for(int n=1;n<=16;n++){
            var a=Arrays.stream(centers.get(n-1).split(" ")).mapToInt(Integer::parseInt).toArray();
            var seats=new ArrayList<Api.Pos>();
            for(int i=2;i<a.length;i+=2)seats.add(new Api.Pos(a[i],0,a[i+1]));
            var plan=new IslandPlan(n,a[0],a[1],seats);
            assert plan.boundary==a[0]+12 && plan.seats.equals(seats);
            var coords=new TreeSet<String>();
            int[] counts=new int[n+1];
            for(var cell:plan.cells){
                var p=cell.pos();
                assert coords.add(p.x()+","+p.y()+","+p.z());
                counts[cell.marker()]++;
                if(cell.marker()>0){
                    var s=seats.get(cell.marker()-1);
                    assert Math.abs(p.x()-s.x())<=1 && Math.abs(p.z()-s.z())<=1;
                }
            }
            assert counts[0]==a[1]*a[1];
            for(int i=1;i<=n;i++)assert counts[i]==180;
            assert expected.get(n-1).equals(String.join(" ",coords)):n;
            total+=coords.size();
        }
        System.out.println("PASS 16 layouts, exact cells and seat markers "+total);
    }

    static void storage() throws Exception {
        var modes=new HashMap<String,Map<String,Item>>();
        var rows=Files.readAllLines(Path.of("items.txt"));
        for(String row:rows){
            String[] a=row.split(" ");
            var allowed=modes.computeIfAbsent(a[0],k->new HashMap<>());
            var def=new Item(Integer.parseInt(a[2]),Integer.parseInt(a[3]));
            assert allowed.put(a[1],def)==null;
            var bag=new MatchStorage(allowed,new Snapshot());
            assert bag.enter(PLAYER);
            var stack=new MatchStorage.Stack(a[1],Integer.parseInt(a[4]));
            assert bag.grant(PLAYER,stack):row;
            for(int s=HEAD;s<=FEET;s++){
                boolean armor=s==def.armorSlot();
                assert bag.swap(PLAYER,0,s,0)==armor:row;
                if(armor)assert bag.swap(PLAYER,s,0,0);
            }
            assert !bag.swap(PLAYER,0,MENU,1) && stack.equals(bag.get(PLAYER,0));
            assert bag.leave(PLAYER);
        }
        assert modes.size()==4;
        var bags=new HashMap<String,MatchStorage>();
        int t=0;
        for(String line:Files.readAllLines(Path.of("traces.txt"))){
            var a=line.split(" ");
            var bag=bags.computeIfAbsent(a[0],m->{
                var b=new MatchStorage(modes.get(m),new Snapshot());
                assert b.enter(PLAYER);
                return b;
            });
            t++;
            assert a.length==45;
            switch(a[1]){
                case "grant" -> {assert bag.grant(PLAYER,new MatchStorage.Stack(a[2],Integer.parseInt(a[3])));}
                case "swap" -> {assert bag.swap(PLAYER,Integer.parseInt(a[2]),Integer.parseInt(a[3]),t);}
                default -> throw new AssertionError();
            }
            int index=4;
            for(int s=0;s<=CURSOR;s++){
                var value=bag.get(PLAYER,s);
                if(s==MENU){assert value==null;continue;}
                assert a[index++].equals(value==null?"-":value.key()+":"+value.count()):t+" slot "+s;
            }
        }
        assert bags.size()==4;
        for(var allowed:modes.values()){
            var save=new Snapshot();
            var bag=new MatchStorage(allowed,save);
            assert bag.enter(PLAYER);
            var full=new MatchStorage.Stack("stone",64);
            assert bag.grant(PLAYER,new MatchStorage.Stack("stone",63));
            for(int i=1;i<35;i++)assert bag.grant(PLAYER,full);
            var before=new MatchStorage.Stack[CURSOR+1];
            int count=0;
            for(int i=0;i<=CURSOR;i++){
                before[i]=bag.get(PLAYER,i);
                if(before[i]!=null)count+=before[i].count();
            }
            assert count==35*64-1;
            assert !bag.grant(PLAYER,full);
            for(int i=0;i<=CURSOR;i++)assert Objects.equals(before[i],bag.get(PLAYER,i));
            save.ready=false;
            assert !bag.leave(PLAYER) && !bag.swap(PLAYER,0,1,1);
            assert !bag.grant(PLAYER,new MatchStorage.Stack("stone",1));
            save.ready=true;
            assert bag.leave(PLAYER) && bag.enter(PLAYER);
            for(int i=0;i<=CURSOR;i++)assert bag.get(PLAYER,i)==null;
        }
        System.out.println("PASS "+rows.size()+" mode/item pairs, "+t+" bag snapshots, overflow and restore retry");
    }
    public static void main(String[] args) throws Exception {
        terrain();
        storage();
    }
}
