package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import static io.github.jiaotianjian67.smallgame.Positive.*;

public class Pursuit {
    static void cycle(Game game,int wait,boolean legacy){
        var state=game.ownership();
        var a=state.holders().iterator().next();
        var b=seats(2).stream().filter(id->!id.equals(a)).findFirst().orElseThrow();
        long due=game.deadline();
        var contact=new Contact();
        ok(contact.handoff(state,a,b,1,true),"initial transfer");
        ok(!contact.handoff(state,b,a,wait,true),"too early");
        ok(contact.handoff(state,b,a,wait+1,true)!=legacy,"overlap");
        if(legacy)ok(contact.handoff(state,b,a,wait+2,false),"separation");
        ok(game.deadline()==due,"timer reset");
    }
    public static void main(String[] args)throws Exception{
        Tracks.baseline();
        var loader=new Packs(Path.of("."));
        String initial=loader.reload();
        var old=loader.all().get("hotpotato");
        ok(loader.all().size()==4&&old.hash().equalsIgnoreCase("D72F8616839F47167738F94DAB013DB76AED3FCABD6BEF2BC86B29EE577C0AA4"),initial);
        var running=new Game(old,seats(2),0,17);
        var path=Path.of("packs/hotpotato.zip");
        Files.copy(Path.of(args[0]),path,StandardCopyOption.REPLACE_EXISTING);
        String result=loader.reload();
        pack=loader.all().get("hotpotato");
        boolean unsupported=args[2].equals("unsupported");
        cycle(running,15,true);
        if(unsupported){
            ok(result.contains("rules:transfer_assist")&&pack.hash().equals(old.hash()),result);
            System.out.println("PASS old loader rejects transfer_assist and retains 1.1.1");
        }else{
            ok(loader.all().size()==4&&pack.hash().equalsIgnoreCase("E6CD30CBCFCC818FB0A2B1C47951DD927AA52CB6C257E23062F500B6DE130962"),result);
            range=40;
            var modes=Room.modes(pack);
            ok(modes.size()==5,"mode count");
            for(var mode:modes){
                for(int seed=0;seed<8;seed++){
                    for(int n=2;n<=16;n++)run(mode,n,seed);
                    cycle(new Game(pack,seats(2),0,seed,mode),mode.id().equals("classic")?8:10,false);
                    var g=new Game(pack,seats(3),0,seed,mode);
                    var s=g.ownership();
                    var a=s.holders().iterator().next();
                    var b=seats(3).stream().filter(x->!x.equals(a)).findFirst().orElseThrow();
                    var c=seats(3).stream().filter(x->!x.equals(a)&&!x.equals(b)).findFirst().orElseThrow();
                    boolean instant=mode.id().equals("classic");
                    ok(s.transfer(a,b,1)&&!s.transfer(b,c,1),"single transfer");
                    ok(s.transferable(b,2)==instant&&s.transferable(b,10)==instant&&s.transferable(b,11),"cooldown");
                    ok(!s.transfer(b,a,15)&&s.transfer(b,a,16),"14/15 immunity");
                    var probe=new Game(pack,seats(3),0,seed,mode);
                    int due=0;
                    while(probe.round()==1&&due<400)probe.tick(++due,java.util.Map.of(),fx);
                    ok(!probe.alive(a),"first expiry");
                    long shown=g.deadline();
                    ok(s.transfer(a,c,due-1)&&g.deadline()==shown,"last tick");
                    g.tick(due,java.util.Map.of(),fx);
                    ok(!g.alive(c)&&g.alive(a),"new holder expires");
                    var parallel=new Game(pack,seats(3),0,seed,mode);
                    var other=parallel.ownership();
                    ok(other.holds(a)&&!other.transfer(a,b,due)&&other.holds(a),"deadline and isolation");
                }
                System.out.println("PASS "+mode.id()+" 120 matches and immunity");
            }
        }
        Files.copy(Path.of(args[1]),path,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        ok(loader.all().size()==4&&loader.all().get("hotpotato").hash().equals(old.hash()),"rollback");
        if(!unsupported)cycle(new Game(pack,seats(2),0,1),8,false);
        System.out.println("PASS rollback");
    }
}
