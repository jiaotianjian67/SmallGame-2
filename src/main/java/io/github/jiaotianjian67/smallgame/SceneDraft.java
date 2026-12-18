package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;

final class SceneDraft {
    final String name,source;
    final ServerLevel world;
    private final List<BlockPos> shown=new ArrayList<>();
    BlockPos origin;
    SceneBlocks blocks;
    int expires;
    SceneDraft(String name,String source,ServerLevel w,BlockPos pos,SceneBlocks blocks){
        this.name=name;this.source=source;world=w;origin=pos;this.blocks=blocks;
    }
    static BlockPos point(String[] a,int i){
        return new BlockPos(Integer.parseInt(a[i]),Integer.parseInt(a[i+1]),Integer.parseInt(a[i+2]));
    }
    static Rotation rotation(int angle){
        if(angle%90!=0)throw new IllegalArgumentException("仅允许 90 度的整数倍");
        return Rotation.values()[Math.floorMod(angle/90,4)];
    }
    static SceneBlocks crop(SceneBlocks blocks,BlockPos min,BlockPos max)throws IOException{
        long x=1L+max.getX()-min.getX(),y=1L+max.getY()-min.getY(),z=1L+max.getZ()-min.getZ();
        if(x<1||y<1||z<1||x>1024||y>1024||z>1024||x*y*z>65536)throw new IOException("裁切按小到大，体积不超过 65536");
        var out=new SceneBlocks.Builder(256);
        for(var p:BlockPos.betweenClosed(min,max)){
            var s=blocks.get(p);
            if(s!=null)out.add(p.getX()-min.getX(),p.getY()-min.getY(),p.getZ()-min.getZ(),out.id(s));
        }
        return out.build();
    }
    void clear(ServerPlayer p){
        if(p!=null&&p.level()==world&&!p.hasDisconnected()){
            var packets=new ArrayList<net.minecraft.network.protocol.Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener>>();
            for(var pos:shown)if(world.hasChunkAt(pos))packets.add(new ClientboundBlockUpdatePacket(world,pos));
            if(!packets.isEmpty())p.connection.send(new ClientboundBundlePacket(packets));
        }
        shown.clear();
    }
    String show(ServerPlayer p,int clock){
        expires=clock+1200;
        if(p!=null&&p.level()==world){
            var packets=new ArrayList<net.minecraft.network.protocol.Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener>>();
            int stride=Math.max(1,blocks.size()/16384);
            for(int i=0;i<blocks.size()&&shown.size()<1536;i+=stride){
                var pos=origin.offset(blocks.pos(i));
                if(!world.isInWorldBounds(pos)||!p.blockPosition().closerThan(pos,96)||!world.hasChunkAt(pos)
                        ||!world.getBlockState(pos).isAir()||p.blockPosition().closerThan(pos,2))continue;
                shown.add(pos);
                packets.add(new ClientboundBlockUpdatePacket(pos,blocks.state(i)));
            }
            if(!packets.isEmpty())p.connection.send(new ClientboundBundlePacket(packets));
        }
        return "预览 "+name+" 原点 "+origin.toShortString()+" 有效 "+blocks.size()+" 可见 "+shown.size()+"，60 秒内 apply 或 cancel";
    }
    SceneStore snapshot(){
        return new SceneStore(name,world.dimension().identifier().toString(),source,origin,blocks);
    }
}