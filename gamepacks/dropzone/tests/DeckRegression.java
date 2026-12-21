package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

// rc.47 baseline only. Run with a new scratch directory, never a server world.
public final class DeckRegression {
    static class Writes implements Effects {
        Set<String> colors=new HashSet<>();
        int count;
        public void block(Pos p,String material){colors.add(material); count++;}
        public void particle(Pos p){}
    }
    public static void main(String[] args)throws Exception {
        if(!DeckRegression.class.desiredAssertionStatus()) throw new AssertionError("-ea");
        var root=Files.createTempDirectory(Path.of(args[0]),"deck-");
        PackCheck.copy(Path.of(args[1]),Files.createDirectory(root.resolve("packs")));
        var loader=new Packs(root);
        String log=loader.reload();
        var pack=loader.all().get("dropzone");
        assert pack!=null:log;
        var ids=new ArrayList<UUID>();
        for(int i=0;i<16;i++) ids.add(new UUID(0,i+1));
        for(var mode:Room.modes(pack)){
            for(int test=0;test<3;test++){
                var g=new Game(pack,ids,0,1,mode);
                var l=g.landing;
                var writes=new Writes();
                var feet=new HashMap<UUID,Foot>();
                for(int i=0;i<16;i++){
                    Pos p=l.spawn(i);
                    feet.put(ids.get(i),new Foot(p.x()+.5,41,p.z()+.5,true));
                }
                l.resets.clear();
                g.tick(1,feet,writes);
                if(test==0){
                    for(UUID id:ids) l.turn(id,l.player(id).side.ordinal());
                    g.tick(2,feet,writes);
                    assert l.resets.size()==16;
                }else{
                    feet.replaceAll((id,f)->new Foot(f.x(),41.42,f.z(),false));
                    g.tick(2,feet,writes);
                    assert l.resets.isEmpty();
                    if(test==1){
                        feet.replaceAll((id,f)->new Foot(f.x(),41,f.z(),true));
                        g.tick(3,feet,writes);
                        assert ids.stream().allMatch(id->l.player(id).failures==1);
                    }else{
                        for(int i=0;i<16;i++) feet.put(ids.get(i),new Foot(i%4+.5,15,i/4+.5,false));
                        g.tick(3,feet,writes);
                        assert l.resets.isEmpty();
                        feet.replaceAll((id,f)->new Foot(f.x(),1,f.z(),true));
                        g.tick(4,feet,writes);
                        assert writes.count==16 && writes.colors.equals(Set.of("minecraft:orange_wool"));
                        feet.replaceAll((id,f)->new Foot(f.x(),2,f.z(),false));
                        g.tick(5,feet,writes);
                        feet.replaceAll((id,f)->new Foot(f.x(),1,f.z(),true));
                        g.tick(6,feet,writes);
                        assert ids.stream().allMatch(id->l.player(id).points==(mode.id().equals("race")?0:1));
                    }
                }
                var first=l.player(ids.getFirst());
                System.out.printf("%s case=%d resets=%d failures=%d colors=%d score=%d%n",
                    mode.id(),test,l.resets.size(),first.failures,writes.colors.size(),first.points);
            }
        }
    }
}
