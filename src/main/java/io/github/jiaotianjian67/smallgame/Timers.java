package io.github.jiaotianjian67.smallgame;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.BossEvent.BossBarOverlay;
import io.github.jiaotianjian67.smallgame.Api.Field;

/** A reserved ID carries the absolute tick. Older 1.0 clients just render the readable period. */
final class GrantClock {
    private static final String PREFIX="sg:grant:";
    static String period(int ticks){
        return "每 "+(ticks%20==0?Integer.toString(ticks/20):Double.toString(ticks/20.0))+" 秒发放";
    }
    static Field field(long end,int ticks){
        return new Field(PREFIX+end,"道具",period(ticks),"minecraft:clock","left");
    }
    static long end(Field f){
        if(!f.id().startsWith(PREFIX))return 0;
        try{return Math.max(0,Long.parseLong(f.id(),PREFIX.length(),f.id().length(),10));}
        catch(NumberFormatException e){return 0;}
    }
    static String remaining(long end,long now){
        long ticks=Math.max(0,end-now);
        return "下次道具  "+(ticks/20+(ticks%20==0?0:1))+" 秒";
    }
    private GrantClock(){}
}

/** The vanilla timer follows membership, even when no panel is open. */
final class Timers {
    private final Map<UUID,Bar> bars=new HashMap<>();
    private final Map<UUID,Bar> grants=new HashMap<>();
    private static final class Bar {
        final ServerBossEvent event=new ServerBossEvent(UUID.randomUUID(),Component.empty(),
            BossBarColor.BLUE,BossBarOverlay.PROGRESS);
        UUID match;
        long end,span,seconds=-1;
        boolean preparing;
        String notice="";
    }

    static long seconds(long now,long start,long end){
        return end>0?Math.max(0,(end-now+19)/20):Math.max(0,(now-start)/20);
    }
    static float progress(long now,long end,long span){
        return end==0?1f:Math.clamp((end-now)/(float)Math.max(1,span),0f,1f);
    }

    void update(ServerPlayer p,Room r,long now){
        UUID id=p.getUUID();
        if(r==null||r.building||r.finished||r.offline.containsKey(id)||Wire.enhanced(p)
                ||(r.game==null?r.countdown<=now:r.game.done()||!r.game.alive(id))){
            clear(p);return;
        }
        boolean preparing=r.game==null;
        long end=preparing?r.countdown:r.game.deadline();
        Bar bar=bars.computeIfAbsent(id,k->new Bar());
        boolean changed=!r.match.equals(bar.match)||end!=bar.end||preparing!=bar.preparing;
        if(changed){
            bar.match=r.match;bar.end=end;bar.preparing=preparing;
            bar.span=preparing?r.pack.countdown()*20L:end-now;
        }
        long seconds=seconds(now,r.start,end);
        if(changed||seconds!=bar.seconds){
            bar.seconds=seconds;
            String title=preparing?"开局倒计时  "+seconds+" 秒":end>0?"剩余  "+seconds+" 秒":"生存时间  "+seconds+" 秒";
            bar.event.setName(Component.literal(title));
            bar.event.setColor(end>0&&seconds<=3?BossBarColor.RED:preparing?BossBarColor.GREEN:BossBarColor.BLUE);
        }
        // Vanilla interpolates changes. Send at most four progress samples per second.
        if(changed||end>0&&(end-now)%5==0)bar.event.setProgress(progress(now,end,bar.span));
        if(changed)bar.event.addPlayer(p);
        long next=preparing?0:r.nextGrant(id);
        if(next<=0){remove(grants,id);return;}
        Bar grant=grants.computeIfAbsent(id,k->new Bar());
        boolean reset=!r.match.equals(grant.match)||next!=grant.end;
        long remaining=seconds(now,0,next);
        String notice=r.grantNotice(id,now);
        if(reset||remaining!=grant.seconds||!notice.equals(grant.notice)){
            grant.match=r.match;grant.end=next;grant.seconds=remaining;grant.notice=notice;
            grant.event.setColor(notice.isEmpty()?BossBarColor.PURPLE:BossBarColor.GREEN);
            grant.event.setName(Component.literal((notice.isEmpty()?"":notice+" · ")+GrantClock.remaining(next,now)));
        }
        if(reset||(next-now)%5==0)grant.event.setProgress(progress(now,next,r.selectedMode().intervalTicks()));
        if(reset)grant.event.addPlayer(p);
    }
    void clear(ServerPlayer p){
        remove(bars,p.getUUID());
        remove(grants,p.getUUID());
    }
    private static void remove(Map<UUID,Bar> registry,UUID id){
        Bar old=registry.remove(id);
        if(old!=null)old.event.removeAllPlayers();
    }
}
