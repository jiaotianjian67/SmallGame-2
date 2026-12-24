package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.io.IOException;
import net.minecraft.world.level.storage.LevelData.RespawnData;
import net.minecraft.world.phys.AABB;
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

    private static final HubSpawn ICE=new HubSpawn(X+0.5,FLOOR+1,Z+0.5,-114,0);
    private final Path file;
    private HubSpawn custom,base;
    private RespawnData original;
    private HubSpawn published;

    WinterHub(MinecraftServer server,Path root){
        file=root.resolve("hub.properties");
        if(!Files.isRegularFile(root.resolve("winter-hub.enabled"))){
            world=null;
            return;
        }
        var level=server.getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse("smallgame:winter_hub")));
        try{base=HubSpawn.read(root.resolve("hub-default.properties"));custom=HubSpawn.read(file);}
        catch(IOException|IllegalArgumentException ex){
            SmallGame.LOG.warn("Invalid hub.properties, using default ice spawn");
        }
        if(level==null||(!valid(level,custom)&&!valid(level,base)&&!safeSpawn(level))){
            SmallGame.LOG.error("Winter hub unavailable or unsafe ice spawn, keeping original spawn");
            world=null;
            return;
        }
        world=level;
        original=server.getWorldData().overworldData().getRespawnData();
        var spawn=destination();
        publish(spawn);
        SmallGame.LOG.info("Winter hub ready at {}, daylight and snow",spawn.description());
    }
    private static boolean valid(ServerLevel level,HubSpawn at){
        if(at==null||at.y()+1.8>level.getMaxY()+1||at.y()<=level.getMinY())return false;
        double x=at.x(),y=at.y(),z=at.z();
        var body=new AABB(x-.3,y,z-.3,x+.3,y+1.8,z+.3);
        if(!level.getWorldBorder().isWithinBounds(body))return false;
        var below=BlockPos.containing(x,y-.01,z);
        var block=level.getBlockState(below);
        if(block.is(Blocks.MAGMA_BLOCK)||block.is(Blocks.CAMPFIRE)||block.is(Blocks.SOUL_CAMPFIRE)
            ||block.is(Blocks.CACTUS)||block.is(Blocks.POWDER_SNOW))return false;
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(body.minX,y,body.minZ),
                BlockPos.containing(body.maxX,body.maxY,body.maxZ))){
            var state=level.getBlockState(pos);
            if(!state.getFluidState().isEmpty()||state.is(Blocks.FIRE)||state.is(Blocks.SOUL_FIRE)
                ||state.is(Blocks.POWDER_SNOW)||state.is(Blocks.NETHER_PORTAL)||state.is(Blocks.END_PORTAL))return false;
        }
        return !level.getBlockCollisions(null,body).iterator().hasNext()
            &&level.getBlockCollisions(null,new AABB(x-.05,y-.01,z-.05,x+.05,y,z+.05)).iterator().hasNext();
    }
    HubSpawn destination(){
        if(valid(world,custom))return custom;
        if(valid(world,base))return base;
        return safeSpawn(world)?ICE:null;
    }
    private void publish(HubSpawn at){
        if(at==published)return;
        world.getServer().setRespawnData(RespawnData.of(world.dimension(),
            BlockPos.containing(at.x(),at.y(),at.z()),at.yaw(),at.pitch()));
        published=at;
    }
    void stop(){
        if(world!=null)world.getServer().setRespawnData(original);
    }
    String configure(String action,ServerPlayer p){
        if(world==null)throw new IllegalStateException("雪城未启用或无安全出生点");
        if(action.equals("spawninfo")){
            var at=destination();
            if(at==null)return "主城无安全出生点，请重新设置";
            return (at==custom?"全服自定义出生点":custom==null?"全服默认出生点":"自定义点失效，回退默认点")+" · "+at.description();
        }
        try{
            if(action.equals("setspawn")){
                if(p==null||!contains(p.level()))throw new IllegalArgumentException("请站在雪城主城内设置出生点");
                var at=new HubSpawn(p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot());
                if(!valid(world,at))throw new IllegalArgumentException("请站在安全地面，并留出站立空间");
                at.write(file);
                custom=at;
                publish(at);
                return "已设置全服出生点 · "+at.description();
            }
            if(!action.equals("resetspawn"))throw new IllegalArgumentException("未知出生点操作");
            if(base!=null){
                if(!valid(world,base))throw new IllegalStateException("默认出生点不安全");
                Files.deleteIfExists(file);custom=null;publish(base);
                return "已恢复主城默认出生点 · "+base.description();
            }
            if(!safeSpawn(world))throw new IllegalStateException("默认冰面已改变，请先修复冰面及上方净空");
            Files.deleteIfExists(file);
            custom=null;
            publish(ICE);
            return "已恢复全服默认冰面 · "+ICE.description();
        }catch(IOException ex){throw new IllegalStateException("无法写入 hub.properties，原出生点未更改",ex);}
    }
    static boolean clearIce(int top,int snowLayers){
        return top==FLOOR+1||top==FLOOR+2&&snowLayers==1;
    }
    private static boolean safeSpawn(ServerLevel level){
        for(int x=X-1;x<=X+1;x++)for(int z=Z-1;z<=Z+1;z++){
            var floor=level.getBlockState(new BlockPos(x,FLOOR,z));
            if(!(floor.is(Blocks.ICE)||floor.is(Blocks.PACKED_ICE)||floor.is(Blocks.BLUE_ICE)))return false;
            var cover=level.getBlockState(new BlockPos(x,FLOOR+1,z));
            int layers=cover.is(Blocks.SNOW)?cover.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS):0;
            if(!clearIce(level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z),layers))return false;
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
        if(p.gameMode()!=GameType.ADVENTURE&&!operator(p)&&!SmallGame.pinned(p))p.setGameMode(GameType.ADVENTURE);
    }
    void home(ServerPlayer p){
        if(world==null)return;
        var at=destination();
        if(at==null){
            if(published!=null){
                world.getServer().setRespawnData(original);
                published=null;
                SmallGame.LOG.error("No safe winter hub spawn, restoring original spawn");
            }
            var fallback=world.getServer().getLevel(original.dimension());
            if(fallback!=null&&fallback!=world){
                var pos=original.pos();
                Arenas.teleport(p,fallback,pos.getX()+.5,pos.getY(),pos.getZ()+.5,original.yaw(),original.pitch());
            }
            return;
        }
        publish(at);
        if(p.isPassenger())p.stopRiding();
        boolean correction=contains(p.level())&&outside(p.getX(),p.getY(),p.getZ());
        Arenas.teleport(p,world,at.x(),at.y(),at.z(),correction?p.getYRot():at.yaw(),correction?p.getXRot():at.pitch());
        enforceMode(p);
        snow(p);
    }
    static final class Weather {
        private ServerPlayer viewer;
        private float rain,thunder;
        private boolean raining;
        private long refresh,recheck;
        boolean due(ServerPlayer p,long now,boolean wet,float level,float storm){
            if(viewer==p&&now<refresh&&(now<recheck||raining==wet&&rain==level&&thunder==storm))return false;
            recheck=now+40;
            viewer=p;raining=wet;rain=level;thunder=storm;refresh=now+200;
            return true;
        }
    }
    void tick(ServerPlayer p,long now,Weather weather){
        if(!contains(p.level())){
            if(weather.viewer!=null)p.connection.send(p.level().clockManager().createFullSyncPacket());
            weather.viewer=null;return;
        }
        if(outside(p.getX(),p.getY(),p.getZ())){
            home(p);
            return;
        }
        enforceMode(p);
        // Overworld weather transitions can overwrite the local snow. Reassert on changes and a slow heartbeat.
        var source=world.getServer().overworld();
        if(weather.due(p,now,source.isRaining(),source.getRainLevel(1),source.getThunderLevel(1)))snow(p);
    }
    private static void snow(ServerPlayer p){
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING,0));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,1));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,0));
    }
}
