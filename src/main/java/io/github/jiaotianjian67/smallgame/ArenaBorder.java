package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/** Server-owned scenery. All coordinates are relative to the live board centre. */
final class ArenaBorder {
    static final int MAX=8192;
    record Shape(int side,int radius,int layers,int spacing,int margin,String footprint){
        Shape(int side,int radius,int layers,int spacing,int margin){
            this(side,radius,layers,spacing,margin,radius>0?"circle":"square");
        }
        Shape{
            if(!FloorMask.TYPES.contains(footprint)&&!CoverPlan.special(footprint)||radius>0&&!footprint.equals("circle")&&!CoverPlan.special(footprint)||side<3||side>129||(side&1)==0||radius<0||radius>0&&side!=radius*2+1
                    ||layers<1||layers>(radius>0?20:16)||spacing<1||spacing>64||margin<0||margin>24)
                throw new IllegalArgumentException("包边尺寸或层距无效");
        }
        static Shape of(Api.Board b){
            int r=Math.max(b.radius(),b.islandBoundary());
            return new Shape(r==0?b.size():2*r+1,r,b.layers(),Math.max(1,b.spacing()),b.outerMargin(),b.footprint());
        }
        boolean round(){return radius>0;}
        int guard(){return side/2+margin+2;}
        String key(){return footprint+"."+side+"."+layers;}
    }
    static Properties read(Path path)throws IOException{
        var p=new Properties();
        if(Files.notExists(path))return p;
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>65536)
            throw new IOException("包边配置文件异常");
        try(var in=Files.newBufferedReader(path,StandardCharsets.UTF_8)){p.load(in);}
        return p;
    }
    private final Shape shape;
    private final String prefix;
    private final Properties config;
    private final Map<String,Scenes.Model> models;
    private final Map<BlockPos,BlockState> result=new LinkedHashMap<>();
    private final Map<String,SceneBlocks> modules=new HashMap<>();
    private int opening;
    private String sides="";
    private ArenaBorder(Shape shape,String profile,Properties config,Map<String,Scenes.Model> models){
        this.shape=shape;prefix=profile+".";this.config=config;this.models=models;
    }
    static Map<BlockPos,BlockState> plan(Shape shape,String profile,Properties config,Map<String,Scenes.Model> models){
        var b=new ArenaBorder(shape,profile,config,models);
        switch(b.value("mode")){
            case "select"->b.select();
            case "tile"->b.tile();
            default->throw new IllegalArgumentException("包边模式缺失 "+profile);
        }
        if(b.result.isEmpty())throw new IllegalArgumentException("包边为空");
        return Collections.unmodifiableMap(b.result);
    }
    private String value(String key){return config.getProperty(prefix+key,"").trim();}
    private int number(String key,int fallback,int min,int max){
        int n=value(key).isEmpty()?fallback:Integer.parseInt(value(key));
        if(n<min||n>max)throw new IllegalArgumentException("包边参数越界 "+key);
        return n;
    }
    private SceneBlocks model(String name){
        var item=models.get(name);
        if(item==null||item.model()==null)throw new IllegalArgumentException("包边缺少有效投影 "+name);
        if(item.model().blocks().size()>MAX)throw new IllegalArgumentException("包边单图超过 8192 格");
        return (SceneBlocks)item.model().blocks();
    }
    private void add(BlockPos p,BlockState s){
        int x=p.getX(),z=p.getZ(),g=shape.guard();
        boolean inside=shape.round()?CoverPlan.outer(shape.footprint(),g,x,z):FloorMask.inside(shape.footprint(),g,x,z);
        if(inside||Math.abs(x)>128||Math.abs(z)>128||p.getY()>80||p.getY()< -160)
            throw new IllegalArgumentException("包边侵入赛场或越界 "+p.toShortString());
        if(opening>0&&p.getY()<=2){
            for(int i=0;i<4;i++)if(gateSide(i)){
                var q=p.rotate(Rotation.values()[(4-i)%4]);
                if(q.getZ()<0&&Math.abs(q.getX())<=opening/2)
                    for(int layer=0;layer<shape.layers();layer++){
                        int y=p.getY()+layer*shape.spacing();
                        if(y>=0&&y<=2)throw new IllegalArgumentException("入口净空冲突");
                    }
            }
        }
        if(s.isRandomlyTicking()||s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
            throw new IllegalArgumentException("包边不接受随机变化或重力方块 "+s.getBlock());
        if(result.putIfAbsent(p,s)!=null)throw new IllegalArgumentException("包边重叠 "+p.toShortString());
        if(result.size()>MAX)throw new IllegalArgumentException("包边总量超过 8192 格");
    }
    static int clear(Deque<BlockPos> trim,Map<BlockPos,BlockState> plan,int budget,
                     java.util.function.Function<BlockPos,BlockState> read,java.util.function.Consumer<BlockPos> erase,
                     java.util.function.Consumer<BlockPos> conflict){
        while(budget>0&&!trim.isEmpty()){
            var relative=trim.getLast();var actual=read.apply(relative);
            if(actual==plan.get(relative))erase.accept(relative);
            else if(!actual.isAir())conflict.accept(relative);
            trim.removeLast();budget--;
        }
        return budget;
    }
    static String fingerprint(Map<BlockPos,BlockState> plan){
        int hash=0;
        for(var e:plan.entrySet())hash+=Long.hashCode(e.getKey().asLong())^e.getValue().toString().hashCode();
        return Integer.toHexString(hash);
    }
    private void select(){
        String key=shape.key();
        String name=value(key+"."+shape.spacing());
        if(name.isEmpty())name=value(key);
        if(name.isEmpty())throw new IllegalArgumentException("无匹配外围 "+key);
        for(var e:model(name).entrySet())add(e.getKey(),e.getValue());
    }
    // A four-connected cycle. Horizontal steps precede vertical steps in each quadrant.
    static List<BlockPos> path(int r,boolean round){
        return path(r,round?"circle":"square");
    }
    static List<BlockPos> path(int r,String type){
        var quarter=new ArrayList<BlockPos>();
        if(!type.equals("square")){
            int z=-r;
            for(int x=1;x<=r;x++){
                quarter.add(new BlockPos(x-1,0,z));
                int next=switch(type){
                    case "diamond" -> x-r;
                    case "octagon" -> x==r?0:Math.max(-r,x-(int)Math.round(Math.sqrt(2)*r));
                    default -> -(int)Math.ceil(Math.sqrt(r*r-x*x));
                };
                while(z<next)quarter.add(new BlockPos(x,0,z++));
            }
        }else{
            for(int x=0;x<r;x++)quarter.add(new BlockPos(x,0,-r));
            for(int z=-r;z<0;z++)quarter.add(new BlockPos(r,0,z));
        }
        var out=new ArrayList<BlockPos>();
        for(var rot:Rotation.values())for(var p:quarter)out.add(p.rotate(rot));
        return out;
    }
    static List<BlockPos> coverPath(int radius,String name){
        var quarter=new ArrayList<BlockPos>();
        int z=-radius;
        for(int x=1;x<=radius;x++){
            quarter.add(new BlockPos(x-1,0,z));
            while(z<0&&(x==radius||!CoverPlan.outer(name,radius,x,z)))quarter.add(new BlockPos(x,0,z++));
        }
        var result=new ArrayList<BlockPos>();
        for(var turn:Rotation.values())for(var p:quarter)result.add(p.rotate(turn));
        return result;
    }
    static int direction(BlockPos a,BlockPos b){
        return a.getX()<b.getX()?0:a.getZ()<b.getZ()?1:a.getX()>b.getX()?2:3;
    }
    private boolean gateSide(int i){return sides.indexOf("NESW".charAt(i))>=0;}
    private SceneBlocks module(String role,int width){
        return modules.computeIfAbsent(role,k->{
            var m=model(value(k));
            var seam=new boolean[width];
            for(var p:m.keySet()){
                int x=p.getX(),y=p.getY(),z=p.getZ();
                if(x<0||x>=width||z>0||z< -16||y<0||y>32||shape.layers()>1&&y>=shape.spacing())
                    throw new IllegalArgumentException("包边模块越界 "+k);
                if(z==0&&y==0)seam[x]=true;
            }
            if(!k.equals("gate"))for(boolean hit:seam)if(!hit)
                throw new IllegalArgumentException("包边模块底边缺格 "+k);
            return m;
        });
    }
    private void emit(String key,int width,BlockPos start,int dir){
        var module=module(key,width);
        var rot=Rotation.values()[dir];
        for(int i=0;i<module.size();i++){
            var at=start.offset(module.pos(i).rotate(rot));
            var state=module.state(i).rotate(rot);
            for(int layer=0;layer<shape.layers();layer++)add(at.below(layer*shape.spacing()),state);
        }
    }
    private void tile(){
        int r=shape.guard()+number("gap",1,1,16);
        int width=number("width",1,1,16);
        int every=number("every",4,1,64);
        sides=value("sides").toUpperCase(Locale.ROOT);
        opening=number("opening",sides.isEmpty()?0:3,0,15);
        if(!sides.matches("[NESW]*")||opening>0&&(opening%2==0||sides.isEmpty())||opening==0&&!sides.isEmpty())
            throw new IllegalArgumentException("入口需 NESW 方位与奇数宽度");
        var path=shape.round()&&CoverPlan.special(shape.footprint())?coverPath(r,shape.footprint()):path(r,shape.footprint());
        int n=path.size();
        boolean[] used=new boolean[n];
        int[] dir=new int[n];
        for(int i=0;i<n;i++)dir[i]=direction(path.get(i),path.get((i+1)%n));
        for(int i=0;i<4;i++)if(gateSide(i)){
            int start=Math.floorMod(i*n/4-opening/2,n);
            for(int j=0;j<opening;j++){
                int at=(start+j)%n;
                if(dir[at]!=i||dir[(at+n-1)%n]!=i||used[at])throw new IllegalArgumentException("入口过宽");
                used[at]=true;
            }
            if(!value("gate").isEmpty())emit("gate",opening,path.get(start),i);
        }
        int begin=0;
        for(int i=0;i<n;i++){
            int prev=dir[(i+n-1)%n];
            if(dir[i]==prev)continue;
            String corner=(dir[i]+4-prev)%4==1?"corner":"inside";
            emit(value(corner).isEmpty()?width==1?"wall":"fill":corner,1,path.get(i),prev);
            used[i]=true;begin=i;
        }
        int segment=0;
        for(int k=0;k<n;){
            int i=(begin+k)%n;
            if(used[i]){k++;continue;}
            int run=1;
            while(run<width&&k+run<n&&!used[(i+run)%n])run++;
            if(run<width){emit("fill",1,path.get(i),dir[i]);k++;continue;}
            String role=!value("stand").isEmpty()&&++segment%every==0?"stand":"wall";
            emit(role,width,path.get(i),dir[i]);k+=width;
        }
    }
}