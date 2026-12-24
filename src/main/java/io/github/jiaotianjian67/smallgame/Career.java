package io.github.jiaotianjian67.smallgame;

import com.google.gson.Gson;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.CRC32;
import static java.nio.file.StandardOpenOption.*;

/** Server-thread index. The single disk worker receives immutable records only. */
final class Career implements AutoCloseable {
    record Entry(UUID player,String name,String result,long ticks,String detail,int points){
        Entry(UUID player,String name,String result,long ticks,String detail){this(player,name,result,ticks,detail,0);}
    }
    record Batch(UUID match,long date,String game,String title,String mode,int room,List<Entry> entries){}
    record History(long date,String title,String mode,int room,String result,long ticks,String detail){}
    static final class Totals {
        long games,wins,ticks,exits,points;
        String title;
        void add(String label,Entry e){
            title=label;games++;ticks+=e.ticks;points+=e.points;
            if(e.result.equals("胜利"))wins++;
            if(e.result.equals("退出"))exits++;
        }
    }
    static final class PlayerStats {
        String name;
        final Totals total=new Totals();
        final Map<String,Totals> games=new TreeMap<>();
        final List<History> recent=new ArrayList<>();
        private final Set<UUID> matches=new HashSet<>();
        void add(Batch b,Entry e){
            if(!matches.add(b.match))return;
            name=e.name;
            total.add("",e);
            games.computeIfAbsent(b.game,k->new Totals()).add(b.title,e);
            recent.addFirst(new History(b.date,b.title,b.mode,b.room,e.result,e.ticks,e.detail));
            if(recent.size()>100)recent.removeLast();
        }
    }
    private static final Gson JSON=new Gson();
    private final Map<UUID,PlayerStats> players=new HashMap<>();
    List<String> recordedNames(){return players.values().stream().map(p->p.name).filter(Objects::nonNull).sorted().toList();}
    private final Path path;
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    private volatile Exception failure;
    private List<UUID> order;
    private final Map<String,String> hallBoards=new HashMap<>();
    String hallBoard(String game){
        return hallBoards.computeIfAbsent(game,key->{
            var leaders=players.values().stream().filter(p->p.games.containsKey(key)&&p.games.get(key).games>0)
                .sorted(Comparator.<PlayerStats>comparingLong(p->p.games.get(key).wins).reversed().thenComparing(p->p.name))
                .limit(5).toList();
            if(leaders.isEmpty())return "§7暂无战绩";
            int rank=0,index=0;
            long previous=-1;
            var text=new StringJoiner("\n");
            for(var p:leaders){
                long wins=p.games.get(key).wins;
                index++;
                if(wins!=previous){rank=index;previous=wins;}
                text.add("§f"+rank+" · "+p.name+"  §e"+wins+" 胜");
            }
            return text.toString();
        });
    }
    private final Map<UUID,Integer> ranks=new HashMap<>();
    Career(Path root){
        path=root.resolve("results-v1.jsonl");
        try{
            Files.createDirectories(root);
            if(Files.notExists(path))return;
            try(var in=Files.newBufferedReader(path)){
                String line;
                while((line=in.readLine())!=null){
                    int i=line.indexOf(' ');
                    if(i<=0||!checksum(line.substring(i+1)).equals(line.substring(0,i)))throw new IOException("战绩校验失败");
                    var batch=JSON.fromJson(line.substring(i+1),Batch.class);
                    apply(batch);
                }
            }
            try(var file=FileChannel.open(path,READ)){
                if(file.size()>0){
                    var last=ByteBuffer.allocate(1);
                    file.read(last,file.size()-1);
                    if(last.get(0)!='\n')throw new IOException("战绩尾部不完整");
                }
            }
        }catch(Exception bad){fail(bad);}
    }
    private void fail(Exception e){
        failure=e;
        System.getLogger("SmallGame").log(System.Logger.Level.ERROR,"战绩只读，保留原文件，请核查 results-v1.jsonl",e);
    }
    boolean healthy(){return failure==null;}
    private static String checksum(String json){
        var crc=new CRC32();crc.update(json.getBytes(StandardCharsets.UTF_8));return Long.toHexString(crc.getValue());
    }
    private void apply(Batch b){
        for(var e:b.entries)players.computeIfAbsent(e.player,k->new PlayerStats()).add(b,e);
        order=null;hallBoards.clear();
    }
    void record(Batch b){
        if(!healthy()||b.entries.isEmpty())return;
        var fresh=b.entries.stream().filter(e->!players.containsKey(e.player)||!players.get(e.player).matches.contains(b.match)).toList();
        if(fresh.isEmpty())return;
        var snapshot=new Batch(b.match,b.date,b.game,b.title,b.mode,b.room,fresh);
        apply(snapshot);
        writer.execute(()->{
            if(!healthy())return;
            try(var channel=FileChannel.open(path,CREATE,WRITE,APPEND)){
                String json=JSON.toJson(snapshot);
                var bytes=StandardCharsets.UTF_8.encode(checksum(json)+" "+json+"\n");
                while(bytes.hasRemaining())channel.write(bytes);
                channel.force(true);
            }catch(Exception error){fail(error);}
        });
    }
    PlayerStats stats(UUID id){return players.containsKey(id)?players.get(id):new PlayerStats();}
    List<UUID> ranking(){
        if(order==null){
            order=players.keySet().stream().sorted(Comparator.<UUID>comparingLong(id->players.get(id).total.wins)
                .reversed().thenComparing(Comparator.naturalOrder())).toList();
            int rank=0;
            long previous=-1;
            for(int i=0;i<order.size();i++){
                var id=order.get(i);long points=players.get(id).total.wins;
                if(points!=previous){rank=i+1;previous=points;}
                ranks.put(id,rank);
            }
        }
        return order;
    }
    int rank(UUID id){ranking();return ranks.getOrDefault(id,0);}
    static String time(long ticks){
        long s=ticks/20;
        return (s>=3600?s/3600+"小时":"")+(s>=60?s/60%60+"分":"")+s%60+"秒";
    }
    @Override public void close(){
        writer.shutdown();
        try{if(!writer.awaitTermination(30,TimeUnit.SECONDS))fail(new IOException("战绩落盘超时"));}
        catch(InterruptedException e){Thread.currentThread().interrupt();fail(e);}
    }
}
