package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public final class ArenaBorderCheck {
    static CompoundTag point(int x,int y,int z){
        var t=new CompoundTag();t.putInt("x",x);t.putInt("y",y);t.putInt("z",z);return t;
    }
    static void module(Path dir,String name,String block,int width,int y,int z)throws Exception{
        var r=new CompoundTag();r.put("Size",point(width,1,1));r.put("Position",point(0,y,z));
        var list=new ListTag();
        for(String key:new String[]{"air",block}){
            var entry=new CompoundTag();entry.putString("Name","minecraft:"+key);list.add(entry);
        }
        r.put("BlockStatePalette",list);
        r.putLongArray("BlockStates",new long[]{((1L<<(2*width))-1)/3});
        var rs=new CompoundTag();rs.put("piece",r);
        var root=new CompoundTag();root.putInt("Version",6);root.put("Regions",rs);
        NbtIo.writeCompressed(root,dir.resolve(name+".litematic"));
    }
    static void reject(Runnable work){
        try{work.run();throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    static Map<BlockPos,BlockState> plan(ArenaBorder.Shape shape,Properties p,Map<String,Scenes.Model> m){
        return ArenaBorder.plan(shape,"winter",p,m);
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path dir=args.length==0?Files.createTempDirectory("sg-rim"):Files.createDirectory(Path.of(args[0]));
        try{
            module(dir,"rimwall","polished_andesite",3,0,0);
            module(dir,"rimunit","stone",1,0,0);
            module(dir,"rimcorner","oak_stairs",1,0,0);
            module(dir,"rimstand","blue_concrete",3,0,0);
            module(dir,"rimgate","gold_block",3,3,0);
            module(dir,"rimsmall","emerald_block",1,1,-15);
            module(dir,"rimlarge","diamond_block",1,1,-18);
            var m=new HashMap<String,Scenes.Model>();
            try(var files=Files.list(dir)){
                for(var file:files.toList())m.put(file.getFileName().toString().split("[.]")[0],
                    new Scenes.Model(0,0,Projection.read(file),""));
            }
            String config="""
                game.snowfight=winter
                game.tntrun=winter
                game.colorparty=pick
                pick.mode=select
                pick.square.19.1=rimsmall
                pick.square.25.1=rimlarge
                winter.mode=tile
                winter.wall=rimwall
                winter.width=3
                winter.fill=rimunit
                winter.corner=rimcorner
                winter.inside=rimunit
                winter.stand=rimstand
                winter.every=3
                winter.opening=3
                winter.sides=NESW
                winter.gate=rimgate
                """;
            var file=dir.resolve("borders.properties");Files.writeString(file,config);
            var p=ArenaBorder.read(file);
            int cases=0;
            for(int r=5;r<=51;r++)for(boolean circle:new boolean[]{false,true})for(int layers:new int[]{1,6}){
                var shape=new ArenaBorder.Shape(2*r+1,circle?r:0,layers,7,circle?3:0);
                int radius=shape.guard()+1;
                var path=ArenaBorder.path(radius,circle);
                assert path.size()==8*radius&&new HashSet<>(path).size()==path.size();
                var out=plan(shape,p,m);
                assert out.size()==layers*path.size();
                for(int i=0;i<path.size();i++){
                    var b=path.get(i);
                    assert b.distManhattan(path.get((i+1)%path.size()))==1;
                    int offset=i%(2*radius);
                    boolean opening=offset<=1||offset==2*radius-1;
                    for(int layer=0;layer<layers;layer++){
                        var at=b.below(layer*7);
                        if(opening){
                            assert !out.containsKey(at)&&!out.containsKey(at.above())&&!out.containsKey(at.above(2));
                            assert out.get(at.above(3)).is(Blocks.GOLD_BLOCK);
                        }else assert out.containsKey(at);
                    }
                }
                if(!circle)for(int i=0;i<4;i++){
                    var rot=Rotation.values()[i];
                    assert out.get(new BlockPos(radius,0,-radius).rotate(rot))==Blocks.OAK_STAIRS.defaultBlockState().rotate(rot);
                }
                assert ArenaBorder.fingerprint(out).equals(ArenaBorder.fingerprint(plan(shape,p,m)));
                cases++;
            }
            for(int size:new int[]{19,25}){
                var out=ArenaBorder.plan(new ArenaBorder.Shape(size,0,1,1,0),"pick",p,m);
                assert out.values().iterator().next().is(size==19?Blocks.EMERALD_BLOCK:Blocks.DIAMOND_BLOCK);
            }
            reject(()->ArenaBorder.plan(new ArenaBorder.Shape(23,0,1,1,0),"pick",p,m));
            var shape=new ArenaBorder.Shape(19,0,6,7,0);
            assert !plan(new ArenaBorder.Shape(13,6,20,7,3),p,m).isEmpty();
            var full=plan(shape,p,m);
            var partial=new LinkedHashMap<BlockPos,BlockState>();
            for(var e:full.entrySet())if(partial.size()<129)partial.put(e.getKey(),e.getValue());
            var queue=new ArrayDeque<>(partial.keySet());
            var foreign=queue.getLast();
            var changed=new ArrayList<BlockPos>();
            partial.put(foreign,Blocks.DIRT.defaultBlockState());
            while(!queue.isEmpty())ArenaBorder.clear(queue,full,13,partial::get,partial::remove,changed::add);
            assert partial.size()==1&&partial.get(foreign).is(Blocks.DIRT)&&changed.equals(List.of(foreign));
            reject(()->plan(new ArenaBorder.Shape(19,0,6,3,0),p,m));
            p.setProperty("winter.fill","missing");reject(()->plan(shape,p,m));
            p.setProperty("winter.fill","rimunit");p.setProperty("winter.width","2");reject(()->plan(shape,p,m));
            System.out.println("ArenaBorderCheck PASS shapes="+cases);
        }finally{
            if(args.length==0){
                try(var files=Files.list(dir)){for(var path:files.toList())Files.delete(path);}
                Files.delete(dir);
            }
        }
    }
}