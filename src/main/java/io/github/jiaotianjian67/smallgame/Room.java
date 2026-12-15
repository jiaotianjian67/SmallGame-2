package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Room {
    final Pack pack;
    final int slot;
    final String key;
    final Map<UUID,String> members=new LinkedHashMap<>();
    final Set<UUID> ready=new HashSet<>();
    final Map<UUID,Long> offline=new HashMap<>();
    final Map<UUID,Foot> suspended=new HashMap<>();
    final Set<UUID> benched=new HashSet<>();
    long countdown,start;
    Game game;
    boolean finished;
    final UUID match=UUID.randomUUID();
    Room(Pack pack,int slot){
        this.pack=pack;this.slot=slot;key=pack.id()+":"+slot;
    }
    String unavailable(Pack current){
        if(current==null)return "已停用";
        if(!current.hash().equals(pack.hash()))return "旧版房间";
        if(game!=null)return "比赛中";
        if(members.size()>=pack.max())return "已满";
        return "";
    }
    void add(UUID id,String name,Pack current){
        String reason=unavailable(current);
        if(!reason.isEmpty())throw new IllegalStateException(reason);
        if(members.putIfAbsent(id,name)!=null)throw new IllegalStateException("已占座");
        countdown=0;
    }
    void ready(UUID id,boolean yes,long now){
        if(game!=null||!members.containsKey(id))throw new IllegalStateException("当前阶段无法准备");
        if(yes)ready.add(id);else ready.remove(id);
        evaluate(now);
    }
    void evaluate(long now){
        if(members.size()<pack.min()||ready.size()!=members.size()||!offline.isEmpty())countdown=0;
        else if(countdown==0)countdown=now+20L*pack.countdown();
    }
    void remove(UUID id,long now){
        members.remove(id);ready.remove(id);offline.remove(id);suspended.remove(id);
        if(game!=null)game.quit(id,now);else evaluate(now);
    }
    void begin(long now){
        evaluate(now);
        if(countdown==0||countdown>now||game!=null)throw new IllegalStateException("开局条件变化");
        start=now;game=new Game(pack,List.copyOf(members.keySet()),now,match.getLeastSignificantBits());
    }
    boolean finish(){
        if(finished)return false;
        finished=true;return true;
    }
}
