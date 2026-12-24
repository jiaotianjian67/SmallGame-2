package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import static io.github.jiaotianjian67.smallgame.Schema.check;

/** Server-thread edit buffer. Coordinates are always relative to the original projection. */
final class MapDraft {
    final String id,template;
    final Properties data=new Properties();
    private final Deque<Properties> undo=new ArrayDeque<>();
    private BlockPos first;
    private int selecting=-1;
    RoomFacilities.Type type=RoomFacilities.Type.PASSAGE;
    boolean visible=true;
    int revision;
    MapDraft(String id,String template,String pool,String author,int min,int max,boolean large,BlockPos offset){
        check(id.matches("[a-z0-9_-]{1,40}"),"地图 ID 仅限小写字母、数字、横线或下划线");
        check(template.matches("[\\p{L}0-9_-]{1,48}"),"投影名无效");
        check(pool.matches("[a-z0-9_-]{1,40}"),"地图池无效");
        this.id=id;this.template=template;
        data.setProperty("template",template);data.setProperty("pool",pool);
        data.setProperty("title",id);data.setProperty("description",id);data.setProperty("author",author);
        data.setProperty("min",""+min);data.setProperty("max",""+max);
        data.setProperty("prebuilt","true");
        if(large)data.setProperty("pickupFloor","marked");
        data.setProperty("large",""+large);data.setProperty("offset",xyz(offset));
    }
    static String xyz(BlockPos p){return p.getX()+" "+p.getY()+" "+p.getZ();}
    static String region(BlockPos a,BlockPos b){
        return xyz(new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ())))+" "+
            xyz(new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ())));
    }
    private void remember(){
        if(undo.size()==32)undo.removeFirst();
        undo.addLast((Properties)data.clone());revision++;first=null;
    }
    void undo(){
        if(first!=null){first=null;return;}
        check(!undo.isEmpty(),"没有可撤销的操作");
        data.clear();data.putAll(undo.removeLast());revision++;
    }
    void config(String key,String value){
        check(Set.of("title","author","description","min","max").contains(key),"字段可用 title author description min max");
        if(key.equals("max")||key.equals("min")){
            check(value.matches("[0-9]{1,2}")&&Integer.parseInt(value)>=1&&Integer.parseInt(value)<=32,"人数范围 1–32");
        }else check(!value.isBlank()&&value.length()<=96&&value.chars().noneMatch(Character::isISOControl),"文本需要 1–96 字");
        remember();data.setProperty(key,value);
    }
    void device(String value){
        type=RoomFacilities.Type.valueOf(value.toUpperCase(Locale.ROOT));first=null;
    }
    private String key(String prefix,int limit){
        for(int i=1;i<=limit;i++)if(!data.containsKey(prefix+"."+i))return prefix+"."+i;
        throw new IllegalArgumentException("已达点位数量上限 "+limit);
    }
    String mark(int slot,BlockPos p){
        if(slot==0||slot==5||slot==6){
            if(first==null||selecting!=slot){
                selecting=slot;first=p.immutable();
                return (slot==6?"已选设施触发方块，请选择目标":"已选第一角，请选择另一角")+" · "+xyz(p);
            }
        }
        var start=first;
        String k=switch(slot){
            case 0->"bounds";case 2->key("spawn",32);case 3->key("pickup",96);
            case 4->"spectator.1";case 5->key("exclude",64);case 6->key("facility",64);
            default->throw new IllegalArgumentException("请使用标点工具");
        };
        String value=slot==0||slot==5?region(start,p):xyz(slot==6?start:p);
        if(slot!=0&&slot!=5)for(var other:data.stringPropertyNames())
            if(!other.equals(k)&&other.matches("(spawn|pickup|spectator|facility)[.].+")&&value.equals(data.getProperty(other)))
                throw new IllegalArgumentException("这里已有 "+other);
        remember();data.setProperty(k,value);
        if(slot==6)data.setProperty(k.replace("facility.","action."),type.name()+" "+xyz(p));
        return k+" · "+value;
    }
    Properties snapshot(String game,int dimension,int plot,String digest){
        var copy=(Properties)data.clone();
        copy.setProperty("@game",game);copy.setProperty("@dimension",""+dimension);
        copy.setProperty("@plot",""+plot);copy.setProperty("@digest",digest);
        copy.setProperty("@type",type.name());copy.setProperty("@visible",""+visible);
        if(first!=null)copy.setProperty("@first",selecting+" "+xyz(first));
        return copy;
    }
    void restore(Properties saved,int dimension){
        check((""+dimension).equals(saved.getProperty("@dimension")),"维度绑定已变化");
        for(String field:List.of("template","pool","offset","large","prebuilt"))
            check(data.getProperty(field).equals(saved.getProperty(field)),"投影或玩法配置已变化");
        saved.stringPropertyNames().stream().filter(k->!k.startsWith("@")).forEach(k->data.setProperty(k,saved.getProperty(k)));
        device(saved.getProperty("@type"));visible=Boolean.parseBoolean(saved.getProperty("@visible"));
        if(saved.containsKey("@first")){
            var a=saved.getProperty("@first").split(" ");
            selecting=Integer.parseInt(a[0]);first=MapLibrary.pos(a,1);
            check(Set.of(0,5,6).contains(selecting),"无效的选点工具");
        }
    }
    boolean pending(){return first!=null;}
    String text()throws IOException{
        check(!pending(),"请完成两点选择或先撤销");
        var out=new StringWriter();data.store(out,null);
        String text=out.toString().substring(out.toString().indexOf('\n')+1);
        check(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=65536,"地图配置超过 64 KiB");
        return text;
    }
}
