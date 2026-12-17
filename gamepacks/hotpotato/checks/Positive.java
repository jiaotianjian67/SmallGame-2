package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.Api.*;

public class Positive {
    static Pack pack;
    static int range=25;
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
        ok(state.speedPercent()==10&&state.rangeTenths()==range&&state.item().equals("minecraft:baked_potato"),"holder");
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
    static void passes(boolean instant){
        var ids=seats(4);
        Game g=new Game(pack,ids,0,23),other=new Game(pack,ids,0,23);
        var state=g.ownership();
        UUID a=state.holders().iterator().next();
        var free=ids.stream().filter(id->!state.holds(id)).toList();
        UUID b=free.get(0),c=free.get(1);
        var contact=new Contact();
        ok(contact.first(a,1)&&!contact.first(a,1),"duplicate");
        ok(contact.handoff(state,a,b,1,true),"pass");
        ok(!state.transfer(b,c,1)&&state.transferable(b,2)==instant&&state.transferable(b,10)==instant&&state.transferable(b,11),"cooldown");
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
        var ray=new Contact.Ray(eye,dir,range,Double.POSITIVE_INFINITY);
        ray.consider(1,new AABB(range/10.0+.001,0,-0.3,range/10.0+.6,1.8,0.3));
        ok(!ray.matches(1),"over range");
        var edge=new AABB(range/10.0,0,-0.3,range/10.0+.6,1.8,0.3);
        ray.consider(2,edge);
        ray.consider(3,edge);
        ok(ray.matches(2),"inclusive range and tie");
        ray.consider(4,new AABB(1,0,-0.3,1.6,1.8,0.3));
        ok(ray.matches(4),"first hit");
        var wall=new Contact.Ray(eye,dir,range,4);
        wall.consider(2,edge);
        ok(!wall.matches(2),"wall");
    }
    static void delay(Game game,boolean instant){
        var s=game.ownership();
        UUID a=s.holders().iterator().next();
        var free=seats(3).stream().filter(x->!s.holds(x)).toList();
        UUID b=free.get(0),c=free.get(1);
        var contact=new Contact();
        long due=game.deadline();
        ok(contact.handoff(s,a,b,1,false)&&!contact.handoff(s,b,c,1,false),"same tick");
        if(instant)ok(contact.handoff(s,b,c,2,false),"next tick");
        else ok(!contact.handoff(s,b,c,10,false)&&contact.handoff(s,b,c,11,false),"buffer");
        ok(!contact.handoff(s,c,a,30,false)&&contact.handoff(s,c,a,31,false)&&game.deadline()==due,"immunity");
    }
    public static void main(String[] args)throws Exception{
        boolean reach=args.length==3;
        if(reach)range=args[2].equals("reach")?30:40;
        var loader=new Packs(Path.of("."));
        String result=loader.reload();
        pack=loader.all().get("hotpotato");
        ok(loader.all().size()==4&&pack!=null&&pack.hash().equalsIgnoreCase(reach?"A8E22AC545B88FFBDBF6FC1B1E9BE3B7C4AD839195BE468ED41DD7F99E3AE7CD":"06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD"),result);
        boolean candidate=args.length>=2;
        var path=Path.of("packs/hotpotato.zip");
        var oldGame=new Game(pack,seats(3),0,1);
        String prior=pack.hash();
        if(candidate){
            Files.copy(Path.of(args[0]),path,StandardCopyOption.REPLACE_EXISTING);
            String response=loader.reload();
            pack=loader.all().get("hotpotato");
            if(reach&&args[2].equals("unsupported")){
                ok(response.contains("rules:holder_reach")&&pack.hash().equals(prior),response);
                Files.copy(Path.of(args[1]),path,StandardCopyOption.REPLACE_EXISTING);
                loader.reload();
                ok(loader.all().size()==4&&loader.all().get("hotpotato").hash().equals(prior),"restore");
                System.out.println("PASS old core rejected rules:holder_reach and retained 1.1.0");
                return;
            }
            ok(loader.all().size()==4&&pack.hash().equalsIgnoreCase(range==40?"D72F8616839F47167738F94DAB013DB76AED3FCABD6BEF2BC86B29EE577C0AA4":reach?"448FA17211D7194643E8E04562FF780311410CB78A242EDFD3BA6A50E1D8B8C5":"A8E22AC545B88FFBDBF6FC1B1E9BE3B7C4AD839195BE468ED41DD7F99E3AE7CD"),response);
        }
        delay(oldGame,reach);
        ok(oldGame.ownership().rangeTenths()==25,"old range");
        delay(new Game(pack,seats(3),0,1),candidate);
        var modes=Room.modes(pack);
        ok(modes.stream().map(Room.Mode::id).toList().equals(candidate?List.of("classic","mystery","multiple","speed","buffered"):List.of("classic","mystery","multiple","speed")),"modes");
        for(var mode:modes){
            var owner=new Game(pack,seats(3),0,1,mode).ownership();
            for(double d:new double[]{2.5,2.51,3,3.001,3.01,3.99,4,4.001}){
                var ray=new Contact.Ray(new Vec3(0,1.6,0),new Vec3(1,0,0),owner.rangeTenths(),Double.POSITIVE_INFINITY);
                ray.consider(1,new AABB(d,0,-.3,d+.6,1.8,.3));
                ok(ray.matches(1)==(d<=range/10.0),mode.id()+" reach "+d);
            }
            for(int seed=0;seed<64;seed++)
                delay(new Game(pack,seats(3),0,seed,mode),candidate&&mode.id().equals("classic"));
            for(int n=2;n<=16;n++)for(int seed=0;seed<8;seed++)run(mode,n,seed);
            System.out.println("PASS "+mode.id()+" 120 full matches");
        }
        passes(candidate);
        sample(modes.get(0));
        sample(modes.get(2));
        collisions(modes.get(2));
        if(candidate){
            var running=new Game(pack,seats(3),0,1);
            Files.copy(Path.of(args[1]),path,StandardCopyOption.REPLACE_EXISTING);
            loader.reload();
            var restored=loader.all().get("hotpotato");
            ok(loader.all().size()==4&&prior.equals(restored.hash()),"restore");
            delay(running,true);
            delay(new Game(restored,seats(3),0,1),reach);
            ok(running.ownership().rangeTenths()==range&&new Game(restored,seats(3),0,1).ownership().rangeTenths()==25,"range rollback");
            System.out.println("PASS reload, old/new match isolation and rollback");
        }
        System.out.println("PASS four ZIPs, handoff, overlap, expiry, leave, duel, isolation");
    }
}
