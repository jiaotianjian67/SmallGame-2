package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Positive.*;

public class Warning {
    static int rounds;
    static void cadence(Room.Mode mode,int seed,int n){
        var ids=seats(n);
        var game=new Game(pack,ids,0,seed,mode);
        game.rebase(183);
        var state=game.ownership();
        ok(!state.warningBeat(182),"before start");
        int tick=183;
        while(!game.done()){
            int round=game.round(), start=tick;
            var beats=new ArrayList<Integer>();
            while(!game.done()&&game.round()==round){
                ok(tick-start<=400,"timeout");
                if(mode.id().equals("mystery"))ok(game.deadline()==0,"visible deadline");
                if(state.warningBeat(tick))beats.add(tick);
                game.tick(++tick,Map.of(),fx);
            }
            ok(beats.size()==14,"beat count "+mode.id());
            for(int i=0;i<14;i++)ok(tick-beats.get(i)==(i<6?100-10*i:40-5*(i-6)),"interval");
            rounds++;
        }
        for(int t=tick;t<tick+100;t++)ok(!state.warningBeat(t),"after match");
    }
    static void move(Room.Mode mode){
        var ids=seats(11);
        var state=new Game(pack,ids,0,23,mode).ownership();
        int start=0;
        while(start<=400&&!state.warningBeat(start))start++;
        ok(start<=400,"warning start");
        var from=state.holders().iterator().next();
        var to=ids.stream().filter(id->!state.holds(id)).findFirst().orElseThrow();
        ok(state.transfer(from,to,start+3)&&state.holds(to)&&!state.holds(from),"handoff");
        for(int i=4;i<=10;i++)ok(state.warningBeat(start+i)==(i==10),"handoff reset");
        state.leave(to,start+12);
        ok(!state.holds(to)&&!state.holders().isEmpty(),"leave");
        for(int i=13;i<=20;i++)ok(state.warningBeat(start+i)==(i==20),"leave reset");
        ok(!state.warningBeat(start+100),"expired");
    }
    public static void main(String[] args){
        var loader=new Packs(Path.of("."));
        var result=loader.reload();
        pack=loader.all().get("hotpotato");
        ok(pack!=null&&pack.hash().equalsIgnoreCase("D72F8616839F47167738F94DAB013DB76AED3FCABD6BEF2BC86B29EE577C0AA4"),result);
        var modes=Room.modes(pack);
        ok(modes.size()==5,"five modes");
        for(var m:modes){
            for(int n=2;n<=16;n++)for(int seed=0;seed<8;seed++)cadence(m,seed,n);
            move(m);
            System.out.println("PASS "+m.id()+" cadence and reassignment");
        }
        var a=new Object();var b=new Object();var listener=new Object();
        ok(HolderDisplay.closest(b,List.of(a,b),x->0)==b,"self");
        ok(HolderDisplay.closest(listener,List.of(a,b),x->x==a?9:1)==b,"nearest");
        ok(HolderDisplay.closest(listener,List.of(),x->0)==null,"empty");
        System.out.println("PASS "+rounds+" rounds and source selection, no client playback");
    }
}
