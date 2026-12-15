package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Room {
    record Mode(String id,String label,int from,int every) {
        boolean grants(int round){return from>0&&round>=from&&(round-from)%every==0;}
    }
    final List<Mode> modes;
    private Mode selected;
    private int lastRound;
    net.minecraft.server.level.ServerLevel matchLevel;
    final MatchItems items=new MatchItems();
    private final Set<UUID> charges=new HashSet<>();
    private final Map<UUID,Long> consumed=new HashMap<>();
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
        modes=modes(pack);
        selected=modes.isEmpty()?null:modes.getFirst();
    }
    static List<Mode> modes(Pack pack){
        var array=pack.data().getAsJsonObject("rules").getAsJsonArray("modes");
        if(array==null)return List.of();
        var result=new ArrayList<Mode>();
        for(var entry:array){
            var mode=entry.getAsJsonObject();
            var grant=mode.getAsJsonObject("grant");
            result.add(new Mode(mode.get("id").getAsString(),mode.get("label").getAsString(),
                grant==null?0:grant.get("from").getAsInt(),
                grant!=null&&grant.has("every")?grant.get("every").getAsInt():1));
        }
        return List.copyOf(result);
    }
    String modeLabel(){return selected==null?pack.mode():selected.label();}
    Mode selectedMode(){return selected;}
    UUID leader(){
        for(UUID id:members.keySet())if(!offline.containsKey(id))return id;
        return null;
    }
    void selectMode(UUID id,String mode){
        if(game!=null||finished)throw new IllegalStateException("开局后不能更改模式");
        if(!id.equals(leader()))throw new IllegalStateException("只有首位在线成员可以更改模式");
        Mode next=modes.stream().filter(m->m.id().equals(mode)).findFirst()
            .orElseThrow(()->new IllegalArgumentException("当前房间没有这个模式"));
        if(selected==next)return;
        selected=next;ready.clear();countdown=0;
    }
    void grantItems(){
        if(game==null||finished||game.done()){charges.clear();return;}
        if(selected==null||selected.from()==0)return;
        if(!charges.isEmpty())charges.removeIf(id->!game.alive(id));
        int round=game.round();
        if(round<=lastRound)return;
        lastRound=round;
        if(selected.grants(round))for(UUID id:members.keySet())
            if(!offline.containsKey(id)&&game.alive(id))charges.add(id);
    }
    boolean hasItem(UUID id){
        return charges.contains(id)&&!offline.containsKey(id)&&!finished&&!game.done()&&game.alive(id);
    }
    boolean consumeItem(UUID id,long tick){
        if(!hasItem(id)||tick<=consumed.getOrDefault(id,Long.MIN_VALUE))return false;
        charges.remove(id);consumed.put(id,tick);
        return true;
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
        charges.remove(id);consumed.remove(id);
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
        charges.clear();consumed.clear();items.clear();matchLevel=null;
        finished=true;return true;
    }
}
