package io.github.jiaotianjian67.smallgame;

import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.Positive.ok;

/** Deterministic moving hitboxes. Frame age is synthetic, never a measured round trip. */
final class Tracks {
    record Frame(Vec3 eye,AABB box) {}
    static Frame frame(int path,double t,int sign) {
        double forward=.12*t, x=3, z=0;
        switch(path){
            case 0 -> z=sign*.28*t;
            case 1 -> {
                x=3*Math.cos(.09*t);
                z=sign*3*Math.sin(.09*t);
            }
            case 2 -> {
                forward=.27*t;
                x=3-.22*t;
                z=sign*.16*t;
            }
            case 3 -> z=sign*.28*(1-Math.abs(t-1));
            default -> throw new IllegalArgumentException();
        }
        return new Frame(new Vec3(forward,1.62,0),new AABB(x-.3,0,z-.3,x+.3,1.8,z+.3));
    }
    static boolean direct(Frame sample,Vec3 look){
        var ray=new Contact.Ray(sample.eye(),look,40,Double.POSITIVE_INFINITY);
        ray.consider(2,sample.box());
        return ray.matches(2);
    }
    static void baseline(){
        String[] names={"cross","circle","approach","reverse"};
        for(int age=0;age<=3;age++)for(int path=0;path<4;path++){
            int accepted=0;
            for(int sign:new int[]{-1,1})for(int offset=-25;offset<=25;offset++){
                var look=new Vec3(3,0,offset/100.0);
                ok(direct(frame(path,0,sign),look),"initial hit");
                if(direct(frame(path,age,sign),look))accepted++;
            }
            System.out.println("current-frame ray "+names[path]+" age="+age+" hit="+accepted+"/102");
            if(age==0)ok(accepted==102,"synchronous");
        }
    }
}
