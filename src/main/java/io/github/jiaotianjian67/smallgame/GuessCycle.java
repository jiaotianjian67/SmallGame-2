package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardCopyOption.*;

/** Shared by rooms on the server thread. Only committed picks advance the cycle. */
final class GuessCycle {
    static final int MAX_ROWS=1280; // Even 48-character keys plus CRLF fit the 64 KiB history.
    private final Path file;
    private final Set<String> seen=new LinkedHashSet<>();
    GuessCycle(Path file){
        this.file=file;
        if(file==null||Files.notExists(file))return;
        try{
            if(Files.size(file)>65536)throw new IOException("题目记录过大");
            for(String key:Files.readAllLines(file)){
                if(!key.matches("[a-z][a-z0-9_]{0,47}"))throw new IOException("题目记录损坏");
                seen.add(key);
            }
        }catch(IOException ex){throw new UncheckedIOException("读取出题记录失败",ex);}
    }
    int count(){return seen.size();}
    List<GuessPlan.Card> remaining(List<GuessPlan.Card> pool){
        var left=pool.stream().filter(c->!seen.contains(c.key())).toList();
        return left.isEmpty()?pool:left;
    }
    boolean mark(List<GuessPlan.Card> pool,GuessPlan.Card card){
        if(seen.contains(card.key())){
            if(pool.stream().anyMatch(c->!seen.contains(c.key())))return false;
            seen.clear();
        }
        if(seen.size()>=MAX_ROWS){
            var active=new HashSet<String>();
            for(var c:pool)active.add(c.key());
            seen.retainAll(active);
        }
        seen.add(card.key());
        if(file!=null){
            try{
                Files.createDirectories(file.getParent());
                Path temp=file.resolveSibling(file.getFileName()+".tmp");
                Files.write(temp,seen);
                try{Files.move(temp,file,ATOMIC_MOVE,REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException e){Files.move(temp,file,REPLACE_EXISTING);}
            }catch(IOException ex){
                SmallGame.LOG.error("保存出题记录失败，本次仍按内存记录去重",ex);
            }
        }
        return true;
    }
}
