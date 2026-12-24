package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** Private snapshots. Never place unfinished properties in the live map catalog. */
final class StudioDrafts {
    private final Path folder;
    StudioDrafts(Path root){folder=root.resolve("workshop");}
    private Path directory(UUID owner)throws IOException{
        Path path=folder;
        for(String part:List.of("", "drafts",owner.toString())){
            path=path.resolve(part);
            if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(path);
            check(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS),"草稿目录无效");
        }
        return path;
    }
    Path file(UUID owner,String id)throws IOException{
        check(id.matches("[a-z0-9_-]{1,40}"),"草稿 ID 无效");
        return directory(owner).resolve(id+".properties");
    }
    List<String> list(UUID owner)throws IOException{
        try(var files=Files.list(directory(owner))){
            return files.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                .map(p->p.getFileName().toString()).filter(s->s.matches("[a-z0-9_-]{1,40}[.]properties"))
                .map(s->s.substring(0,s.length()-11)).sorted().limit(64).toList();
        }
    }
    Properties load(UUID owner,String id)throws IOException{
        var path=file(owner,id);
        check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&Files.size(path)<=131072,"找不到有效草稿");
        var data=new Properties();
        try(var reader=Files.newBufferedReader(path)){data.load(reader);}
        return data;
    }
    void save(UUID owner,String id,Properties data)throws IOException{
        var path=file(owner,id);
        var tmp=Files.createTempFile(path.getParent(),"snapshot-",".tmp");
        try{
            try(var writer=Files.newBufferedWriter(tmp)){data.store(writer,null);}
            check(Files.size(tmp)<=131072,"草稿过大");
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    static String digest(SceneBlocks cells)throws Exception{
        var md=java.security.MessageDigest.getInstance("SHA-256");
        try(var out=new DataOutputStream(new java.security.DigestOutputStream(OutputStream.nullOutputStream(),md))){
            var seen=new BitSet();
            for(int i=0;i<cells.size();i++){
                int key=cells.index(i);
                out.writeLong(cells.pos(i).asLong());out.writeInt(key);
                if(!seen.get(key)){out.writeUTF(cells.state(i).toString());seen.set(key);}
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }
}
