package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.Pos;
import static io.github.jiaotianjian67.smallgame.EnclosedLayout.Rect;

public final class EnclosedLayoutCheck {
    private static void reject(List<Rect> rects,Pos start) {
        try {
            new EnclosedLayout(11,3,rects,List.of(start));
            throw new AssertionError();
        } catch(IllegalArgumentException e) { assert e.getMessage().contains("arena.enclosure"); }
    }
    private static void limits(String path,int cap)throws Exception{
        String array="["+String.join(",",Collections.nCopies(cap,"1"))+"]";
        var parts=path.split("/");
        for(boolean extra:new boolean[]{false,true}){
            var json=extra?array.replace("]",",1]"):array;
            for(int i=parts.length-1;i>=0;i--)json="{\""+parts[i]+"\":"+json+"}";
            try{Schema.parse(json);assert !extra:path;}
            catch(IllegalArgumentException e){assert extra&&e.getMessage().contains("数组超过"):e;}
        }
    }
    public static void main(String[] args)throws Exception {
        limits("search/decor",192);limits("search/compact/decor",192);
        limits("enclosure/obstacles",96);limits("search/compact/enclosure/obstacles",96);
        limits("search/pool",64);limits("other/decor",64);
        var streets=new ArrayList<Rect>();
        for(int x=-24;x<=20;x+=4)for(int z=-20;z<=15;z+=5)streets.add(new Rect(x,z,x,z,2));
        assert streets.size()==96;
        var starts=List.of(new Pos(0,0,2));
        for(int radius:new int[]{23,30}){
            var set=streets.stream().filter(r->Math.abs(r.x0())<=radius-3).toList();
            var large=new EnclosedLayout(radius,3,set,starts,true);
            int size=radius*2+3;
            assert large.blocks.size()==size*size+12*(size-1)+2*set.size();
            try{new EnclosedLayout(radius,3,set,starts);throw new AssertionError();}
            catch(IllegalArgumentException expected){}
        }
        streets.add(new Rect(24,0,24,0,2));
        try{new EnclosedLayout(30,3,streets,starts,true);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        try{new EnclosedLayout(30,6,List.of(new Rect(1,1,18,18,6)),starts,true);throw new AssertionError();}
        catch(IllegalArgumentException expected){assert expected.getMessage().contains("6144");}
        if(!EnclosedLayoutCheck.class.desiredAssertionStatus()) throw new AssertionError("需要 -ea");
        var rects=new ArrayList<Rect>();
        for(int x:List.of(-7,3)) for(int z:List.of(-7,3)) rects.add(new Rect(x,z,x+4,z+4,4));
        var seats=new ArrayList<Pos>();
        for(int i=0;i<16;i++) seats.add(new Pos(i-8,0,0));
        var map=new EnclosedLayout(11,3,rects,seats);
        assert map.blocks.size()==625+96*3+400 && map.roads.size()==429;
        assert new HashSet<>(map.blocks).size()==map.blocks.size();
        for(int x=-11;x<=11;x++) for(int z=-11;z<=11;z++) {
            boolean building=Math.abs(x)>=3 && Math.abs(x)<=7 && Math.abs(z)>=3 && Math.abs(z)<=7;
            assert map.roads.contains(new Pos(x,0,z))!=building;
        }
        Pos p=new Pos(0,0,0);
        reject(rects,new Pos(3,0,3));
        reject(List.of(new Rect(-11,3,11,4,2)),p);
        reject(List.of(new Rect(-9,3,9,4,2)),p);
        reject(List.of(new Rect(0,3,12,3,3)),p);
        reject(List.of(rects.getFirst(),rects.getFirst()),p);
        System.out.println("OFFLINE roads="+map.roads.size()+" wide="+map.wide.size()+" blocks="+map.blocks.size());
    }
}
