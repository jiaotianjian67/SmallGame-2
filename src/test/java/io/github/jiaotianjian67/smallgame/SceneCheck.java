package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;

public final class SceneCheck {
    private static CompoundTag xyz(int x,int y,int z){
        var t=new CompoundTag();t.putInt("x",x);t.putInt("y",y);t.putInt("z",z);return t;
    }
    private static CompoundTag region(){
        var r=new CompoundTag();r.put("Position",xyz(1,0,0));r.put("Size",xyz(-2,1,2));
        var list=new ListTag();
        for(String id:List.of("air","stone","oak_stairs","command_block")){
            var b=new CompoundTag();b.putString("Name","minecraft:"+id);
            if(id.equals("oak_stairs")){
                var props=new CompoundTag();props.putString("facing","east");b.put("Properties",props);
            }
            list.add(b);
        }
        r.put("BlockStatePalette",list);r.putLongArray("BlockStates",new long[]{1+2*4+3*16});
        return r;
    }
    interface Trial {void run()throws Exception;}
    static void reject(Trial t)throws Exception{
        try{t.run();throw new AssertionError("未拒绝");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        if(args.length==3&&args[0].equals("interrupt")){
            Path root=Path.of(args[1]);
            var crash=new ArenaJournal(root.resolve("crash.wal"));
            crash.append(new ArenaJournal.Cell("smallgame:arena_1",17),"air","stone");
            var snapshot=new CompoundTag();
            snapshot.putInt("format",1);snapshot.putString("player",args[2]);
            snapshot.putString("tx",UUID.randomUUID().toString());snapshot.putFloat("hp",17.5f);
            NbtIo.writeCompressed(snapshot,root.resolve("crash.nbt"));
            Runtime.getRuntime().halt(37);
        }
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path dir=Files.createTempDirectory("sg-recovery");
        try{
            var stone=Blocks.STONE.defaultBlockState();
            assert Scenes.writable(false,Blocks.AIR.defaultBlockState(),stone);
            assert !Scenes.writable(false,stone,stone);
            assert !Scenes.writable(false,Blocks.CAVE_AIR.defaultBlockState(),stone);
            assert Scenes.writable(true,stone,stone);
            assert !Scenes.writable(true,Blocks.DIRT.defaultBlockState(),stone);
            var model=dir.resolve("sample.litematic");
            var tag=new CompoundTag();tag.putInt("Version",6);
            var regions=new CompoundTag();var part=region();regions.put("one",part);tag.put("Regions",regions);
            var other=region();other.put("Position",xyz(4,0,0));regions.put("two",other);
            NbtIo.writeCompressed(tag,model);
            var projection=Projection.read(model);
            var b=(SceneBlocks)projection.blocks();
            var turned=b.rotate(SceneDraft.rotation(90));
            assert turned.get(new BlockPos(0,0,1)).toString().contains("facing=south");
            assert Scenes.progress("写入",8847118,8847119).equals("写入 8847118/8847119 99%");
            assert Scenes.progress("恢复",0,0).equals("恢复 0/0 100%");
            var packed=dir.resolve("packed.scene");var legacy=dir.resolve("legacy.scene");
            new SceneStore("demo","smallgame:arena_1","sample",BlockPos.ZERO,turned).save(packed);
            new SceneStore("demo","smallgame:arena_1","sample",BlockPos.ZERO,new LinkedHashMap<>(turned)).save(legacy);
            assert Files.mismatch(packed,legacy)==-1;
            assert SceneStore.load("demo",legacy).blocks().equals(turned);
            assert turned.rotate(SceneDraft.rotation(-90)).equals(b);
            var grid=new SceneBlocks.Builder(256);
            var original=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            for(int x=-18;x<18;x+=3)for(int z=-17;z<=17;z+=4)for(int y=-3;y<=6;y+=3){
                var state=y==0?Blocks.STONE.defaultBlockState():Blocks.OAK_STAIRS.defaultBlockState();
                grid.add(x,y,z,grid.id(state));
                original.put(new BlockPos(x,y,z),state);
            }
            var gridBlocks=grid.build();
            var min=new BlockPos(-16,-2,-13);var max=new BlockPos(17,3,14);
            for(int angle:new int[]{0,90,180,270}){
                var rotation=SceneDraft.rotation(angle);
                var rotated=gridBlocks.rotate(rotation);
                var expected=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
                original.forEach((point,state)->{
                    var p=point.rotate(rotation);
                    assert rotated.get(p)==state.rotate(rotation);
                    var pointBounds=new SceneBlocks.Bounds(BlockPos.ZERO,BlockPos.ZERO);
                    assert rotated.bounds.intersects(BlockPos.ZERO,pointBounds,p);
                    assert !rotated.bounds.intersects(BlockPos.ZERO,pointBounds,p.offset(20000,0,0));
                    assert !rotated.bounds.intersects(BlockPos.ZERO,pointBounds,p.above(9000));
                    if(p.getX()>=-16&&p.getX()<=17&&p.getY()>=-2&&p.getY()<=3&&p.getZ()>=-13&&p.getZ()<=14)
                        expected.put(p.subtract(min),state.rotate(rotation));
                });
                assert SceneDraft.crop(rotated,min,max).equals(expected);
                for(int i=0;i<rotated.size();i++)assert rotated.at(i,min).equals(gridBlocks.pos(i).rotate(rotation).offset(min));
            }
            var clip=SceneDraft.crop(b,new BlockPos(3,0,0),new BlockPos(4,0,1));
            assert clip.size()==2&&clip.get(BlockPos.ZERO).is(Blocks.STONE);
            reject(()->SceneDraft.crop(b,BlockPos.ZERO,new BlockPos(100,100,100)));
            assert projection.blocks().size()==4&&projection.skipped()==2;
            assert projection.blocks().get(BlockPos.ZERO).is(Blocks.STONE);
            assert projection.blocks().get(new BlockPos(1,0,0)).toString().contains("facing=east");
            assert Projection.index(new long[]{Long.MIN_VALUE,2},3,21)==5;
            if(args.length==1)Files.copy(model,Path.of(args[0]));
            part.putLongArray("BlockStates",new long[0]);NbtIo.writeCompressed(tag,model);
            reject(()->Projection.read(model));
            part.put("Size",xyz(2000,2000,2000));NbtIo.writeCompressed(tag,model);
            reject(()->Projection.read(model));
            var scene=new SceneStore("demo","smallgame:arena_1","sample",new BlockPos(512,160,0),projection.blocks());
            var path=dir.resolve("demo.scene");scene.save(path);
            assert SceneStore.load("demo",path).equals(scene);
            reject(()->scene.save(path));
            byte[] data=Files.readAllBytes(path);data[40]^=1;Files.write(path,data);
            reject(()->SceneStore.load("demo",path));
            var log=dir.resolve("arena.wal");
            var first=new ArenaJournal(log);
            var key=new ArenaJournal.Cell("smallgame:arena_1",43);
            first.append(key,"air","snow");first.append(key,"air","barrier");
            first.append(new ArenaJournal.Cell("smallgame:arena_2",43),"air","tnt");
            first.sync();
            var second=new ArenaJournal(log);second.read();
            first.close();
            var e=second.entries.get(key);
            assert second.entries.size()==2&&e.owns("air")&&e.owns("snow")&&e.owns("barrier")&&!e.owns("tnt");
            Files.write(log,new byte[]{1},StandardOpenOption.APPEND);
            reject(()->new ArenaJournal(log).read());
            second.checkpoint();assert !Files.exists(log);
            UUID id=UUID.randomUUID();var snap=new CompoundTag();
            snap.putInt("selected",2);NbtIo.writeCompressed(snap,path);
            assert Arenas.readPlayer(path,id).getIntOr("selected",0)==2;
            snap.putInt("format",1);snap.putString("player",id.toString());snap.putString("tx",UUID.randomUUID().toString());
            NbtIo.writeCompressed(snap,path);assert Arenas.readPlayer(path,id).equals(snap);
            reject(()->Arenas.readPlayer(path,UUID.randomUUID()));
            var child=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
                "-cp",System.getProperty("java.class.path"),SceneCheck.class.getName(),"interrupt",
                dir.toString(),id.toString()).inheritIO().start();
            int status=child.waitFor();
            assert status==37;
            var reboot=new ArenaJournal(dir.resolve("crash.wal"));reboot.read();
            assert reboot.entries.get(new ArenaJournal.Cell("smallgame:arena_1",17)).owns("stone");
            assert Arenas.readPlayer(dir.resolve("crash.nbt"),id).getFloatOr("hp",0)==17.5f;
            System.out.println("SceneCheck PASS");
        }finally{
            try(var paths=Files.list(dir)){for(Path p:paths.toList())Files.delete(p);}
            Files.delete(dir);
        }
    }
}
