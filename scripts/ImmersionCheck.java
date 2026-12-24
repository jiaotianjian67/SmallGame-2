package io.github.jiaotianjian67.smallgame;
import java.util.*;
import java.nio.file.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Run only against copied archives. No registry, player, or world mutation. */
public final class ImmersionCheck {
    public static void main(String[] args)throws Exception{
        var packs=new Packs(Path.of("fixture"),true,true);
        System.out.println(packs.reload());
        assert packs.all().size()==13;
        int rows=0,starts=0;
        var cuts=EnumSet.noneOf(IntroShot.Cut.class);
        for(var pack:packs.all().values()){
            cuts.add(IntroShot.Cut.of(pack));
            for(int n=pack.min();n<=pack.max();n++){
                var modes=new ArrayList<>(new Room(pack,1).modes);
                if(modes.isEmpty())modes.add(null);
                for(var mode:modes){
                    var room=new Room(pack,1);
                    for(int i=1;i<=n;i++)room.add(new UUID(0,i),"Test"+i,pack);
                    var leader=room.leader();
                    if(mode!=null){
                        if(!room.supports(mode))continue;
                        room.selectMode(leader,mode.id());
                    }
                    for(var id:room.members.keySet())room.ready(id,true,1);
                    assert (room.countdown>0)==(n>=room.minimum()):pack.id()+n;
                    if(n<room.minimum())continue;
                    var v=Pages.readySidebar(room,2);
                    assert Frames.decode(null,Frames.encode(null,v,true)).view().equals(v);
                    var fields=new ArrayList<Field>();var buttons=new ArrayList<Button>();
                    Pages.preparation(room,leader,fields,buttons,true);
                    v=new View("k","room",pack.name(),fields,buttons,1,0,0);
                    assert Frames.decode(null,Frames.encode(null,v,true)).view().equals(v);
                    rows++;
                    if(pack.mapped()||pack.arenaHas("plots"))continue;
                    if(n!=room.minimum()&&n!=pack.max())continue;
                    room.begin(room.countdown);
                    var b=room.game.board();var spawns=new HashSet<Pos>();
                    for(int i=0;i<n;i++){
                        var p=ArenaGeometry.spawn(b,i,n);
                        assert spawns.add(p)&&b.cells().containsKey(p):pack.id()+n;
                    }
                    room.game.tick(room.start+1,Map.of(),null);
                    assert !room.game.done():pack.id()+n;
                    starts++;
                }
            }
        }
        assert cuts.size()==13:cuts;
        System.out.println("PASS 13 packs, 13 shots, "+rows+" mode/size views, "+starts+" procedural starts");
    }
}
