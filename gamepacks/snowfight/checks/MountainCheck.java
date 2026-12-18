package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;

public final class MountainCheck {
    public static void main(String[] args)throws Exception{
        var zip=Files.readAllBytes(Path.of(args[0]));
        var root=Files.createTempDirectory(Path.of("checks/build"),"terrain-");
        var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
        try{
            var pack=load(new Packs(root),file,zip,digest(zip));
            int columns=0,raised=0,broken=0,minIce=99,maxIce=0;
            var peaks=new TreeSet<Integer>();
            var spikes=new TreeSet<Integer>();
            for(int n=2;n<=16;n++){
                var ids=new ArrayList<UUID>();
                for(int i=1;i<=n;i++)ids.add(new UUID(0,i));
                var patterns=new HashSet<Map<Pos,Integer>>();
                for(int seed=0;seed<8;seed++){
                    long layoutSeed=1000L*n+seed;
                    var g=new Game(pack,ids,0,layoutSeed);
                    var c=g.cover();
                    var b=g.board();
                    var repeat=new Game(pack,ids,0,layoutSeed).cover();
                    var pattern=new HashMap<Pos,Integer>();
                    int ice=0,highest=0;
                    for(var p:b.cells().keySet()){
                        columns++;
                        var d=Math.hypot(p.x(),p.z());
                        int h=c.height(p),k=c.ice(p);
                        check(c.layers(p)==repeat.layers(p)&&k==repeat.ice(p),"seed");
                        if(d<4||Math.abs(d-b.size()/3)<3)check(h==0,"centre or spawn ring");
                        if(k>0){
                            check(h==k&&k>=3&&k<=6,"ice");
                            check(!c.harvest(p,x->{throw new AssertionError();}),"collect ice as snow");
                            int before=c.layers(p);
                            for(int t=1;t<=40;t++)check(c.stood(Set.of(p)).contains(p)==(t==40),"ice expiry");
                            c.broken(p);
                            check(c.ice(p)==0&&c.layers(p)==before,"ice changed snow");
                            ice++;broken++;spikes.add(k);
                        }else if(h>0){
                            check(h<=4 && c.layers(p)>24,"mountain height");
                            pattern.put(p,c.layers(p));raised++;highest=Math.max(highest,h);
                        }
                        int bottom=0;
                        while(c.layers(p)>0){
                            int count=c.layers(p);
                            check(c.targetY(p)==Math.floorDiv(count-17,8),"target "+count);
                            if(count<=8)bottom++;
                            check(c.harvest(p,x->check(x<count && count-x<=2,"batch")),"dig");
                        }
                        check(bottom==4,"bottom");
                    }
                    check(highest>=2&&ice>0,"no peak/ice");
                    minIce=Math.min(minIce,ice);maxIce=Math.max(maxIce,ice);
                    peaks.add(highest);
                    check(patterns.add(pattern),"repeated mountain layout");
                }
            }
            System.out.println("PASS 120 layouts, columns="+columns+" raised="+raised+" ice="+broken+
                " count="+minIce+".."+maxIce+" peaks="+peaks+" spikes="+spikes);
        }finally{
            Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);
        }
    }
}
