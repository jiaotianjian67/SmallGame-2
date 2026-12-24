package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Server-thread only. Only confirmed relationships survive shutdown. */
final class Social {
    private final Path path;
    private final Map<UUID,Map<UUID,String>> friends=new HashMap<>();
    private record Offer(UUID sender,UUID recipient,String kind){}
    private final Map<Offer,Long> offers=new HashMap<>();
    private final Map<UUID,LinkedHashSet<UUID>> teams=new HashMap<>();
    private boolean readOnly;
    enum Option {
        FRIEND("好友申请"), PARTY("组队邀请"), ROOM("房间邀请"), WATCH("好友观战入口"), STATUS("社交详细状态"), ALERT("邀请聊天提醒"), INTRO("开场镜头");
        final String title;
        Option(String title){this.title=title;}
    }
    private final Map<UUID,Integer> disabled=new HashMap<>();
    private Path settings(UUID id){return path.resolveSibling("social-settings").resolve(id+".txt");}
    void load(UUID id){
        Path file=settings(id);
        disabled.remove(id);
        try{
            if(Files.notExists(file))return;
            if(Files.size(file)>16)throw new IOException();
            int mask=Integer.parseInt(Files.readString(file).trim());
            if(mask<0||mask>=(1<<Option.values().length))throw new IOException();
            disabled.put(id,mask);
        }catch(IOException|NumberFormatException e){disabled.put(id,-1);}
    }
    boolean allows(UUID id,Option option){return (disabled.getOrDefault(id,0)&1<<option.ordinal())==0;}
    void toggle(UUID id,Option option){
        int before=disabled.getOrDefault(id,0);
        require(before>=0,"社交设置损坏，请联系管理员");
        int next=before^(1<<option.ordinal());
        var file=settings(id);
        var tmp=file.resolveSibling(id+".tmp");
        try{
            Files.createDirectories(file.getParent());
            Files.writeString(tmp,Integer.toString(next));
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException ex){throw new IllegalStateException("社交设置保存失败，保留原设置");}
        disabled.put(id,next);
        if(!allows(id,option)&&(option==Option.FRIEND||option==Option.PARTY))
            offers.keySet().removeIf(o->o.recipient.equals(id)&&o.kind.equalsIgnoreCase(option.name()));
    }
    void checkRoom(UUID id){require(allows(id,Option.ROOM),"对方已关闭房间邀请");}
    long seconds(UUID from,UUID to,String kind,long now){
        return Math.ceilDiv(Math.max(0L,offers.getOrDefault(new Offer(from,to,kind),now)-now),20L);
    }
    Social(Path root){
        path=root.resolve("friends.tsv");
        if(!Files.exists(path))return;
        try(var lines=Files.newBufferedReader(path)){
            String line;
            while((line=lines.readLine())!=null){
                var f=line.split("\t",-1);
                if(f.length!=4)throw new IOException();
                var a=UUID.fromString(f[0]);var b=UUID.fromString(f[1]);
                if(a.equals(b)||has(a,b)||!valid(f[2])||!valid(f[3]))throw new IOException();
                link(a,f[2],b,f[3]);
            }
        }catch(IOException|IllegalArgumentException e){
            friends.clear();readOnly=true;
            SmallGame.LOG.error("好友记录异常，已保留原件并停用好友写入");
        }
    }
    private static boolean valid(String name){
        return !name.isBlank()&&name.length()<=64&&name.chars().noneMatch(Character::isISOControl);
    }
    Map<UUID,String> list(UUID id){return Map.copyOf(friends.getOrDefault(id,Map.of()));}
    boolean has(UUID id,UUID target){return friends.getOrDefault(id,Map.of()).containsKey(target);}
    private void link(UUID a,String x,UUID b,String y){
        friends.computeIfAbsent(a,k->new HashMap<>()).put(b,y);
        friends.computeIfAbsent(b,k->new HashMap<>()).put(a,x);
    }
    private void unlink(UUID a,UUID b){
        friends.get(a).remove(b);friends.get(b).remove(a);
        if(friends.get(a).isEmpty())friends.remove(a);
        if(friends.get(b).isEmpty())friends.remove(b);
    }
    private void save(){
        require(!readOnly,"好友记录异常，请联系管理员");
        var temp=path.resolveSibling("friends.tsv.tmp");
        try{
            Files.createDirectories(path.getParent());
            try(var out=Files.newBufferedWriter(temp)){
                for(var a:friends.keySet())for(var b:friends.get(a).keySet())if(a.compareTo(b)<0)
                    out.write(a+"\t"+b+"\t"+friends.get(b).get(a)+"\t"+friends.get(a).get(b)+"\n");
            }
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException e){throw new IllegalStateException("好友保存失败，操作已撤销",e);}
    }
    static void require(boolean condition,String error){if(!condition)throw new IllegalStateException(error);}
    boolean pending(UUID from,UUID to,String kind,long now){
        return offers.getOrDefault(new Offer(from,to,kind),Long.MIN_VALUE)>now;
    }
    List<UUID> inbox(UUID to,long now){
        return offers.entrySet().stream().filter(e->e.getValue()>now&&e.getKey().recipient.equals(to))
            .map(e->e.getKey().sender).distinct().sorted().toList();
    }
    void offer(UUID a,UUID b,String kind,long now){
        require(!a.equals(b),"不能邀请自己");
        require(kind.equals("friend")||kind.equals("party"),"邀请类型无效");
        require(allows(b,kind.equals("friend")?Option.FRIEND:Option.PARTY),"对方已关闭此类邀请");
        if(kind.equals("friend"))require(!has(a,b)&&!readOnly,"已经是好友或好友服务不可用");
        if(kind.equals("party"))require(leader(a)&&!teams.containsKey(b),"需由队长邀请未组队玩家");
        offers.values().removeIf(end->end<=now);
        var key=new Offer(a,b,kind);
        require(offers.size()<1024&&!offers.containsKey(key),"邀请尚未过期或已达上限");
        offers.put(key,now+1200);
    }
    void reply(UUID a,UUID b,String kind,long now){
        Long end=offers.remove(new Offer(b,a,kind));
        require(end!=null&&end>now,"申请不存在或已过期");
    }
    void accept(UUID a,String x,UUID b,String y,long now){
        require(valid(x)&&valid(y)&&!has(a,b)&&list(a).size()<100&&list(b).size()<100,"已是好友、名称无效或好友已满");
        reply(a,b,"friend",now);
        link(a,x,b,y);
        try{save();}catch(RuntimeException e){unlink(a,b);throw e;}
        offers.remove(new Offer(a,b,"friend"));
    }
    void forget(UUID a,UUID b){
        require(has(a,b),"没有这个好友");
        var x=friends.get(b).get(a);var y=friends.get(a).get(b);
        unlink(a,b);
        try{save();}catch(RuntimeException e){link(a,x,b,y);throw e;}
    }
    boolean grouped(UUID id){return teams.containsKey(id);}
    boolean leader(UUID id){return grouped(id)&&teams.get(id).getFirst().equals(id);}
    List<UUID> roster(UUID id){return grouped(id)?List.copyOf(teams.get(id)):List.of(id);}
    void create(UUID id){
        require(!grouped(id),"已在队伍中");
        teams.put(id,new LinkedHashSet<>(List.of(id)));
    }
    void join(UUID id,UUID captain,long now){
        require(!grouped(id)&&leader(captain)&&teams.get(captain).size()<24,"队伍变化或已满");
        reply(id,captain,"party",now);
        var team=teams.get(captain);
        team.add(id);teams.put(id,team);
        offers.keySet().removeIf(o->o.kind.equals("party")&&o.recipient.equals(id));
    }
    void manage(UUID captain,String action,UUID id){
        require(leader(captain),"仅队长可操作");
        var team=teams.get(captain);
        if(action.equals("disband"))for(var member:team)teams.remove(member);
        else{
            require(!captain.equals(id)&&team.contains(id),"请选择其他队员");
            if(action.equals("kick")){leave(id);return;}
            require(action.equals("transfer"),"未知队伍操作");
            team.addFirst(id);
        }
        offers.keySet().removeIf(o->o.sender.equals(captain)&&o.kind.equals("party"));
    }
    void leave(UUID id){
        var team=teams.remove(id);
        if(team!=null)team.remove(id);
        offers.keySet().removeIf(o->o.kind.equals("party")&&o.sender.equals(id));
    }
    void disconnect(UUID id){
        disabled.remove(id);
        leave(id);
        offers.keySet().removeIf(o->o.sender.equals(id)||o.recipient.equals(id));
    }
    record Choice(String room,int occupied,int capacity,int minimum,long since){
        Choice(String room,int occupied,int capacity){this(room,occupied,capacity,capacity,0);}
        int missing(int size){return Math.max(0,minimum-occupied-size);}
    }
    static Comparator<Choice> order(int size){
        return Comparator.comparing((Choice c)->c.occupied==0)
            .thenComparingInt(c->c.missing(size)).thenComparingLong(Choice::since)
            .thenComparing(Comparator.comparingInt(Choice::occupied).reversed()).thenComparing(Choice::room);
    }
    static Choice pick(List<Choice> choices,int size,boolean random,Random rng){
        var games=new LinkedHashMap<String,Choice>();
        var priority=order(size);
        if(!random)priority=Comparator.comparingInt(Choice::occupied).reversed().thenComparing(priority);
        for(var c:choices)if(c.capacity-c.occupied>=size){
            String key=random?c.room.split(":")[0]:"";
            games.merge(key,c,java.util.function.BinaryOperator.minBy(priority));
        }
        require(!games.isEmpty(),"暂无能容纳全队的准备房间");
        return List.copyOf(games.values()).get(rng.nextInt(games.size()));
    }
}
