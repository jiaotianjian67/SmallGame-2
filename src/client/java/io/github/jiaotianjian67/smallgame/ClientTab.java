package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Scoped display names only. Do not add missing players or overwrite visibility / game mode. */
final class ClientTab {
    private record Line(Component value,long until){}
    private static final Map<UUID,Line> rows=new HashMap<>();
    private static Component header,footer;
    private static long expires;
    static void clear(){
        rows.clear();header=footer=null;expires=0;
    }
    static void receive(Wire.Tab msg){
        long until=System.nanoTime()+6_000_000_000L;
        if(msg.player().equals(new UUID(0,0))){
            int cut=msg.text().indexOf(0);
            if(cut<0)return;
            header=Component.literal(msg.text().substring(0,cut));
            footer=Component.literal(msg.text().substring(cut+1));
            expires=until;
        }else if(rows.size()<256||rows.containsKey(msg.player())){
            rows.put(msg.player(),new Line(Component.literal(msg.text()),until));
        }
    }
    static void tick(Minecraft mc){
        if(rows.isEmpty()&&header==null)return;
        var link=mc.getConnection();
        if(link==null){clear();return;}
        var now=System.nanoTime();
        boolean show=mc.options.keyPlayerList.isDown();
        if(header!=null){
            if(now>=expires)header=footer=null;
            else if(show){
                var tab=mc.gui.getTabList();
                tab.setHeader(header);tab.setFooter(footer);
            }
        }
        if(!show&&header!=null)return;
        for(var it=rows.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(now>=e.getValue().until()){it.remove();continue;}
            var info=link.getPlayerInfo(e.getKey());
            if(show&&info!=null&&info.getTabListDisplayName()!=e.getValue().value())
                info.setTabListDisplayName(e.getValue().value());
        }
    }
}
