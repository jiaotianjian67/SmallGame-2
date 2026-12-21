package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.*;

/** One leased procedural room. Runtime mutations never replace the round baseline. */
final class RoomSurface<K,V> {
    enum Phase { RETIRE, RESET, RELEASE }
    private static final class Cell<V> {
        final V original;
        V initial,current;
        long round;
        Cell(V before){original=initial=current=before;}
    }
    private final Map<K,Cell<V>> cells=new LinkedHashMap<>();
    private final Set<K> dirty=new LinkedHashSet<>();
    private long round=1;
    private Phase phase;
    private Iterator<K> cursor;
    void next(){
        if(cursor!=null||!dirty.isEmpty())throw new IllegalStateException("场地尚未复位");
        round++;
    }
    int size(){return cells.size();}
    V original(K key,V actual){
        var c=cells.get(key);
        if(c==null)return actual;
        if(!Objects.equals(actual,c.current))throw new IllegalStateException("场地有外部修改，保留并隔离 "+key);
        return c.original;
    }
    void put(K key,V actual,V state,boolean initial,BiConsumer<K,V> write){
        original(key,actual);
        var c=cells.computeIfAbsent(key,k->new Cell<>(actual));
        if(!Objects.equals(actual,state))write.accept(key,state);
        c.current=state;
        if(initial){c.initial=state;c.round=round;}
        else dirty.add(key);
    }
    boolean drain(Phase mode,int budget,Function<K,V> read,BiConsumer<K,V> write){
        if(cursor==null||phase!=mode){
            phase=mode;
            cursor=(mode==Phase.RESET?dirty:cells.keySet()).iterator();
        }
        int reads=budget*16;
        while(budget>0&&reads-->0&&cursor.hasNext()){
            K key=cursor.next();
            var c=cells.get(key);
            if(mode==Phase.RETIRE&&c.round==round)continue;
            V actual=read.apply(key);
            try{
                original(key,actual);
                V target=mode==Phase.RESET?c.initial:c.original;
                if(!Objects.equals(actual,target)){write.accept(key,target);budget--;}
                c.current=target;
                if(mode==Phase.RESET&&c.round!=round)cells.remove(key);
                cursor.remove();
            }catch(RuntimeException failure){cursor=null;throw failure;}
        }
        if(cursor.hasNext())return false;
        cursor=null;
        if(mode==Phase.RELEASE)dirty.clear();
        return true;
    }
}
