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
    private final Map<UUID,Overlay> overlays=new HashMap<>();
    /** Only the winning message is sent. Expiry uses match ticks, even while preempted. */
    static final class Overlay {
        private UUID match;
        private int round;
        private long targetUntil, lastSent, elapsed=-1;
        private String target="", clock="", previous="";

        void target(long now,String text){
            target=text;
            targetUntil=now+20;
        }

        String update(Room r,UUID id,long now){
            if(!r.match.equals(match)){
                match=r.match;
                round=0;
                target="";
                previous="";
            }
            var state=r.game.ownership();
            if(state!=null&&state.holds(id)){
                target="";
                return select(now,r.start,HolderDisplay.status(state,id,now)+" · 左键传出");
            }
            if(round!=r.game.round()){
                round=r.game.round();
                for(Field field:r.game.fields(id))if(field.id().equals("target"))
                    target(now,field.label()+" · "+field.value());
            }
            return select(now,r.start,r.grantNotice(id,now));
        }

        String select(long now,long start,String grant){
            String text=now<targetUntil&&!target.isEmpty()?target:grant;
            if(text.isEmpty()){
                long seconds=seconds(now,start,0);
                if(elapsed!=seconds){
                    elapsed=seconds;
                    clock=String.format(java.util.Locale.ROOT,"已生存  %02d:%02d",elapsed/60,elapsed%60);
                }
                text=clock;
            }
            if(text.equals(previous)&&now-lastSent<40)return null;
            previous=text;
            lastSent=now;
            return text;
        }
    }
    // Vanilla lerps to each target for 100 ms. Send the end of that
    // interpolation window, leaving the authoritative deadline untouched.
    static final class Progress {
        private long lastTick=Long.MIN_VALUE;
        private float lastValue=-1;
        float sample(long now,long end,long span,boolean reset){
            long left=end-now;
            boolean smooth=left<=120;
            if(left<=0 || !reset && (lastTick==now || !smooth && left%5!=0))return -1;
            lastTick=now;
            float value=progress(!reset && smooth?now+2:now,end,span);
            if(!reset && value==lastValue)return -1;
            return lastValue=value;
        }
    }
    private static final class Bar {
        final ServerBossEvent event=new ServerBossEvent(UUID.randomUUID(),Component.empty(),
            BossBarColor.BLUE,BossBarOverlay.PROGRESS);
        final Progress samples=new Progress();
        UUID match;
        long end,span,seconds=-1;
        boolean preparing;
        void refresh(ServerPlayer p,long now,boolean reset){
            float target=samples.sample(now,end,span,reset);
            if(target>=0)event.setProgress(target);
            if(reset)event.addPlayer(p);
        }
    }

    static long seconds(long now,long start,long end){
        return end>0?Math.max(0,(end-now+19)/20):Math.max(0,(now-start)/20);
    }
    static float progress(long now,long end,long span){
        return end==0?1f:Math.clamp((end-now)/(float)Math.max(1,span),0f,1f);
    }

    void update(ServerPlayer p,Room r,long now){
        UUID id=p.getUUID();
        if(r!=null&&(r.opening!=null?r.opening.hovering():r.building&&r.countdown>now)){
            clearOverlay(p);
            remove(grants,id);
            countdown(p,r,now,true,r.countdown);
            return;
        }
        if(r!=null&&MatchItems.present(r,id)){
            String notice=r.game.targets!=null?r.game.targets.feedback(id,Math.toIntExact(now-r.start)):r.contact.notice(id,now);
            if(r.search!=null){
                String pin=r.search.pinNotice(id);
                if(!pin.isEmpty())notice=pin;
            }
            if(!notice.isEmpty()){
                var overlay=overlays.computeIfAbsent(id,k->new Overlay());
                if(!notice.equals(overlay.previous)){
                    p.sendOverlayMessage(Component.literal(notice));
                    overlay.previous=notice;
                }
                return;
            }
        }
        if(r==null||r.building||r.finished||r.offline.containsKey(id)||Wire.enhanced(p)
                ||(r.game==null?r.countdown<=now:r.game.done()||!r.game.alive(id))){
            clear(p);return;
        }
        boolean preparing=r.game==null;
        long end=preparing?r.countdown:r.game.deadline();
        if(end>now)countdown(p,r,now,preparing,end);
        else remove(bars,id);
        if(preparing)clearOverlay(p);
        else{
            String text=overlays.computeIfAbsent(id,k->new Overlay()).update(r,id,now);
            if(text!=null)p.sendOverlayMessage(Component.literal(text));
        }
        long next=preparing?0:r.nextGrant(id);
        if(next<=now){remove(grants,id);return;}
        Bar grant=grants.computeIfAbsent(id,k->new Bar());
        boolean reset=!r.match.equals(grant.match)||next!=grant.end;
        long remaining=seconds(now,0,next);
        if(reset||remaining!=grant.seconds){
            grant.match=r.match;grant.end=next;grant.seconds=remaining;
            grant.event.setColor(BossBarColor.PURPLE);
            grant.event.setName(Component.literal(GrantClock.remaining(next,now)));
        }
        if(reset)grant.span=r.grantInterval(id);
        grant.refresh(p,now,reset);
    }
    private void countdown(ServerPlayer p,Room r,long now,boolean preparing,long end){
        UUID id=p.getUUID();
        Bar bar=bars.computeIfAbsent(id,k->new Bar());
        boolean changed=!r.match.equals(bar.match)||end!=bar.end||preparing!=bar.preparing;
        if(changed){
            bar.match=r.match;bar.end=end;bar.preparing=preparing;
            bar.span=preparing&&r.opening==null&&!r.skyWait?Arenas.PREPARE:end-now;
        }
        long seconds=seconds(now,r.start,end);
        if(changed||seconds!=bar.seconds){
            bar.seconds=seconds;
            String title=(preparing?"开局倒计时  ":"剩余  ")+seconds+" 秒";
            bar.event.setName(Component.literal(title));
            bar.event.setColor(seconds<=3?BossBarColor.RED:preparing?BossBarColor.GREEN:BossBarColor.BLUE);
        }
        bar.refresh(p,now,changed);
    }
    private void clearOverlay(ServerPlayer p){
        if(overlays.remove(p.getUUID())!=null)p.sendOverlayMessage(Component.empty());
    }
    void clear(ServerPlayer p){
        clearOverlay(p);
        remove(bars,p.getUUID());
        remove(grants,p.getUUID());
    }
    private static void remove(Map<UUID,Bar> registry,UUID id){
        Bar old=registry.remove(id);
        if(old!=null)old.event.removeAllPlayers();
    }
}
