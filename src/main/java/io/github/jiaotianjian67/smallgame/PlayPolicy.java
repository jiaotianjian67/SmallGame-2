package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.io.IOException;
import java.util.*;

/** Read only at startup and explicit operator reload. A failed reload retains all previous rules. */
final class PlayPolicy {
    enum Action {ALLOW,WARN,DENY}
    private final Path file;
    private Map<String,Action> rules=Map.of();
    private Map<UUID,Set<String>> grants=Map.of();
    private final ArrayDeque<String> events=new ArrayDeque<>();
    int revision;
    PlayPolicy(Path root){file=root.resolve("fair-play.txt");}
    void reload() throws IOException {
        if(Files.notExists(file)){
            Files.createDirectories(file.getParent());
            Files.writeString(file,"""
                # rule <game or *> <mod or *> allow|warn|deny
                # deny blocks room entry only. Default: warn.
                rule * * warn
                # grant <uuid> status|gate|maintenance|audit|assets
                """,StandardOpenOption.CREATE_NEW);
        }
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>65536)throw new IOException("规则文件须为 64 KiB 以内的普通文件");
        var next=new HashMap<String,Action>();
        var access=new HashMap<UUID,Set<String>>();
        int line=0;
        for(String raw:Files.readAllLines(file)){
            line++;
            String text=raw.strip();
            if(text.isEmpty()||text.startsWith("#"))continue;
            String[] a=text.split("\\s+");
            try{
                if(a.length==4&&a[0].equals("rule")&&(a[1].equals("*")||a[1].matches("[a-z][a-z0-9_]{0,23}"))
                    &&(a[2].equals("*")||FairPlay.IDS.contains(a[2]))){
                    if(next.putIfAbsent(a[1]+":"+a[2],Action.valueOf(a[3].toUpperCase(Locale.ROOT)))==null)continue;
                }
                if(a.length==3&&a[0].equals("grant")&&Set.of("status","gate","maintenance","audit","assets").contains(a[2])){
                    UUID id=UUID.fromString(a[1]);
                    if(id.toString().equalsIgnoreCase(a[1])&&access.computeIfAbsent(id,k->new HashSet<>()).add(a[2]))continue;
                }
            }catch(IllegalArgumentException ignored){}
            throw new IOException("无效或重复规则，第 "+line+" 行");
        }
        rules=Map.copyOf(next);grants=Map.copyOf(access);revision++;
    }
    boolean granted(UUID id,String permission){return id!=null&&grants.getOrDefault(id,Set.of()).contains(permission);}
    Action action(String game,String mod){
        for(String key:List.of(game+":"+mod,game+":*","*:"+mod,"*:*")){
            Action a=rules.get(key);if(a!=null)return a;
        }
        return Action.WARN;
    }
    String denied(String game,long flags,boolean maintenance){
        if(maintenance)return "维护期间不能参赛，请先 /sg maintenance off";
        for(long left=flags&FairPlay.VALID;left!=0;left&=left-1){
            String id=FairPlay.IDS.get(Long.numberOfTrailingZeros(left));
            if(action(game,id)==Action.DENY)return "本玩法限制模组 "+id+"，请停用后重新连接";
        }
        return "";
    }
    void record(long tick,UUID player,String text){
        if(events.size()>=128)events.removeFirst();
        events.addFirst(tick+" "+player.toString().substring(0,8)+" "+text);
    }
    String recent(){return events.isEmpty()?"暂无事件":String.join("\n",events.stream().limit(5).toList());}
}
