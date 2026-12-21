package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class InsetCheck {
    public static void main(String[] args){
        int samples=0;
        for(int r=6;r<=17;r++){
            Map<Pos,String> cells=new HashMap<>();
            for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++)
                if(ArenaGeometry.tile(x,z,r))cells.put(new Pos(x,0,z),"stone");
            var old=new Board(2*r+1,1,4,cells,"",r,3);
            assert old.innerMargin()==0&&ArenaGeometry.inside(old,r+3.5,.5);
            assert !ArenaGeometry.inside(old,r+3.51,.5);
            for(int margin=1;margin<=2;margin++){
                var b=new Board(2*r+1,1,4,cells,"",r,0,margin);
                ArenaGeometry.validate(b);
                int outer=r-margin+1;
                assert ArenaGeometry.playRadius(b)==outer;
                for(var cell:cells.keySet()){
                    int x=cell.x(),z=cell.z();
                    if(!ArenaGeometry.supported(b,x+.5,z+.5))continue;
                    assert !ArenaGeometry.rail(x,z,outer);
                    for(int delta:new int[]{-1,1}){
                        assert ArenaGeometry.tile(x+delta,z,outer)||ArenaGeometry.rail(x+delta,z,outer);
                        assert ArenaGeometry.tile(x,z+delta,outer)||ArenaGeometry.rail(x,z+delta,outer);
                    }
                }
                if(r==6){
                    assert !cells.containsKey(new Pos(6,0,1));
                    assert !ArenaGeometry.inside(b,6.4,1.5);
                    assert ArenaGeometry.inset(b,6.4,-3,1.5).y()==1;
                }
                for(int n=2;n<=16;n++){
                    ArenaGeometry.validateSpawns(b.size(),n,margin);
                    var seen=new HashSet<Pos>();
                    for(int i=0;i<n;i++){
                        var spawn=ArenaGeometry.spawn(b,i,n);
                        assert seen.add(spawn)&&cells.containsKey(spawn);
                        assert ArenaGeometry.inside(b,spawn.x()+.5,spawn.z()+.5);
                    }
                }
                for(int i=0;i<3600;i++){
                    double a=Math.TAU*i/3600;
                    for(double d:new double[]{0,r-margin-.001,r-margin+.001,r,r+1.5,38}){
                        double x=.5+Math.cos(a)*d,z=.5+Math.sin(a)*d;
                        var jump=ArenaGeometry.inset(b,x,2.24,z);
                        var lost=ArenaGeometry.inset(b,x,-3,z);
                        assert jump.y()==2.24&&!jump.grounded()&&lost.y()==1&&lost.grounded();
                        assert jump.x()==lost.x()&&jump.z()==lost.z();
                        assert ArenaGeometry.inside(b,jump.x(),jump.z());
                        assert cells.containsKey(new Pos((int)Math.floor(jump.x()),0,(int)Math.floor(jump.z())));
                        if(d<r-margin)assert jump.x()==x&&jump.z()==z;
                        samples++;
                    }
                }
            }
        }
        System.out.println("InsetCheck PASS "+samples+" samples, radii 6..17, margins 1..2, 2..16 spawns, legacy ring");
    }
}
