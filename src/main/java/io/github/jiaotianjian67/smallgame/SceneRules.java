package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** One persisted rule belongs to one placed scene. Missing or removing owners have no effect. */
final class SceneRules {
    record Rule(String owner,BlockPos min,BlockPos max){}
    private final Map<String,Rule> rules=new TreeMap<>();
    private final Path path;
    SceneRules(Path dir){path=dir.resolve("scene-rules.properties");}
    void read()throws IOException{
        if(Files.notExists(path))return;
        if(Files.size(path)>1<<20||Files.isSymbolicLink(path))throw new IOException("场景规则文件异常");
        var p=new Properties();
        try(var in=Files.newInputStream(path)){p.load(in);}
        for(var k:p.stringPropertyNames()){
            String[] v=p.getProperty(k).split(" ");
            if(v.length!=7)throw new IOException("场景规则格式错误");
            rules.put(k,new Rule(v[0],SceneDraft.point(v,1),SceneDraft.point(v,4)));
        }
    }
    private void save(Map<String,Rule> next)throws IOException{
        var p=new Properties();
        next.forEach((k,r)->p.setProperty(k,r.owner+" "+coords(r.min)+" "+coords(r.max)));
        Path tmp=Files.createTempFile(path.getParent(),"rules-",".tmp");
        try{
            try(var out=new FileOutputStream(tmp.toFile())){p.store(out,"SmallGame");out.getChannel().force(true);}
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            rules.clear();rules.putAll(next);
        }finally{Files.deleteIfExists(tmp);}
    }
    private static String coords(BlockPos b){return b.getX()+" "+b.getY()+" "+b.getZ();}
    void validate(Arenas arenas,Map<String,SceneStore> scenes)throws IOException{
        for(var e:rules.entrySet()){
            var scene=scenes.get(e.getValue().owner);
            String key=e.getKey();
            int end=key.lastIndexOf('.',key.lastIndexOf('.')-1);
            if(scene==null||end<=0||!arenas.matches(key.substring(0,end),scene.dimension()))
                throw new IOException("场景规则维度不匹配 "+key);
        }
    }
    void forget(String scene)throws IOException{
        var next=new TreeMap<>(rules);
        if(next.values().removeIf(r->r.owner.equals(scene)))save(next);
    }
    String describe(String scene){
        var s=new StringBuilder();
        rules.forEach((k,r)->{if(r.owner.equals(scene))s.append(" ").append(k).append(" ").append(coords(r.min))
            .append(r.min.equals(r.max)?"":" 至 "+coords(r.max));});
        return s.toString();
    }
    void bind(String game,int slot,int index,String scene,BlockPos min,BlockPos max)throws IOException{
        if(slot<0||slot>4||index< -1||index>64||slot==0&&index!=0)throw new IOException("房号或出生序号错误");
        var center=Arenas.center(slot);
        if(index==-1){
            if(min.getX()>center.getX()||max.getX()<center.getX()||min.getZ()>0||max.getZ()<0||
                min.getY()>160||max.getY()<160||min.getX()<center.getX()-128||max.getX()>center.getX()+128
                ||min.getZ()< -128||max.getZ()>128)throw new IOException("区域须包含房间中心且水平不超过中心 ±128");
        }
        var next=new TreeMap<>(rules);
        String key=game+"."+slot+"."+index;
        if(next.containsKey(key)&&!next.get(key).owner.equals(scene))throw new IOException("已绑定其他场景");
        next.put(key,new Rule(scene,min,max));save(next);
    }
    BlockPos waiting(String game,int slot,BlockPos fallback){
        var r=rules.get(game+"."+slot+".0");return r==null?fallback:r.min;
    }
    Pos spawn(String game,int slot,int i,Pos fallback){
        var r=rules.get(game+"."+slot+"."+(i+1));
        if(r==null)return fallback;
        var p=r.min.subtract(Arenas.center(slot));
        return new Pos(p.getX(),p.getY(),p.getZ());
    }
    static boolean contains(Rule r,BlockPos p){
        return p.getX()>=r.min.getX()&&p.getX()<=r.max.getX()&&p.getY()>=r.min.getY()
            &&p.getY()<=r.max.getY()&&p.getZ()>=r.min.getZ()&&p.getZ()<=r.max.getZ();
    }
    Rule area(String game,int slot,Board board){
        Rule r=rules.get(game+"."+slot+".-1");
        if(r==null)return null;
        var c=Arenas.center(slot);
        int radius=Math.max(board.islandBoundary(),board.size()/2+board.outerMargin());
        int bottom=160-(board.layers()-1)*board.spacing()-(board.underlay().isEmpty()?0:2);
        int top=board.starts().stream().mapToInt(Pos::y).max().orElse(0)+164;
        if(r.min.getX()>c.getX()-radius||r.max.getX()<c.getX()+radius||r.min.getZ()>-radius
                ||r.max.getZ()<radius||r.min.getY()>bottom||r.max.getY()<top)
            throw new IllegalStateException("比赛区域不足，拒绝越界建场");
        for(Pos cell:board.cells().keySet()){
            var b=c.offset(cell.x(),cell.y(),cell.z());
            if(!contains(r,b)||!board.underlay().isEmpty()&&!contains(r,b.below()))
                throw new IllegalStateException("比赛区域未覆盖实际格");
        }
        return r;
    }
}