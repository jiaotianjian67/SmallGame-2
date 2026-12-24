package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.regex.Pattern;

/** A disabled master/category always wins. Slots are local resource identifiers, never URLs. */
final class Playlist {
    static final int SIZE=5;
    private static final Pattern KEY=Pattern.compile("(hall|ready|play|event)([.][a-z][a-z0-9_]{0,23})?");
    static boolean valid(String key){return KEY.matcher(key).matches();}
    private final Map<String,Integer> flags=new HashMap<>();
    void read(Properties p){
        flags.clear();
        for(String k:p.stringPropertyNames())if(k.startsWith("mix.")&&flags.size()<256&&valid(k.substring(4))){
            try{
                int v=Integer.parseInt(p.getProperty(k));
                if(v>=0&&v<=383&&(v>>6)<=SIZE)flags.put(k.substring(4),v);
            }catch(NumberFormatException ignored){}
        }
    }
    void write(Properties p){flags.forEach((k,v)->p.setProperty("mix."+k,v.toString()));}
    boolean on(String key,int slot){return (flags.getOrDefault(key,0)&(1<<slot))==0;}
    boolean allowed(String key){
        int dot=key.indexOf('.');
        return dot>0&&on(key.substring(0,dot),0)&&on(key,0);
    }
    int pinned(String key){return flags.getOrDefault(key,0)>>6;}
    private void set(String key,int v){
        if(v==0)flags.remove(key);
        else if(flags.size()<256||flags.containsKey(key))flags.put(key,v);
    }
    void toggle(String key,int slot){
        int v=flags.getOrDefault(key,0)^(1<<slot);
        if(slot>0&&pinned(key)==slot)v&=63;
        set(key,v);
    }
    void pin(String key,int slot){
        int next=pinned(key)==slot?0:slot;
        int v=flags.getOrDefault(key,0)&63;
        set(key,(next==0?v:v&~(1<<slot))|(next<<6));
    }
    int pick(String key,int available,int last){
        if(!allowed(key))return 0;
        int usable=available&~flags.getOrDefault(key,0)&62;
        if(usable==0)return 0;
        int fixed=pinned(key);
        if((usable&(1<<fixed))!=0)return fixed;
        int next=usable&(-1<<(last+1));
        return Integer.numberOfTrailingZeros(next==0?usable:next);
    }
}
