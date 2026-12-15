package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Slot numbers are zero-based. Keep the middle four slots completely empty. */
final class Lobby {
    static final List<Button> tabs=List.of(
        new Button("个人信息","profile","minecraft:player_head"),
        new Button("总积分","points","minecraft:gold_ingot"),
        new Button("历史战绩","history","minecraft:written_book"),
        new Button("有人的房间","occupied","minecraft:ender_eye"),
        new Button("服务器信息","server","minecraft:nether_star"));

    static int slot(String action){
        return switch(action){
            case "profile"->0;
            case "points"->1;
            case "history"->2;
            case "occupied"->7;
            case "server"->8;
            default->-1;
        };
    }
    static boolean directory(String page){return page.equals("lobby")||page.equals("occupied");}
    static String action(Field field){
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
    static void room(List<Field> fields,List<Button> buttons,Room r,Room current,String reason){
        boolean mine=r==current;
        int count=r.members.size(), online=count-r.offline.size();
        String status=reason.isEmpty()?(r.countdown>0?"倒计时中":"可加入"):reason;
        String label=r.pack.name()+" · "+r.slot+" 号房";
        String value=r.modeLabel()+" · "+count+"/"+r.pack.max()+" 人"
            +(online<count?"（在线 "+online+"）":"")+" · "+status;
        Field tile=new Field("seat_"+r.key,label,value,r.pack.icon());
        fields.add(tile);
        if(mine||reason.isEmpty())buttons.add(new Button((mine?"返回 ":current==null?"加入 ":"切换至 ")+label,action(tile),tile.icon()));
    }

    static final class Results {
        final Deque<Field> recent=new ArrayDeque<>();
        int played,wins;
        void record(Pack pack,String mode,String score,boolean won){
            played++;
            if(won)wins++;
            recent.addFirst(new Field("match"+played,pack.name()+" · "+mode,score,pack.icon()));
            if(recent.size()>10)recent.removeLast();
        }
    }
}
