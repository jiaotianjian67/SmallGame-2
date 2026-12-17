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
    public static void main(String[] args) {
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
