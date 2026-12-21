package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Per-game draw compensation, independent of lobby points. No role data in public views. */
final class RoleHistory implements AutoCloseable {
    private final Path dir;
    private final Map<String,Map<UUID,RoleRound.Weight>> values=new HashMap<>();
    private final Map<String,Map<UUID,Odds>> last=new HashMap<>();
    record Odds(int attack,int investigate){
        Odds{if(attack<0||investigate<0||attack>100||investigate>100)throw new IllegalArgumentException("概率无效");}
        private static String show(int from,int to,int elapsed){
            int value=Math.round(from+(to-from)*Math.clamp(elapsed,0,20)/20f);
            return (from==to?"§7":from<to?"§a▲":"§c▼")+value+"%§r";
        }
        String display(Odds before,int elapsed){
            if(before==null)return "估计机会 · 杀手 "+attack+"% · 侦探 "+investigate+"%";
            return "估计机会 · 杀手 "+show(before.attack,attack,elapsed)+" · 侦探 "+show(before.investigate,investigate,elapsed);
        }
    }
    private final Set<UUID> started=new HashSet<>();
    private final Set<String> damaged=ConcurrentHashMap.newKeySet();
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    RoleHistory(Path root){dir=root.resolve("role-history");}
    private Path file(String game){
        if(!game.matches("[a-z0-9_-]{1,40}"))throw new IllegalArgumentException("游戏标识无效");
        return dir.resolve(game+".properties");
    }
    private Map<UUID,RoleRound.Weight> load(String game){
        var table=new HashMap<UUID,RoleRound.Weight>();
        var odds=new HashMap<UUID,Odds>();
        last.put(game,odds);
        var path=file(game);
        if(Files.notExists(path))return table;
        try(var reader=Files.newBufferedReader(path)){
            var data=new Properties();data.load(reader);
            var version=data.remove("format");
            if(!"1".equals(version)&&!"2".equals(version))throw new IOException("权重格式无效");
            for(String id:data.stringPropertyNames()){
                var pair=data.getProperty(id).split(",",-1);
                if(pair.length==4&&"2".equals(version))odds.put(UUID.fromString(id),new Odds(Integer.parseInt(pair[2]),Integer.parseInt(pair[3])));
                else if(pair.length!=2)throw new IOException("权重记录无效");
                table.put(UUID.fromString(id),new RoleRound.Weight(Integer.parseInt(pair[0]),Integer.parseInt(pair[1])));
            }
            return table;
        }catch(Exception bad){fail(game,bad);return new HashMap<>();}
    }
    private void fail(String game,Exception e){
        damaged.add(game);System.getLogger("SmallGame").log(System.Logger.Level.ERROR,"身份历史损坏或写入失败，保留文件 "+game,e);
    }
    Map<UUID,RoleRound.Weight> seats(String game,Collection<UUID> ids){
        var table=values.computeIfAbsent(game,this::load);
        if(damaged.contains(game))throw new IllegalStateException("身份历史不可用，请管理员检查");
        var result=new HashMap<UUID,RoleRound.Weight>();
        for(var id:ids)result.put(id,table.getOrDefault(id,RoleRound.DEFAULT));
        return Map.copyOf(result);
    }
    String estimate(Room room,UUID id){return estimate(room,id,20);}
    String estimate(Room room,UUID id,int elapsed){
        Map<UUID,RoleRound.Weight> weights;
        try{weights=seats(room.pack.id(),room.members.keySet());}
        catch(IllegalStateException damaged){return "身份历史不可用，请管理员检查";}
        var count=room.rolePlan.counts(room.selectedMode().id(),Math.max(room.minimum(),weights.size()));
        return odds(weights,id,count,Math.max(0,room.minimum()-weights.size())).display(last.get(room.pack.id()).get(id),elapsed);
    }
    private static Odds odds(Map<UUID,RoleRound.Weight> weights,UUID id,RolePlan.Counts count,int missing){
        var own=weights.get(id);
        int a=weights.values().stream().mapToInt(RoleRound.Weight::attack).sum();
        int b=weights.values().stream().mapToInt(RoleRound.Weight::investigate).sum();
        double x=Math.min(1,own.attack()*(double)count.attackers()/(a+missing));
        double y=Math.min(1-x,own.investigate()*(double)count.investigators()/(b+missing));
        return new Odds((int)Math.round(x*100),(int)Math.round(y*100));
    }
    void start(String game,UUID match,Collection<UUID> ids,RoleRound round){
        if(!started.add(match))return;
        var previous=seats(game,ids);
        var table=values.get(game);
        var odds=last.get(game);
        for(var id:ids)odds.put(id,odds(previous,id,round.counts,0));
        var saved=Map.copyOf(odds);
        for(var id:ids)table.put(id,previous.get(id).next(round.role(id)));
        var snapshot=Map.copyOf(table);
        io.execute(()->{
            if(damaged.contains(game))return;
            try{
                var data=new Properties();data.setProperty("format","2");
                snapshot.forEach((k,v)->{
                    var old=saved.get(k);
                    data.setProperty(k.toString(),v.attack()+","+v.investigate()+(old==null?"":","+old.attack+","+old.investigate));
                });
                Files.createDirectories(dir);
                var tmp=Files.createTempFile(dir,"weights",".tmp");
                try{
                    try(var out=Files.newBufferedWriter(tmp)){data.store(out,null);}
                    Files.move(tmp,file(game),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                }finally{Files.deleteIfExists(tmp);}
            }catch(Exception e){fail(game,e);}
        });
    }
    @Override public void close(){
        io.shutdown();
        try{if(!io.awaitTermination(30,TimeUnit.SECONDS))throw new IllegalStateException("身份历史写入超时");}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
