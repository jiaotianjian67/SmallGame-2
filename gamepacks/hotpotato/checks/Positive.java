package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.Api.*;

public class Positive {
    static Pack pack;
    static final Effects fx=new Effects(){
        public void block(Pos p,String b){throw new AssertionError("terrain changed");}
        public void particle(Pos p){throw new AssertionError("unexpected floor effect");}
    };
    static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static List<UUID> seats(int n){
        return IntStream.rangeClosed(1,n).mapToObj(i->new UUID(0,i)).toList();
    }
    static void run(Room.Mode mode,int n,int seed){
        var ids=seats(n);
        Game g=new Game(pack,ids,0,seed,mode);
        g.rebase(180);
        var state=g.ownership();
        boolean hidden=mode.id().equals("mystery"),fast=mode.id().equals("speed");
        ok(g.board().radius()==Math.min(12,5+n/2)&&state.hidden()==hidden,"arena/mode");
        ok(state.speedPercent()==10&&state.rangeTenths()==25&&state.item().equals("minecraft:baked_potato"),"holder");
        int tick=180,alive=n;
        for(int round=1;alive>1;round++){
            int count=mode.id().equals("multiple")?(alive>=11?3:alive>=6?2:1):1;
            var victims=state.holders();
            ok(!g.done()&&g.round()==round&&victims.size()==count&&victims.stream().allMatch(g::alive),"draw");
            int high=fast?Math.max(100,240-20*(round-1)):Math.max(120,400-40*(round-1));
            int low=hidden?Math.max(120,(high*3+3)/4):high;
            int start=tick,warn=0,critical=0;
            long due=hidden?0:start+high;
            while(!g.done()&&g.round()==round){
                ok(g.deadline()==due&&tick-start<high,"deadline");
                int level=state.danger(tick);
                if(level==1)warn++;
                if(level==2)critical++;
                g.tick(++tick,Map.of(),fx);
            }
            ok(tick-start>=low&&warn==60&&critical==40,"phase durations");
            alive-=count;
            ok(ids.stream().filter(g::alive).count()==alive,"simultaneous victims");
            for(var id:victims)ok(!g.alive(id)&&state.expired(id)&&g.score(id)==tick-180,"expiry");
        }
        ok(g.done()&&g.alive(g.winner())&&state.holders().isEmpty()&&g.deadline()==0,"end");
    }
    static void passes(){
        var ids=seats(4);
        Game g=new Game(pack,ids,0,23),other=new Game(pack,ids,0,23);
        var state=g.ownership();
        UUID a=state.holders().iterator().next();
        var free=ids.stream().filter(id->!state.holds(id)).toList();
        UUID b=free.get(0),c=free.get(1);
        var contact=new Contact();
        ok(contact.first(a,1)&&!contact.first(a,1),"duplicate");
        ok(contact.handoff(state,a,b,1,true),"pass");
        ok(!state.transfer(b,c,1)&&!state.transfer(b,c,10)&&state.transferable(b,11),"cooldown");
        ok(!state.transfer(b,a,30)&&!contact.handoff(state,b,a,31,true),"protection and overlap");
        ok(contact.handoff(state,b,a,32,false)&&other.ownership().holds(a),"separate");
        ok(state.transfer(a,b,399)&&!state.transfer(b,c,400)&&g.deadline()==400,"last tick");
        ok(other.ownership().holds(a)&&!other.ownership().transfer(a,b,400),"isolation/deadline");
        g.tick(400,Map.of(),fx);
        ok(state.expired(b),"recipient expired");
        other.quit(a,399);
        var replacement=other.ownership().holders().iterator().next();
        ok(!a.equals(replacement)&&other.deadline()==400&&!other.alive(a),"reassign");
        other.tick(400,Map.of(),fx);
        ok(other.ownership().expired(replacement)&&!other.alive(a),"inherit");
        var duel=new Game(pack,seats(2),0,24);
        var d=duel.ownership();
        UUID x=seats(2).get(0),y=seats(2).get(1);
        if(d.holds(y)){UUID tmp=x;x=y;y=tmp;}
        ok(d.transfer(x,y,1)&&!d.transfer(y,x,15)&&d.transfer(y,x,16),"duel immunity");
        duel.quit(x,17);
        duel.tick(17,Map.of(),fx);
        ok(duel.done()&&y.equals(duel.winner())&&d.holders().isEmpty(),"duel leave");
    }
    static void sample(Room.Mode mode){
        var ids=new ArrayList<>(seats(16));
        int[] hits=new int[16];
        for(int seed=0;seed<16000;seed++){
            Collections.rotate(ids,1);
            var state=new Ownership(mode.ownership(),ids,0,seed);
            for(var id:state.holders())hits[(int)id.getLeastSignificantBits()-1]++;
        }
        int expected=mode.id().equals("multiple")?3000:1000;
        for(int h:hits)ok(Math.abs(h-expected)<expected*0.15,"draw imbalance");
        System.out.println(mode.id()+" first draws "+Arrays.stream(hits).summaryStatistics());
    }
    static void collisions(Room.Mode mode){
        var game=new Game(pack,seats(11),0,792,mode);
        var s=game.ownership();
        var owners=List.copyOf(s.holders());
        var target=seats(11).stream().filter(id->!s.holds(id)).findFirst().orElseThrow();
        ok(!s.transfer(owners.get(0),owners.get(2),1),"existing owner");
        ok(s.transfer(owners.get(0),target,1)&&!s.transfer(owners.get(1),target,1),"conflict");
        ok(!s.transfer(owners.get(1),owners.get(0),30)&&s.transfer(owners.get(1),owners.get(0),31),"global immunity");
        ok(s.holders().size()==3&&game.deadline()==400,"shared timer");
        for(var id:seats(11)){
            game.quit(id,32);
            long left=seats(11).stream().filter(game::alive).count();
            ok(s.holders().size()==Math.min(3,Math.max(0,left-1)),"recipient reserve");
        }
        game.tick(32,Map.of(),fx);
        ok(game.done()&&game.winner()==null,"draw");
        var eye=new Vec3(0,1.6,0);
        var dir=new Vec3(1,0,0);
        var ray=new Contact.Ray(eye,dir,25,Double.POSITIVE_INFINITY);
        ray.consider(1,new AABB(2.5000005,0,-0.3,3.1,1.8,0.3));
        ok(!ray.matches(1),"over range");
        var edge=new AABB(2.5,0,-0.3,3.1,1.8,0.3);
        ray.consider(2,edge);
        ray.consider(3,edge);
        ok(ray.matches(2),"inclusive range and tie");
        ray.consider(4,new AABB(1,0,-0.3,1.6,1.8,0.3));
        ok(ray.matches(4),"first hit");
        var wall=new Contact.Ray(eye,dir,25,4);
        wall.consider(2,edge);
        ok(!wall.matches(2),"wall");
    }
    public static void main(String[] args){
        var loader=new Packs(Path.of("."));
        String result=loader.reload();
        pack=loader.all().get("hotpotato");
        ok(loader.all().size()==4&&pack!=null&&pack.hash().equalsIgnoreCase("06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD"),result);
        var modes=Room.modes(pack);
        ok(modes.stream().map(Room.Mode::id).toList().equals(List.of("classic","mystery","multiple","speed")),"modes");
        for(var mode:modes){
            for(int n=2;n<=16;n++)for(int seed=0;seed<8;seed++)run(mode,n,seed);
            System.out.println("PASS "+mode.id()+" 120 full matches");
        }
        passes();
        sample(modes.get(0));
        sample(modes.get(2));
        collisions(modes.get(2));
        System.out.println("PASS four ZIPs, handoff, overlap, expiry, leave, duel, isolation");
    }
}
