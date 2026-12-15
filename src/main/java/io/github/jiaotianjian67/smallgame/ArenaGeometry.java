package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.HashSet;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class ArenaGeometry {
    private ArenaGeometry(){}

    static int radius(JsonObject arena,int total){
        if(!arena.has("radiusSteps"))return arena.has("radius")?arena.get("radius").getAsInt():0;
        int result=0;
        for(var raw:arena.getAsJsonArray("radiusSteps")){
            var step=raw.getAsJsonObject();
            if(step.get("from").getAsInt()>total)break;
            result=step.get("radius").getAsInt();
        }
        Schema.check(result>0,"半径表未覆盖开局人数");
        return result;
    }

    static boolean tile(int x,int z,int radius) {
        return x*x+z*z<=radius*radius;
    }
    static int count(int radius) {
        int n=0;
        for(int z=-radius;z<=radius;z++)for(int x=-radius;x<=radius;x++)if(tile(x,z,radius))n++;
        return n;
    }
    // Coordinates use Foot's origin, at the low corner of the centre block.
    static boolean inside(Board board,double x,double z) {
        double dx=x-.5, dz=z-.5;
        if(board.radius()==0)return Math.max(Math.abs(dx),Math.abs(dz))<=board.size()*.5;
        int limit=board.radius()+board.outerMargin();
        return dx*dx+dz*dz<=limit*limit;
    }
    static Pos spawn(Board board,int index,int total) {
        return spawn(board.size(),index,total);
    }
    private static Pos spawn(int size,int index,int total){
        double angle=2*Math.PI*index/total;
        int distance=size/3;
        return new Pos((int)Math.round(distance*Math.cos(angle)),0,(int)Math.round(distance*Math.sin(angle)));
    }
    static void validateSpawns(int size,int total){
        var used=new HashSet<Pos>();
        for(int i=0;i<total;i++){
            var pos=spawn(size,i,total);
            Schema.check(tile(pos.x(),pos.z(),size/2)&&used.add(pos),"场地落点重叠或越界，人数 "+total);
        }
    }
    static void validate(Board board) {
        boolean circle=board.radius()!=0;
        if (board.size()<9 || board.size()%2==0 || board.layers()<1 || board.spacing()<4 || board.spacing()>6
                || (circle ? board.radius()<4 || board.radius()>(board.layers()==1?17:16) || board.size()!=2*board.radius()+1
                        || board.outerMargin()<0 || board.outerMargin()>6 || board.layers()>20
                        : board.size()>25 || board.layers()>16 || board.outerMargin()!=0)
                || board.cells().size()!=(circle?count(board.radius()):board.size()*board.size())*board.layers())
            throw new IllegalArgumentException("场地规模越界");
    }
    static boolean contains(Board board,Pos p) {
        int half=board.size()/2;
        return p.x()>=-half && p.x()<=half && p.z()>=-half && p.z()<=half
            && p.y()<=0 && p.y()>=-(board.layers()-1)*board.spacing() && p.y()%board.spacing()==0
            && (board.radius()==0 || tile(p.x(),p.z(),board.radius()));
    }
}
