package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.TransferAim.*;
import static io.github.jiaotianjian67.smallgame.Positive.ok;

/** Synthetic frames, actual core aim functions. No claim about delivery, RTT or client intent. */
final class Chase {
    static final UUID FROM=new UUID(0,1),TO=new UUID(0,2),THIRD=new UUID(0,3);
    static final BiPredicate<Vec3,Vec3> CLEAR=(x,y)->false;
    static Frame snapshot(int route,int tick,int sign,double offset){
        var f=Tracks.frame(route,tick,sign);
        var eye=f.eye();
        var look=new Vec3(3,0,offset).normalize();
        var from=new Body(1,eye,look,new AABB(eye.x-.3,0,-.3,eye.x+.3,1.8,.3));
        var to=new Body(2,f.box().getCenter(),look.scale(-1),f.box());
        return new Frame(tick,1,Map.of(FROM,from,TO,to));
    }
    public static void main(String[] args){
        var loader=new Packs(java.nio.file.Path.of("."));
        String result=loader.reload();
        var pack=loader.all().get("hotpotato");
        ok(pack!=null&&pack.hash().equalsIgnoreCase("E6CD30CBCFCC818FB0A2B1C47951DD927AA52CB6C257E23062F500B6DE130962"),result);
        for(var m:Room.modes(pack)){
            var game=new Game(pack,Positive.seats(3),0,7,m);
            System.out.println("Testing "+m.id());
            run(game.ownership().assist);
        }
    }
    static void run(Ownership.Assist cfg){
        ok(cfg!=null&&!cfg.overlapLock()&&cfg.feedbackTicks()==12&&cfg.angle()==8
            &&cfg.horizontal()==.25&&cfg.vertical()==.15&&cfg.rewind()==3,"contract");
        for(int age=0;age<=3;age++){
            int direct=0,assisted=0,recovered=0;
            int bound=window(age*50,cfg.rewind());
            ok(bound==age&&window(500,cfg.rewind())==3,"window");
            for(int route=0;route<4;route++)for(int sign:new int[]{-1,1})for(int off=-25;off<=25;off++){
                var frame=snapshot(route,age,sign,off/100d);
                var src=frame.bodies().get(FROM);
                if(Tracks.direct(Tracks.frame(route,age,sign),src.look()))direct++;
                var hit=aim(frame,FROM,src,2,4,cfg,CLEAR);
                if(hit!=null)assisted++;
                // Replay complete pairs only. All frames here have a single visible in-range target.
                for(int back=1;hit==null&&back<=bound;back++){
                    var old=snapshot(route,age-back,sign,off/100d);
                    hit=aim(old,FROM,old.bodies().get(FROM),2,4,cfg,CLEAR);
                }
                if(hit!=null&&TO.equals(hit.id()))recovered++;
            }
            ok(recovered==408&&assisted>=direct,"legal paths");
            System.out.println("synthetic age="+age+" direct="+direct+" margin="+assisted+" with history="+recovered+"/408");
        }
        var base=snapshot(0,0,1,0);
        var source=base.bodies().get(FROM);
        for(double[] row:new double[][]{{3,.6,1},{3,.9,0},{4.301,0,0},{-2,0,0}}){
            double x=row[0],z=row[1];
            var target=new Body(2,new Vec3(x,1.62,z),source.look(),new AABB(x-.3,0,z-.3,x+.3,1.8,z+.3));
            var frame=new Frame(1,1,Map.of(FROM,source,TO,target));
            ok((aim(frame,FROM,source,-1,4,cfg,CLEAR)!=null)==(row[2]==1),"angle/range");
            ok(aim(frame,FROM,source,-1,4,cfg,(a,b)->true)==null,"wall");
        }
        var front=new Body(3,new Vec3(1,1.62,0),source.look(),new AABB(.7,0,-.3,1.3,1.8,.3));
        var crowd=new Frame(1,1,Map.of(FROM,source,TO,base.bodies().get(TO),THIRD,front));
        ok(aim(crowd,FROM,source,2,4,cfg,CLEAR)==null,"occluded explicit");
        ok(aim(crowd,FROM,source,-1,4,cfg,CLEAR).id().equals(THIRD),"front first");
        var contact=new Contact();
        contact.swing(FROM,1);
        contact.block(FROM,1);
        contact.swing(FROM,1);
        ok(contact.drain().isEmpty(),"duplicate or interaction");
        contact.swing(FROM,4);
        contact.swing(FROM,4);
        ok(contact.drain().equals(List.of(FROM))&&contact.drain().isEmpty(),"one intent");
        System.out.println("PASS near miss, range, wall, behind, crowd and swing suppression");
    }
}
