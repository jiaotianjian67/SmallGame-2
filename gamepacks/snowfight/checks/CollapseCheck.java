package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

/** 调用核心分批消除逻辑，验证数据层，不模拟实际区块写入和光柱渲染。 */
public final class CollapseCheck {
    static int filled(Cover cover,int radius){
        int count=0;
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            if(x*x+z*z<=radius*radius&&cover.layers(new Pos(x,0,z))>0)count++;
        return count;
    }
    static void verify(Game game,boolean dig){
        var cover=game.cover();
        var shrink=cover.collapse;
        var board=game.board();
        boolean ring=board.footprint().startsWith("ring");
        var hole=new Pos(7,0,0);
        boolean dug=false;
        check(filled(cover,12)==(ring?0:441),"initial opening");
        var restored=new HashSet<Pos>();
        var removed=new HashSet<Pos>();
        int warnings=0,stages=0;
        for(int t=1;t<2400;t++){
            var notice=shrink.advance(t);
            boolean warning=t>=140&&t<=1540&&(t-140)%200==0;
            boolean step=t>=200&&t<=1600&&t%200==0;
            check(!notice.isEmpty()==(warning||step),"notice "+t);
            if(warning)warnings++;
            if(step)stages++;
            int radius=board.radius()-((board.radius()-8)*stages+7)/8;
            check(shrink.radius==radius,"schedule");
            int used=shrink.drain(cover,224,p->{
                check(removed.add(p)&&Math.hypot(p.x(),p.z())>radius,"invalid erase");
            },p->{
                check(ring&&Math.hypot(p.x(),p.z())<=12&&restored.add(p),"invalid restore");
                return true;
            });
            check(used<=224,"budget");
            if(game.pickups!=null){
                game.pickups.advance(cover,t);
                for(var p:game.pickups.drops.keySet())check(cover.layers(p)>0,"floating pickup");
            }
            if(dig&&!dug&&cover.layers(hole)>0){
                while(cover.layers(hole)>0)check(cover.harvest(hole,p->{}),"dig");
                dug=true;
            }
            if(dug)check(cover.layers(hole)==0,"dug hole restored");
            if(t%200==139&&t<1800){
                check(!shrink.due(),"previous wave unfinished");
                int gap=ring&&stages<8?12-12*stages/8:-1;
                for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
                    var p=new Pos(x,0,z);
                    double distance=Math.hypot(x,z);
                    if(distance>12)continue;
                    boolean snow=distance<=radius&&distance>gap&&!(dug&&hole.equals(p));
                    check((cover.layers(p)>0)==snow,"stage "+stages+" at "+p);
                }
            }
        }
        check(warnings==8&&stages==8&&!shrink.due()&&dug==dig,"steps");
        for(var p:board.cells().keySet()){
            boolean keep=Math.hypot(p.x(),p.z())<=8&&!(dig&&p.equals(hole));
            check((cover.layers(p)>0)==keep,"final cell "+p);
            if(!keep)check(cover.ice(p)==0,"floating ice");
        }
        check(restored.size()==(ring?441:0),"restored columns");
        check(filled(cover,board.radius())==(dig?196:197),"final size");
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory(Path.of("checks/build"),"collapse-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var bytes=Files.readAllBytes(Path.of(args[0]));
            var pack=load(new Packs(root),file,bytes,digest(bytes));
            int count=0,repeats=0;
            for(var mode:Room.modes(pack))for(int n:new int[]{2,9,11,12,14,16}){
                var shapes=new TreeSet<String>();
                for(int seed=0;seed<64&&shapes.size()<4;seed++){
                    var g=new Game(pack,EdgeCheck.players(n),0,seed,mode);
                    if(shapes.add(g.board().footprint())){
                        verify(g,false);
                        verify(new Game(pack,EdgeCheck.players(n),0,seed,mode),true);
                        var replay=new Game(pack,EdgeCheck.players(n),0,seed,mode,null,(i,p)->p,g.board().footprint());
                        if(g.board().footprint().equals(replay.board().footprint()))repeats++;
                        count++;
                    }
                }
                check(shapes.equals(Set.of("circle","ring12","clover","octagon")),"missing shape "+shapes);
            }
            System.out.println("Collapse "+count+" pairs, repeats="+repeats);
            check(repeats==0,"same-room shape repeated");
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
