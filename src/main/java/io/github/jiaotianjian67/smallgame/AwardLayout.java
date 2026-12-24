package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Immutable display geometry. Compilation runs on the existing template scanner. */
record AwardLayout(List<Box> boxes,Vec3 podium,Vec3 screen,Vec3 sparks,Vec3 from,Vec3 to,double spacing){
    record Box(BlockState state,Vec3 center,int width,int height,int depth){}
    static final AwardLayout DEFAULT=new AwardLayout(List.of(),Vec3.ZERO,new Vec3(0,4.1,3),
        new Vec3(0,2,0),Vec3.ZERO,Vec3.ZERO,2);
    static AwardLayout read(Path dir,Map<String,Scenes.Model> models)throws IOException{
        Path file=dir.resolve("awards.properties");
        Properties p=new Properties();
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>2048)throw new IOException("颁奖配置不合法");
            try(var r=Files.newBufferedReader(file)){p.load(r);}
        }
        String id=p.getProperty("template","awards");
        var model=models.get(id);
        if(model==null&&p.containsKey("template")||model!=null&&model.model()==null)throw new IOException("颁奖模板无效");
        double spacing=Double.parseDouble(p.getProperty("spacing","2"));
        if(!(spacing>=1&&spacing<=6))throw new IOException("颁奖站距越界");
        return new AwardLayout(model==null?List.of():compile(model.model().blocks()),
            point(p,"podium",DEFAULT.podium,12),point(p,"screen",DEFAULT.screen,20),
            point(p,"fireworks",DEFAULT.sparks,20),point(p,"camera.start",Vec3.ZERO,3),
            point(p,"camera.end",Vec3.ZERO,3),spacing);
    }
    private static Vec3 point(Properties p,String key,Vec3 fallback,int limit)throws IOException{
        if(!p.containsKey(key))return fallback;
        var xyz=p.getProperty(key).trim().split("\\s*,\\s*");
        if(xyz.length!=3)throw new IOException("颁奖点位需要三个坐标");
        double[] v=new double[3];
        for(int i=0;i<3;i++){
            v[i]=Double.parseDouble(xyz[i]);
            if(!(Math.abs(v[i])<=limit))throw new IOException("颁奖坐标超限");
        }
        return new Vec3(v[0],v[1],v[2]);
    }
    static List<Box> compile(Map<BlockPos,BlockState> map)throws IOException{
        if(map.isEmpty()||map.size()>51*51*24)throw new IOException("颁奖模板体积超限");
        int lx=2048,lz=2048,ly=2048,hx=-2048,hz=-2048,hy=-2048;
        for(var p:map.keySet()){
            lx=Math.min(lx,p.getX());hx=Math.max(hx,p.getX());
            ly=Math.min(ly,p.getY());hy=Math.max(hy,p.getY());
            lz=Math.min(lz,p.getZ());hz=Math.max(hz,p.getZ());
        }
        if(hx-lx>=51||hz-lz>=51||hy-ly>=24)throw new IOException("颁奖模板最大 51×24×51");
        var out=new ArrayList<Box>();
        var left=new HashMap<>(map);
        for(int y=ly;y<=hy;y++)for(int z=lz;z<=hz;z++)for(int x=lx;x<=hx;x++){
            var pos=new BlockPos(x,y,z);
            var state=left.get(pos);
            if(state==null)continue;
            if(out.size()>=96)throw new IOException("颁奖模板合并后超过 96 个展示体");
            int w=1,d=1,h=1;
            while(left.get(pos.offset(w,0,0))==state)w++;
            rows:while(true){
                for(int i=0;i<w;i++)if(left.get(pos.offset(i,0,d))!=state)break rows;
                d++;
            }
            layers:while(true){
                for(int i=0;i<w;i++)for(int j=0;j<d;j++)if(left.get(pos.offset(i,h,j))!=state)break layers;
                h++;
            }
            for(var cell:BlockPos.betweenClosed(pos,pos.offset(w-1,h-1,d-1)))left.remove(cell);
            out.add(new Box(state,new Vec3(x+(w-1-lx-hx)*.5,y-ly-1,z+(d-1-lz-hz)*.5),w,h,d));
        }
        return List.copyOf(out);
    }
}
