package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;

/** Append-only public Java names. All mutations run on the server thread. */
final class PlayerRoster {
    static final int BATCH=64;
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{1,16}");
    private final List<String> names=new ArrayList<>();
    private final Set<String> keys=new HashSet<>();
    private final Path file;
    private int saved;
    private boolean writable=true;
    PlayerRoster(Path root,Path cache,Collection<String> known){
        file=root.resolve("player-roster.txt");
        try{
            Files.createDirectories(root);
            if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("invalid roster path");
                try(var reader=Files.newBufferedReader(file)){
                    for(String line;(line=reader.readLine())!=null;)add(line);
                }
            }
            saved=size();
        }catch(IOException ex){
            writable=false;
            LoggerFactory.getLogger("smallgame").error("Cannot read player roster, keeping existing file",ex);
        }
        var world=root.getParent();
        if(Files.isRegularFile(cache,LinkOption.NOFOLLOW_LINKS))try(var in=Files.newBufferedReader(cache)){
            var rows=JsonParser.parseReader(in).getAsJsonArray();
            // The cache can include lookup-only entries. Require evidence in this world.
            for(int i=rows.size()-1;i>=0;i--){
                try{
                    var row=rows.get(i).getAsJsonObject();
                    String data=UUID.fromString(row.get("uuid").getAsString())+".dat";
                    if(Files.isRegularFile(world.resolve("players/data").resolve(data),LinkOption.NOFOLLOW_LINKS)
                        ||Files.isRegularFile(world.resolve("playerdata").resolve(data),LinkOption.NOFOLLOW_LINKS))
                        add(row.get("name").getAsString());
                }catch(RuntimeException ignored){}
            }
        }catch(IOException|RuntimeException ex){
            LoggerFactory.getLogger("smallgame").warn("Player cache unavailable for roster import");
        }
        known.forEach(this::add);
        flush();
    }
    // Only the project's reserved fixture accounts. Real players may start with SG.
    private static final Pattern FIXTURE=Pattern.compile(
        "SG(?:Observer|Prober|Audio|Probe[A-G]|Menu2[3567]|Other26|Hub(?:28|29|30)|Pair29|View(?:31|33)[AB]|Default33|Home34[ABC]|3[567](?:E[bd]|V[ac])|37(?:N(?:[3-9]|1[01])|[AB])|W{14}|Rec165|[EV][1-6]|Viewer|Third|Fourth|Enhanced|Vanilla)",Pattern.CASE_INSENSITIVE);
    static boolean fixture(String name){return name!=null&&FIXTURE.matcher(name).matches();}
    private void add(String name){
        if(name!=null&&NAME.matcher(name).matches()&&!fixture(name)&&keys.add(name.toLowerCase(Locale.ROOT)))names.add(name);
    }
    void join(String name){add(name);flush();}
    void flush(){
        if(!writable||saved==size())return;
        try{
            Files.write(file,names.subList(saved,size()),StandardOpenOption.CREATE,StandardOpenOption.APPEND,LinkOption.NOFOLLOW_LINKS);
            saved=size();
        }catch(IOException ex){
            LoggerFactory.getLogger("smallgame").error("Player roster append failed, will retry",ex);
        }
    }
    int size(){return names.size();}
    List<String> batch(int offset){return List.copyOf(names.subList(offset,Math.min(size(),offset+BATCH)));}
}
