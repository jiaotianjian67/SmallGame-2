package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class RoomHud {
    static void clear(Platform.Session s){s.rankRoom=null;s.ranks=List.of();}
    static void showRanks(Platform owner,ServerPlayer p){
        var s=owner.session(p);
        if(s.rankRoom==null||owner.seats.get(p.getUUID())!=s.rankRoom||!s.rankRoom.watchable()||s.ranks.isEmpty()
            ||(s.rankRoom.game!=null&&s.rankRoom.game.roles!=null&&!s.rankRoom.competitor(p.getUUID()))){
            Platform.tell(p,"当前没有可查看的排名");return;
        }
        var text=new StringBuilder("§6本局排名");
        for(var f:s.ranks)text.append(Standings.self(f)?"\n§b":"\n§f").append(f.label()).append("  §e").append(f.value());
        p.sendSystemMessage(Component.literal(text.toString()));
    }
    static View decorate(Platform owner,ServerPlayer p,Room r,View v){
        var s=owner.session(p);
        if(r==null||!r.watchable()){clear(s);return v;}
        if(!Wire.enhanced(p)){
            s.ranks=v.fields().stream().filter(f->Standings.contains(f)&&!Standings.header(f)).toList();
            if(!s.ranks.isEmpty()&&s.rankRoom!=r){
                s.rankRoom=r;
                p.sendSystemMessage(Component.literal("§b[查看本局完整排名] §7/sg ranks").withStyle(style->style
                    .withClickEvent(new ClickEvent.RunCommand("/sg ranks"))));
            }
            return v;
        }
        if(!r.competitor(p.getUUID())||!Routes.admin(p.createCommandSourceStack()))return v;
        var fields=new ArrayList<Field>();
        var ids=new ArrayList<>(r.members.keySet());
        int pages=(ids.size()+5)/6,page=(int)((owner.now/100)%pages);
        fields.add(new Field("sg:audit","公平监测","信号仅供核实 "+(page+1)+"/"+pages,"","left"));
        for(int i=page*6;i<Math.min(ids.size(),page*6+6);i++){
            var id=ids.get(i);
            var other=owner.player(id);
            fields.add(new Field("sg:audit:"+i,r.members.get(id),other==null?"离线":owner.session(other).fair.summary(owner.now),"","left"));
        }
        fields.addAll(0,v.fields());
        return new View(v.key(),v.page(),v.title(),List.copyOf(fields),v.buttons(),v.now(),v.deadline(),v.started());
    }
}
