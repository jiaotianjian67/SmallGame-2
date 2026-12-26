package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.util.HashSet;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class ArenaGeometry {
    private ArenaGeometry(){}

    static int side(JsonObject arena,int players){
        return stepValue(arena,"sizeSteps","size",players,arena.get("size").getAsInt());
    }
    private static int stepValue(JsonObject arena,String table,String value,int players,int fallback){
        if(arena.has(table))for(var raw:arena.getAsJsonArray(table)){
            var step=raw.getAsJsonObject();
            if(players<step.get("from").getAsInt())break;
            fallback=step.get(value).getAsInt();
        }
        return fallback;
    }
    static int safeCount(int cells,int reference,int side,int colors){
        if(reference==0||reference==side)return cells;
        int tiles=(side+4)/5;
        return Math.clamp(Math.round((double)cells*side*side/(reference*reference)),tiles*tiles,side*side/colors);
    }
    static int radius(JsonObject arena,int total){
        if(!arena.has("radiusSteps"))return arena.has("radius")?arena.get("radius").getAsInt():0;
        int result=stepValue(arena,"radiusSteps","radius",total,0);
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
        if(board.islandBoundary()>0)return Math.hypot(dx,dz)<=board.islandBoundary();
        if(board.masked())return FloorMask.inside(board.footprint(),board.size()/2,(int)Math.floor(x),(int)Math.floor(z));
        if(board.radius()==0)return Math.max(Math.abs(dx),Math.abs(dz))<=board.size()*.5;
        int limit=limit(board);
        return dx*dx+dz*dz<=limit*limit;
    }
    static int limit(Board b){return b.radius()+b.outerMargin()-b.innerMargin();}
    static int playRadius(Board b){return b.radius()-Math.max(0,b.innerMargin()-1);}
    static boolean rail(int x,int z,int r){
        return !tile(x,z,r)&&(tile(x+1,z,r)||tile(x-1,z,r)||tile(x,z+1,r)||tile(x,z-1,r));
    }
    // One column, from y=4 downwards. Skip only a contiguous prefix with no
    // clearance reads. The four upper rail cells still require their own checks.
    static int marginSkip(Board b,int x,int z,int limit,int height,int offset){
        if(!tile(x,z,limit))return height-offset;
        if(!CoverPlan.inside(b.footprint(),b.radius(),x,z))return 0;
        if(offset<4&&b.innerMargin()>0&&rail(x,z,playRadius(b)))return 0;
        int bottom=height-8+(b.underlay().isEmpty()?0:1);
        return Math.max(0,5+bottom-offset);
    }
    static boolean supported(Board b,double x,double z){
        if(b.innerMargin()==0)return inside(b,x,z);
        return tile((int)Math.floor(x),(int)Math.floor(z),playRadius(b));
    }
    // A centre within radius-1 always has a supporting tile: rounding moves
    // the point by at most sqrt(0.5) blocks. Preserve height during a jump.
    static Foot inset(Board board,double x,double y,double z){
        if(board.innerMargin()==0)throw new IllegalArgumentException("未启用内界");
        double dx=x-.5,dz=z-.5;
        if(!inside(board,x,z)){
            double scale=(limit(board)-.25)/Math.hypot(dx,dz);
            x=.5+dx*scale;
            z=.5+dz*scale;
        }
        return new Foot(x,Math.max(1,y),z,y<=1);
    }
    static Pos spawn(Board board,int index,int total) {
        if(!board.starts().isEmpty()){
            if(total>board.starts().size())throw new IllegalArgumentException("封闭场地出生点不足");
            return board.starts().get(index*board.starts().size()/total);
        }
        if(total>16&&board.radius()>0&&CoverPlan.special(board.footprint())){
            int hole=CoverPlan.refill(board.footprint());
            // The refill domain contains empty columns reserved for future snow.
            int count=board.cells().size()-(hole==0?0:count(hole));
            if(count<total)throw new IllegalArgumentException("轮廓出生点不足");
            int target=index*count/total;
            for(var p:board.cells().keySet()){
                if(hole>0&&CoverPlan.distance(p)<=hole*hole)continue;
                if(target--==0)return p;
            }
            throw new IllegalArgumentException("轮廓出生位置越界");
        }
        if(board.masked()&&total>16){
            if(total>board.cells().size())throw new IllegalArgumentException("轮廓出生点不足");
            int target=index*board.cells().size()/total;
            for(var cell:board.cells().keySet())if(target--==0)return cell;
            throw new IllegalArgumentException("轮廓出生位置越界");
        }
        var p=spawn(board.size(),index,total,board.innerMargin());
        if(board.masked()&&!board.cells().containsKey(p))
            throw new IllegalArgumentException("出生位置超出轮廓");
        return p;
    }
    private static Pos spawn(int size,int index,int total,int innerMargin){
        if(total>16){
            int radius=size/2-innerMargin;
            int cells=count(radius);
            // Spread the roster over the validated disk in a deterministic order.
            int target=(index*cells)/total;
            for(int z=-radius;z<=radius;z++){
                int half=(int)Math.sqrt(radius*radius-z*z);
                if(target<=2*half)return new Pos(target-half,0,z);
                target-=2*half+1;
            }
            throw new IllegalArgumentException("出生位置越界");
        }
        double angle=2*Math.PI*index/total;
        int distance=size/3;
        if(innerMargin>0)distance=Math.min(distance,size/2-innerMargin-1);
        return new Pos((int)Math.round(distance*Math.cos(angle)),0,(int)Math.round(distance*Math.sin(angle)));
    }
    static void validateSpawns(int size,int total){
        validateSpawns(size,total,0);
    }
    static void validateSpawns(int size,int total,int innerMargin){
        Schema.check(innerMargin>=0&&innerMargin<=2&&(innerMargin==0||size/2>=6),"内界圆场半径至少为 6");
        var used=new HashSet<Pos>();
        for(int i=0;i<total;i++){
            var pos=spawn(size,i,total,innerMargin);
            Schema.check(tile(pos.x(),pos.z(),size/2-innerMargin)&&used.add(pos),"场地落点重叠或越界，人数 "+total);
        }
    }
    static void validateHeight(boolean circle,int layers,int spacing){
        if(spacing<4||spacing>7||(layers-1L)*spacing>(circle?114:90))
            throw new IllegalArgumentException("arena.spacing 应为 4–7，层顶总跨度不得超过圆场 114 格或方场 90 格");
    }
    static void validate(Board board) {
        validateHeight(board.radius()!=0,board.layers(),board.spacing());
        if(board.footprint().equals("template")){
            if(board.starts().isEmpty()||board.layers()!=1||!board.cells().isEmpty())throw new IllegalArgumentException("副本布局无效");
            return;
        }
        if(board.masked()){
            int s=board.size(),r=s/2;
            if(board.outerMargin()!=0||board.innerMargin()!=0||s<19||s>37||s%2==0||board.layers()!=1||!board.underlay().isEmpty()||!board.starts().isEmpty())
                throw new IllegalArgumentException("非法图案轮廓");
            int count=0;
            for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++)if(FloorMask.inside(board.footprint(),r,x,z)){
                if(!board.cells().containsKey(new Pos(x,0,z)))throw new IllegalArgumentException("轮廓缺格");
                count++;
            }
            if(count!=board.cells().size())throw new IllegalArgumentException("轮廓多格");
            return;
        }
        if(board.islandBoundary()!=0){
            if(board.islandBoundary()<19 || board.islandBoundary()>37 || (!board.pillars()&&board.size()!=2*(board.islandBoundary()-11)+1)
                    || board.radius()!=0 || board.layers()!=1 || !board.underlay().isEmpty()
                    || board.starts().isEmpty() || board.starts().size()>(board.pillars()?32:16) || board.cells().size()>(board.pillars()?640:2961)
                    || !board.cells().keySet().containsAll(board.starts()))
                throw new IllegalArgumentException("柱体场地越界");
            return;
        }
        if(perimeter(board)){
            int radius=board.radius();
            if(board.layers()!=1||!board.underlay().isEmpty()||board.size()%2==0||board.size()<11||
                (radius==0?board.size()>45:radius>25||radius!=board.size()/2)||
                board.cells().size()!=(radius==0?board.size()*board.size():count(radius))||
                board.starts().size()>32||!board.cells().keySet().containsAll(board.starts()))
                throw new IllegalArgumentException("外围出生场地非法");
            return;
        }
        if(!board.starts().isEmpty()){
            if(board.layers()!=1 || board.size()<9 || board.size()>63 || board.size()%2==0
                    || board.radius()!=0 || board.outerMargin()!=0 || board.innerMargin()!=0 || !board.underlay().isEmpty()
                    || board.cells().size()>6144 || board.starts().size()>32
                    || !board.cells().keySet().containsAll(board.starts()))
                throw new IllegalArgumentException("封闭场地规模越界");
            return;
        }
        if(board.radius()>0&&CoverPlan.special(board.footprint())){
            int r=board.radius();
            if(r<36||r>51||board.size()!=2*r+1||board.layers()!=1||!board.underlay().equals("minecraft:snow_block")
                    ||board.innerMargin()!=0||board.outerMargin()<0||board.outerMargin()>6)throw new IllegalArgumentException("覆盖轮廓越界");
            int cells=0;
            for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)if(CoverPlan.inside(board.footprint(),r,x,z)){
                if(!board.cells().containsKey(new Pos(x,0,z)))throw new IllegalArgumentException("覆盖轮廓缺格");
                cells++;
            }
            if(board.cells().size()!=cells)throw new IllegalArgumentException("覆盖轮廓多格");
            return;
        }
        boolean circle=board.radius()!=0;
        if(board.innerMargin()!=0 && (board.innerMargin()<1 || board.innerMargin()>2 || board.radius()<6
                || board.outerMargin()!=0 || board.layers()!=1))
            throw new IllegalArgumentException("内界仅支持半径至少 6 的单层无外扩圆场");
        int maxRadius=board.layers()!=1?16:"minecraft:snow_block".equals(board.underlay())?51:
            board.underlay().isEmpty()&&board.innerMargin()==0&&board.outerMargin()==0?20:17;
        if (board.size()<9 || board.size()%2==0 || board.layers()<1
                || (circle ? board.radius()<4 || board.radius()>maxRadius || board.size()!=2*board.radius()+1
                        || board.outerMargin()<0 || board.outerMargin()>6 || board.layers()>20
                        : board.size()>25 || board.layers()>16 || board.outerMargin()!=0)
                || board.cells().size()!=(circle?count(board.radius()):board.size()*board.size())*board.layers())
            throw new IllegalArgumentException("场地规模越界");
    }
    static boolean perimeter(Board board){return board.perimeter();}
    static boolean contains(Board board,Pos p) {
        if(board.pillars())return (p.y()>=-19&&p.y()<=0)
            &&Math.hypot(p.x(),p.z())<=30&&board.cells().containsKey(p);
        if(board.masked()||board.radius()>0&&CoverPlan.special(board.footprint()))return board.cells().containsKey(p);
        int half=board.size()/2;
        if(!board.perimeter()&&!board.starts().isEmpty())return p.x()>=-half && p.x()<=half && p.z()>=-half && p.z()<=half
                && (board.islandBoundary()>0?p.y()>=-19 && p.y()<=0:p.y()>=0 && (p.y()<=6 || p.y()>=30 && p.y()<=50 && board.starts().getFirst().y()==p.y())) && board.cells().containsKey(p);
        return p.x()>=-half && p.x()<=half && p.z()>=-half && p.z()<=half
            && p.y()<=0 && p.y()>=-(board.layers()-1)*board.spacing() && p.y()%board.spacing()==0
            && (board.radius()==0 || tile(p.x(),p.z(),board.radius()));
    }
}
