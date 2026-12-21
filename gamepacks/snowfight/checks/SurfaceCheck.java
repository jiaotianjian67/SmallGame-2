package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

/** 排除山脊、冰锥和洞，测量不同格距的重复。只验证数据，不判断客户端渲染。 */
public final class SurfaceCheck {
    static final long[] pairs=new long[49],equal=new long[49];
    static int alerts,wrong,rooms,flat,ringCount;
    static void surface(Game g,Game repeat){
        var c=g.cover();
        var b=g.board();
        check(b.footprint().equals(repeat.board().footprint()),"shape replay");
        int hills=0;
        for(var p:b.cells().keySet()){
            int depth=c.layers(p);
            check(depth==repeat.cover().layers(p)&&c.ice(p)==repeat.cover().ice(p),"seed replay");
            if(depth>24)hills++;
            if(depth==0||depth>24||c.ice(p)!=0)continue;
            for(int distance=4;distance<=24;distance++)for(int axis=0;axis<2;axis++){
                var q=axis==0?new Pos(p.x()+distance,0,p.z()):new Pos(p.x(),0,p.z()+distance);
                int other=c.layers(q);
                if(other>0&&other<=24&&c.ice(q)==0){
                    int index=(distance-1)*2+axis;
                    pairs[index]++;
                    if(depth==other)equal[index]++;
                }
            }
        }
        check(hills>0,"no hills");
        rooms++;
        var shrink=c.collapse;
        boolean ring=b.footprint().startsWith("ring");
        if(ring)ringCount++;
        for(int i=1;i<=8;i++){
            int before=shrink.radius;
            var warning=shrink.advance(i*200-60);
            var action=shrink.advance(i*200);
            String delta=(before-shrink.radius)+"格";
            for(String message:List.of(warning,action)){
                alerts++;
                if(message.contains("半径")||!message.replace(" ","").contains(delta))wrong++;
            }
            for(int t=0;t<140&&shrink.due();t++)shrink.drain(c,224,p->{});
            check(!shrink.due(),"wave incomplete");
        }
        if(ring){
            var depths=new HashSet<Integer>();
            for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)if(x*x+z*z<=64){
                int d=c.layers(new Pos(x,0,z));
                check(d>16,"empty centre");
                depths.add(d);
            }
            if(depths.size()==1)flat++;
        }
    }
    public static void main(String[] args)throws Exception{
        check(args.length==2&&Set.of("baseline","accept").contains(args[0]),"baseline|accept <zip>");
        var root=Files.createTempDirectory(Path.of("checks/build"),"surface-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var bytes=Files.readAllBytes(Path.of(args[1]));
            var pack=load(new Packs(root),file,bytes,digest(bytes));
            for(var mode:Room.modes(pack))for(int n:new int[]{2,9,11,12,14,16}){
                var players=EdgeCheck.players(n);
                for(int seed=0;seed<12;seed++){
                    surface(new Game(pack,players,0,seed,mode),new Game(pack,players,0,seed,mode));
                }
            }
            int worst=6;
            for(int i=6;i<48;i++){
                check(pairs[i]>0,"coverage");
                if(equal[i]*pairs[worst]>equal[worst]*pairs[i])worst=i;
            }
            System.out.printf(Locale.ROOT,"rooms=%d equal13=%.2f%% peak=%s%d %.2f%% wrong=%d/%d flat=%d/%d%n",
                rooms,100.0*(equal[24]+equal[25])/(pairs[24]+pairs[25]),worst%2==0?"X":"Z",worst/2+1,
                100.0*equal[worst]/pairs[worst],wrong,alerts,flat,ringCount);
            check(ringCount>0,"coverage");
            if(args[0].equals("accept")){
                check(wrong==0,"notice");
                check(flat==0,"flat centre");
                check(equal[worst]*2<pairs[worst],"periodic surface");
            }
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
