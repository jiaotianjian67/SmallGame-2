package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.security.MessageDigest;
import java.io.*;

/** Immutable local inventory. No public file server, URL or arbitrary paths. */
record AssetIndex(Map<String,AssetIndex.Item> items,long bytes){
    record Item(long size,String hash){}
    static final AssetIndex EMPTY=new AssetIndex(Map.of(),0);
    static final List<String> MODULES=List.of("base","games","holiday","music","sounds");
    static AssetIndex scan(Path root)throws Exception{
        if(Files.isSymbolicLink(root))throw new IOException("资源目录不能是链接");
        Files.createDirectories(root);
        var map=new TreeMap<String,Item>();
        var digest=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[65536];
        long total=0;
        int nodes=0;
        for(String group:MODULES){
            Path dir=root.resolve(group);
            if(Files.isSymbolicLink(dir))throw new IOException("资源模块不能是链接");
            Files.createDirectories(dir);
            try(var files=Files.walk(dir,6)){
                for(var it=files.iterator();it.hasNext();){
                    Path path=it.next();
                    if(++nodes>4096)throw new IOException("资源条目超限");
                    var attr=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                    if(attr.isDirectory()){
                        if(dir.relativize(path).getNameCount()>=6)throw new IOException("资源目录层级过深");
                        continue;
                    }
                    if(!attr.isRegularFile()||attr.isSymbolicLink())throw new IOException("仅允许普通资源文件");
                    String key=root.relativize(path).toString().replace('\\','/');
                    if(!key.matches("[a-z0-9_./-]{1,160}\\.(png|json|ogg|mcmeta)")||
                        ((group.equals("music")||group.equals("sounds"))&&!key.endsWith(".ogg")))
                        throw new IOException("资源路径或格式不支持 "+key);
                    if(attr.size()<=0||attr.size()>32L<<20||(total+=attr.size())>256L<<20)throw new IOException("资源大小超限");
                    long count=0;
                    try(var in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
                        for(int n;(n=in.read(buffer))!=-1;){
                            if((count+=n)>attr.size()||Thread.currentThread().isInterrupted())throw new IOException("资源扫描中断");
                            digest.update(buffer,0,n);
                        }
                    }
                    if(count!=attr.size()||!Files.getLastModifiedTime(path,LinkOption.NOFOLLOW_LINKS).equals(attr.lastModifiedTime()))
                        throw new IOException("资源仍在写入，请稍后重试");
                    map.put(key,new Item(count,HexFormat.of().formatHex(digest.digest())));
                }
            }
        }
        return new AssetIndex(Map.copyOf(map),total);
    }
    String summary(){return "资源 "+items.size()+" 项 "+bytes+" B";}
}
