package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Slot numbers are zero-based. */
final class Lobby {
    static final int GAMES_PER_PAGE=21;
    static int pages(int games){return Math.max(1,Math.ceilDiv(games,GAMES_PER_PAGE));}
    static <T> void pin(List<T> items,java.util.Set<String> stars,java.util.function.Function<T,String> key){
        if(stars.isEmpty())return;
        var order=new java.util.HashMap<String,Integer>();
        for(String id:stars)order.put(id,order.size());
        items.sort(java.util.Comparator.comparingInt(t->order.getOrDefault(key.apply(t),Integer.MAX_VALUE)));
    }
    static final List<Button> tabs=List.of(
        new Button("游戏中心","directory","minecraft:compass"),
        new Button("个人中心","profile","minecraft:player_head"),
        new Button("社交中心","social","minecraft:campfire"),
        new Button("房间中心","occupied","minecraft:ender_eye"),
        new Button("设置中心","settings","minecraft:repeater"));

    static int targetSlot(String key){
        int colon=key.indexOf(':');
        if(colon<=0||colon!=key.length()-2||key.charAt(colon+1)<'1'||key.charAt(colon+1)>'4')
            throw new IllegalArgumentException("房号应为 游戏ID:1–4");
        return key.charAt(colon+1)-'0';
    }
    static boolean enterHallOnSelection(boolean seated,String hall){
        return false;
    }
    static String roomParent(String source){
        return switch(source){case "lobby","occupied"->source;default->"detail";};
    }
    static String parent(String page,String roomParent,String confirmParent){
        return switch(page){
            case "room","controls"->roomParent;
            case "confirm"->switch(confirmParent){
                case "detail","occupied","room","controls","hud"->confirmParent;
                default->"lobby";
            };
            case "result","modes"->"detail";
            case "points","history","playtime"->"profile";
            case "server"->"settings";
            case "people"->"social";
            case "contact"->"people";
            default->"lobby";
        };
    }
    static int slot(String action){
        return switch(action){
            case "directory"->0;
            case "profile"->1;
            case "social"->3;
            case "occupied"->6;
            case "settings"->8;
            default->-1;
        };
    }
    static boolean directory(String page){return tiles(page)||page.equals("lobby")||page.equals("occupied");}
    static boolean tiles(String page){return socialPage(page)||page.equals("gates");}
    static boolean socialPage(String page){return page.equals("social")||page.equals("people")||page.equals("contact");}
    static String action(Field field){
        if(field.id().startsWith("do:"))return field.id().substring(3);
        String id=field.id();
        if(id.startsWith("game_"))return "detail "+id.substring(5);
        if(id.startsWith("seat_"))return "join "+id.substring(5);
        return "";
    }
    static int rowSlot(int index){return 19+2*index;}
    static List<Room> occupied(Collection<Room> rooms){
        return rooms.stream().filter(r->r.members.size()>r.offline.size())
            .sorted(Comparator.comparing(r->r.key)).toList();
    }
    // Overlapping windows keep a continuous scrollbar without exceeding the frame budget.
    static final int WINDOW=32, STEP=16;
    static int lastWindow(int count){return Math.max(0,Math.ceilDiv(count-WINDOW,STEP));}
    static void roomRow(List<Field> fields,List<Button> buttons,Pack pack,int slot,Room other,Room current,String reason,boolean occupied){
        Pack pinned=other==null?pack:other.pack;
        boolean mine=other!=null&&other==current;
        int count=other==null?0:other.members.size();
        int online=other==null?0:count-other.offline.size();
        boolean watch=other!=null&&other.watchable();
        String status=mine?"当前房间":!reason.isEmpty()?reason:watch?"比赛中 · 可观战":other!=null&&other.countdown>0?"倒计时中":"可加入";
        String label=(occupied?pinned.name()+" · ":"")+slot+" 号房";
        String mode=other==null?pinned.mode():other.modeLabel();
        String value=count+"/"+(other==null?pinned.max():other.maximum())+" 人"+(online<count?"（在线 "+online+"）":"")+" · "+mode+" · "+status;
        var field=new Field("seat_"+pack.id()+":"+slot,label,value,pinned.icon());
        fields.add(field);
        if(mine||reason.isEmpty()){
            String name=mine?"返回房间":watch?"观战":current==null?"进入":"切换";
            buttons.add(new Button(name,action(field),mine?"minecraft:ender_pearl":"minecraft:lime_dye"));
        }
    }
    static void room(List<Field> fields,List<Button> buttons,Room r,Room current,String reason){
        boolean mine=r==current;
        int count=r.members.size(), online=count-r.offline.size();
        String status=reason.isEmpty()?(r.watchable()?"比赛中 · 可观战":r.countdown>0?"倒计时中":"可加入"):reason;
        String label=r.pack.name()+" · "+r.slot+" 号房";
        String value=r.modeLabel()+" · "+count+"/"+r.maximum()+" 人"
            +(online<count?"（在线 "+online+"）":"")+" · "+status;
        Field tile=new Field("seat_"+r.key,label,value,r.pack.icon());
        fields.add(tile);
        if(mine||reason.isEmpty())buttons.add(new Button((mine?"返回 ":r.watchable()?"观战 ":current==null?"加入 ":"切换至 ")+label,action(tile),tile.icon()));
    }

}
