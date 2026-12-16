package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;

/** Local, opt-in hub. No weather or game rule changes in the overworld or match levels. */
final class WinterHub {
    private final ServerLevel world;
    private static final int FLOOR=-46;

    WinterHub(MinecraftServer server,Path root){
        if(!Files.isRegularFile(root.resolve("winter-hub.enabled"))){
            world=null;
            return;
        }
        var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse("smallgame:winter_hub")));
        if(level==null||!safeCenter(level)){
            SmallGame.LOG.error("Winter hub unavailable or unsafe center, keeping original spawn");
            world=null;
            return;
        }
        world=level;
        SmallGame.LOG.info("Winter hub ready at center, daylight and snow");
    }
    private static boolean safeCenter(ServerLevel level){
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
            var b=new BlockPos(x,FLOOR,z);
            if(!level.getBlockState(b).isCollisionShapeFullBlock(level,b)
                ||!level.getBlockState(b.above()).isAir()||!level.getBlockState(b.above(2)).isAir())return false;
        }
        return true;
    }
    static boolean outside(double x,double y,double z){
        return Math.abs(x)>=512||Math.abs(z)>=512||y< -63;
    }
    boolean contains(ServerLevel level){return world!=null&&level==world;}
    void home(ServerPlayer p){
        if(world==null)return;
        if(!safeCenter(world))throw new IllegalStateException("主城中心不可用");
        if(p.isPassenger())p.stopRiding();
        Arenas.teleport(p,world,0,FLOOR+1,0,90,0);
        if(p.gameMode()!=GameType.ADVENTURE)p.setGameMode(GameType.ADVENTURE);
        snow(p);
    }
    void tick(ServerPlayer p,long now){
        if(!contains(p.level()))return;
        if(outside(p.getX(),p.getY(),p.getZ())){
            home(p);
            return;
        }
        if(p.gameMode()!=GameType.ADVENTURE)p.setGameMode(GameType.ADVENTURE);
        if(now%40==0)snow(p);
    }
    private static void snow(ServerPlayer p){
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING,0));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,1));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,0));
    }
}
