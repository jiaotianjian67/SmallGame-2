package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Local, opt-in hub. No weather or game rule changes in the overworld or match levels. */
final class WinterHub {
    private final ServerLevel world;
    static final int X=-54,FLOOR=-55,Z=23;

    WinterHub(MinecraftServer server,Path root){
        if(!Files.isRegularFile(root.resolve("winter-hub.enabled"))){
            world=null;
            return;
        }
        var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse("smallgame:winter_hub")));
        if(level==null||!safeSpawn(level)){
            SmallGame.LOG.error("Winter hub unavailable or unsafe ice spawn, keeping original spawn");
            world=null;
            return;
        }
        world=level;
        SmallGame.LOG.info("Winter hub ready on open ice, daylight and snow");
    }
    private static boolean safeSpawn(ServerLevel level){
        for(int x=X-1;x<=X+1;x++)for(int z=Z-1;z<=Z+1;z++){
            var floor=level.getBlockState(new BlockPos(x,FLOOR,z));
            if(!(floor.is(Blocks.ICE)||floor.is(Blocks.PACKED_ICE)||floor.is(Blocks.BLUE_ICE))
                ||level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)!=FLOOR+1)return false;
        }
        return true;
    }
    static boolean outside(double x,double y,double z){
        return Math.abs(x)>=512||Math.abs(z)>=512||y< -63;
    }
    boolean contains(ServerLevel level){return world!=null&&level==world;}
    private boolean operator(ServerPlayer p){
        return contains(p.level())&&world.getServer().getPlayerList().getOps()
            .get(new NameAndId(p.getGameProfile()))!=null;
    }
    static boolean buildMode(GameType mode){
        return mode==GameType.CREATIVE||mode==GameType.SURVIVAL;
    }
    boolean editing(ServerPlayer p){
        return buildMode(p.gameMode())&&operator(p);
    }
    private void enforceMode(ServerPlayer p){
        if(p.gameMode()!=GameType.ADVENTURE&&!operator(p))p.setGameMode(GameType.ADVENTURE);
    }
    void home(ServerPlayer p){
        if(world==null)return;
        if(!safeSpawn(world))throw new IllegalStateException("主城冰面出生点不可用");
        if(p.isPassenger())p.stopRiding();
        Arenas.teleport(p,world,X+0.5,FLOOR+1,Z+0.5,-114,0);
        enforceMode(p);
        snow(p);
    }
    void tick(ServerPlayer p,long now){
        if(!contains(p.level()))return;
        if(outside(p.getX(),p.getY(),p.getZ())){
            home(p);
            return;
        }
        enforceMode(p);
        if(now%40==0)snow(p);
    }
    private static void snow(ServerPlayer p){
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING,0));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,1));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,0));
    }
}
