package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.clock.*;

/** Virtual environment, no world time writes, block changes or persistent fireworks. */
final class HubShow {
    record Config(ZoneId zone,String theme,String time,int effect,LocalTime midnight){
        static Config read(Properties p){
            var zone=ZoneId.of(p.getProperty("zone","Asia/Shanghai"));
            String theme=p.getProperty("theme","auto"),time=p.getProperty("time","6000");
            Social.require(Set.of("auto","off","christmas","newyear").contains(theme),"主题 auto/off/christmas/newyear");
            Social.require(time.equals("cycle")||time.equals("real")||time.matches("[0-9]{1,5}")&&Integer.parseInt(time)<24000,"时间 real/cycle/0–23999");
            int effect=Integer.parseInt(p.getProperty("effects","1"));
            Social.require(effect>=0&&effect<=2,"特效 0–2");
            return new Config(zone,theme,time,effect,LocalTime.parse(p.getProperty("event","00:00")));
        }
        HubSeason season(LocalDate date){
            return switch(theme){
                case "newyear"->HubSeason.NEW_YEAR;case "christmas"->HubSeason.CHRISTMAS;
                case "off"->HubSeason.REGULAR;default->HubSeason.on(date);
            };
        }
        long until(ZonedDateTime now,HubSeason season){
            if(season==HubSeason.REGULAR)return Long.MAX_VALUE;
            var day=season==HubSeason.NEW_YEAR?MonthDay.of(1,1):MonthDay.of(12,25);
            var target=day.atYear(now.getYear()).atTime(midnight).atZone(zone);
            if(target.toEpochSecond()<now.toEpochSecond()-12)target=target.plusYears(1);
            return target.toEpochSecond()-now.toEpochSecond();
        }
        long sky(long tick,int second,long left){
            if(left<=60&&left>=-12)return 18000;
            return switch(time){
                case "real"->Math.floorMod(second*5L/18-6000,24000);
                case "cycle"->Math.floorMod(tick,24000);
                default->Long.parseLong(time);
            };
        }
    }
    private final Path file;
    private Config cfg=Config.read(new Properties());
    private Properties state=new Properties();
    private boolean broken;
    private long last=Long.MIN_VALUE,left=Long.MAX_VALUE;
    private int second;
    private UUID preview;
    private long previewStart;
    private HubSeason previewTheme;
    HubShow(Path root){
        file=root.resolve("hub-show.properties");
        try{reload();}catch(Exception bad){broken=true;SmallGame.LOG.warn("主城节日设置异常，保留文件");}
    }
    private void reload()throws IOException{
        var next=new Properties();
        if(Files.exists(file)){
            if(Files.size(file)>4096)throw new IOException();
            try(var r=Files.newBufferedReader(file)){next.load(r);}
        }
        for(String key:next.stringPropertyNames())check(key);
        cfg=Config.read(next);state=next;broken=false;last=Long.MIN_VALUE;
    }
    private static void check(String key){
        Social.require(Set.of("theme","time","zone","effects","event").contains(key),"使用 theme/time/zone/effects/event");
    }
    String configure(ServerPlayer p,String[] a){
        try{
            if(a.length==2)return "主城 "+cfg.theme+" · "+cfg.time+" · "+cfg.zone+" · "+cfg.midnight+" · 特效 "+cfg.effect;
            if(a[2].equals("reload"))reload();
            else if(a[2].equals("preview")){
                Social.require(p!=null&&a.length==4&&Set.of("christmas","newyear").contains(a[3]),"在主城预演 preview christmas/newyear");
                preview=p.getUUID();nextFlyby.remove(preview);previewStart=Instant.now().getEpochSecond();
                previewTheme=a[3].equals("christmas")?HubSeason.CHRISTMAS:HubSeason.NEW_YEAR;
                return "仅本人预演 · 10 秒后庆典";
            }else{
                Social.require(!broken&&a.length==4&&a[3].length()<=64,"请检查参数或修复配置后 reload");
                check(a[2]);
                var next=(Properties)state.clone();next.setProperty(a[2],a[3]);
                var valid=Config.read(next);
                var tmp=file.resolveSibling("hub-show.tmp");
                try(var out=Files.newBufferedWriter(tmp)){next.store(out,"SmallGame");}
                Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                cfg=valid;state=next;last=Long.MIN_VALUE;
            }
            return "主城环境已更新";
        }catch(IOException|DateTimeException|IllegalArgumentException e){throw new IllegalStateException("主城配置无效，未替换现有设置");}
    }
    static ClientboundSetTimePacket noon(ClientboundSetTimePacket source){
        var clocks=new HashMap<>(source.clockUpdates());
        clocks.replaceAll((k,v)->k.is(WorldClocks.OVERWORLD)?new ClockNetworkState(6000,0,0):v);
        return new ClientboundSetTimePacket(source.gameTime(),clocks);
    }
    ClientboundSetTimePacket clock(ClientboundSetTimePacket source,long tick){
        for(var key:source.clockUpdates().keySet())if(key.is(WorldClocks.OVERWORLD)){
            var next=new HashMap<>(source.clockUpdates());
            next.put(key,new ClockNetworkState(cfg.sky(tick,second,left),0,cfg.time.equals("cycle")&&left>60?1:0));
            return new ClientboundSetTimePacket(source.gameTime(),next);
        }
        return source;
    }
    private final Map<UUID,Long> nextFlyby=new HashMap<>();
    private final Map<UUID,Sleigh> flights=new HashMap<>();
    private void flybys(Platform app,List<ServerPlayer> players){
        if(nextFlyby.isEmpty()&&flights.isEmpty()&&(cfg.effect==0||HubSeason.current()!=HubSeason.CHRISTMAS&&preview==null))return;
        if(players.isEmpty())nextFlyby.clear();
        else if(app.now%20==0){
            var list=players.getFirst().level().getServer().getPlayerList();
            nextFlyby.keySet().removeIf(id->list.getPlayer(id)==null);
        }
        flights.entrySet().removeIf(e->{
            if(nextFlyby.containsKey(e.getKey()))return false;
            e.getValue().clear();return true;
        });
        for(var p:players){
            var id=p.getUUID();
            boolean demo=id.equals(preview);
            var old=flights.get(id);
            if(cfg.effect==0||(demo?previewTheme:HubSeason.current())!=HubSeason.CHRISTMAS
                    ||!app.inHub(p)||p.isChangingDimension()||p.hasDisconnected()||!p.connection.hasClientLoaded()){
                nextFlyby.remove(id);
                if(old!=null)flights.remove(id).clear();
            }else if(old!=null){
                if(!old.advance(p,app.now,cfg.effect))flights.remove(id).clear();
            }else{
                long due=nextFlyby.computeIfAbsent(id,k->app.now+(demo?5:120+Math.floorMod(id.hashCode(),40)));
                if(app.now>=due&&p.containerMenu==p.inventoryMenu){
                    nextFlyby.put(id,app.now+2400);
                    flights.put(id,new Sleigh(p,app.now));
                }
            }
        }
    }
    void tick(Platform app,List<ServerPlayer> players){
        flybys(app,players);
        long epoch=System.currentTimeMillis()/1000;
        if(last==epoch)return;
        long before=last;last=epoch;
        var local=Instant.ofEpochSecond(epoch).atZone(cfg.zone);
        second=local.toLocalTime().toSecondOfDay();
        var theme=cfg.season(local.toLocalDate());
        HubSeason.active=theme;
        left=cfg.until(local,theme);
        if(preview!=null&&epoch-previewStart>22)preview=null;
        boolean resync=before==Long.MIN_VALUE||left==60||left==-12||cfg.time.equals("real")&&epoch%10==0;
        for(var p:players){
            boolean hub=app.inHub(p),demo=hub&&p.getUUID().equals(preview);
            var event=demo?previewTheme:theme;
            long remain=demo?10-(epoch-previewStart):left;
            if(hub&&resync)p.connection.send(p.level().clockManager().createFullSyncPacket());
            if(event==HubSeason.REGULAR)continue;
            if(remain==600)Platform.tell(p,event.title+" · 主城庆典将在 10 分钟后开始");
            if(remain==0||remain>0&&remain<=10){
                if(!app.seats.containsKey(p.getUUID())&&p.containerMenu==p.inventoryMenu){
                    p.connection.send(new ClientboundSetTitlesAnimationPacket(1,remain==0?50:14,4));
                    p.connection.send(new ClientboundSetSubtitleTextPacket(Component.empty()));
                    p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(remain==0?event.greeting:""+remain).withColor(0xffcc64)));
                }else if(remain==0)Platform.tell(p,event.greeting);
            }
            if(cfg.effect==0||app.seats.containsKey(p.getUUID()))continue;
            if(hub&&(remain<=0&&remain>=-10||epoch%90==0)){
                double x=p.getX()+10*Math.cos(epoch),y=p.getY()+14+(epoch%4),z=p.getZ()+10*Math.sin(epoch);
                p.level().sendParticles(p,ParticleTypes.FIREWORK,false,false,x,y,z,20*cfg.effect,.15,.15,.15,.55);
                p.level().sendParticles(p,event==HubSeason.NEW_YEAR?ParticleTypes.FLAME:ParticleTypes.SNOWFLAKE,false,false,x,y,z,12*cfg.effect,1,1,1,.15);
            }else if(epoch%4==0&&(hub||!app.arenas.hall(p.getUUID()).isEmpty()))
                p.level().sendParticles(p,event==HubSeason.NEW_YEAR?ParticleTypes.END_ROD:ParticleTypes.SNOWFLAKE,false,false,
                    p.getX(),p.getY()+3,p.getZ(),3*cfg.effect,2,.7,2,.01);
        }
    }
}
