package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

/** 调用核心分批消除逻辑，验证数据层，不模拟实际区块写入和光柱渲染。 */
public final class CollapseCheck {
    static void verify(Game game){
        var cover=game.cover();
        var shrink=cover.collapse;
        var board=game.board();
        var hole=new Pos(4,0,0);
        while(cover.layers(hole)>0)check(cover.harvest(hole,p->{}),"dig");
        var removed=new HashSet<Pos>();
        int warnings=0,stages=0;
        for(int t=1;t<2400;t++){
            var notice=shrink.advance(t);
            boolean warning=t>=340&&t<=1940&&(t-340)%200==0;
            boolean step=t>=400&&t<=2000&&t%200==0;
            check(!notice.isEmpty()==(warning||step),"notice "+t);
            if(warning)warnings++;
            if(step)stages++;
            int radius=board.radius()-((board.radius()-8)*stages+8)/9;
            check(shrink.radius==radius,"schedule");
            int used=shrink.drain(cover,224,p->{
                check(removed.add(p)&&Math.hypot(p.x(),p.z())>radius,"invalid erase");
            });
            check(used<=224,"budget");
            if(game.pickups!=null){
                game.pickups.advance(cover,t);
                for(var p:game.pickups.drops.keySet())check(cover.layers(p)>0,"floating pickup");
            }
            if(warning)check(!shrink.due(),"previous wave unfinished");
        }
        check(warnings==9&&stages==9&&!shrink.due(),"steps");
        int remaining=0;
        for(var p:board.cells().keySet()){
            boolean keep=Math.hypot(p.x(),p.z())<=8&&!p.equals(hole);
            check((cover.layers(p)>0)==keep,"final cell "+p);
            if(!keep)check(cover.ice(p)==0,"floating ice");
            else remaining++;
        }
        check(remaining==(board.footprint().startsWith("ring")?167:196),"final size "+remaining);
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
                        verify(g);
                        var replay=new Game(pack,EdgeCheck.players(n),0,seed,mode,null,(i,p)->p,g.board().footprint());
                        if(g.board().footprint().equals(replay.board().footprint()))repeats++;
                        count++;
                    }
                }
                check(shapes.equals(Set.of("circle","ring3","clover","octagon")),"missing shape "+shapes);
            }
            System.out.println("PASS collapse "+count+" matches, repeats="+repeats);
            check(repeats==0,"same-room shape repeated");
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
