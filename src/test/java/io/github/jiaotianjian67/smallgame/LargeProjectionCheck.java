package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;

public class LargeProjectionCheck {
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var p=Projection.read(Path.of(args[0]));
        var b=(SceneBlocks)p.blocks();
        var rot=b.rotate(Rotation.CLOCKWISE_90);
        for(int i=0;i<b.size();i+=113){
            assert b.get(b.pos(i))==b.state(i);
            assert rot.get(rot.pos(i))==b.state(i).rotate(Rotation.CLOCKWISE_90);
        }
        var path=Files.createTempDirectory("sg-large").resolve("big.scene");
        try{
            long start=System.nanoTime();
            var s=new SceneStore("big","smallgame:arena_1","test",net.minecraft.core.BlockPos.ZERO,rot);
            s.save(path);
            long saved=System.nanoTime();
            var restored=SceneStore.load("big",path);
            assert restored.blocks().size()==b.size();
            for(int i=0;i<b.size();i+=113)assert restored.blocks().get(rot.pos(i))==rot.state(i);
            System.out.println("bytes="+Files.size(path)+" saveMs="+(saved-start)/1000000+" reloadMs="+(System.nanoTime()-saved)/1000000);
        }finally{Files.deleteIfExists(path);Files.delete(path.getParent());}
        System.out.println("size="+b.size()+" skipped="+p.skipped()+" sample="+b.pos(b.size()/2));
    }
}