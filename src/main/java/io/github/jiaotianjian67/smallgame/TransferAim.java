package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.*;

/** Immutable positions from one server tick. No ownership or timers are rewound. */
final class TransferAim {
    record Body(int entity,Vec3 eye,Vec3 look,AABB box){}
    record Frame(long tick,int round,Map<UUID,Body> bodies){}
    record Hit(UUID id,String kind,double cosine,double distance){}

    static int window(int latency,int limit){
        return Math.min(limit,Math.max(0,latency+49)/50);
    }

    // Check the physical box, including for an inflated hit or a historical match.
    static Vec3 closest(AABB box,Vec3 p){
        return new Vec3(Math.clamp(p.x,box.minX,box.maxX),Math.clamp(p.y,box.minY,box.maxY),
            Math.clamp(p.z,box.minZ,box.maxZ));
    }

    static String blocked(Frame frame,Body source,Body target,Vec3 point,double reach,BiPredicate<Vec3,Vec3> wall){
        Vec3 eye=source.eye,delta=point.subtract(eye);
        double distance=delta.lengthSqr();
        if(distance>reach*reach+1e-10)return "距离过远";
        if(distance>1e-10&&delta.dot(source.look)<=0)return "目标不在前方";
        if(wall.test(eye,point))return "存在遮挡";
        for(var other:frame.bodies.values()){
            if(other==source||other==target)continue;
            var hit=MatchItems.contact(other.box,eye,point);
            if(hit.isPresent()&&eye.distanceToSqr(hit.get())<distance)return "存在遮挡";
        }
        return "";
    }

    static Hit aim(Frame frame,UUID from,Body source,int explicit,double reach,Ownership.Assist a,
                   BiPredicate<Vec3,Vec3> wall){
        Vec3 eye=source.eye,look=source.look.normalize(),end=eye.add(look.scale(reach+1e-6));
        // A physical hit takes precedence, even when its recipient is protected.
        // Never redirect an explicit attack through a nearer player.
        double first=Double.POSITIVE_INFINITY;
        int physical=-1;
        for(var candidate:frame.bodies.values()){
            if(candidate==source)continue;
            var intersection=MatchItems.contact(candidate.box,eye,end);
            if(intersection.isEmpty())continue;
            double d=eye.distanceToSqr(intersection.get());
            if(d<first&&d<=reach*reach+1e-10){
                first=d;
                physical=candidate.entity;
            }
        }
        Hit best=null;
        for(var entry:frame.bodies.entrySet()){
            Body b=entry.getValue();
            if(physical!=-1&&physical!=b.entity)continue;
            if(from.equals(entry.getKey())||explicit!=-1&&b.entity!=explicit)continue;
            var exact=MatchItems.contact(b.box,eye,end);
            Vec3 point;
            String kind;
            if(exact.isPresent()){
                point=exact.get();
                kind=explicit==-1?"air":"direct";
            }else{
                if(explicit!=-1){
                    if(MatchItems.contact(b.box.inflate(a.horizontal(),a.vertical(),a.horizontal()),eye,end).isEmpty())continue;
                    kind="margin";
                }else{
                    if(a.angle()==0)continue;
                    kind="air";
                }
                double depth=b.box.getCenter().subtract(eye).dot(look);
                if(depth<=0)continue;
                point=closest(b.box,eye.add(look.scale(Math.min(depth,reach))));
                if(wall.test(eye,eye.add(look.scale(eye.distanceTo(point)))))continue;
            }
            Vec3 delta=point.subtract(eye);
            double cosine=exact.isPresent()?1:look.dot(delta.normalize());
            if(explicit==-1&&cosine<Math.cos(Math.toRadians(a.angle())))continue;
            double distance=delta.lengthSqr();
            if(best!=null&&(cosine<best.cosine||cosine==best.cosine&&distance>=best.distance))continue;
            if(!blocked(frame,source,b,point,reach,wall).isEmpty())continue;
            best=new Hit(entry.getKey(),kind,cosine,distance);
        }
        return best;
    }
}
