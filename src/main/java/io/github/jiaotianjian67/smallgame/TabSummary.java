package io.github.jiaotianjian67.smallgame;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import io.github.jiaotianjian67.smallgame.mixin.RoleInfo;

/** Public rows carry no private role, readiness, team or elimination data. */
final class TabSummary {
    enum State {
        LOBBY("大厅中",ChatFormatting.GREEN), READY("准备中",ChatFormatting.GOLD),
        PLAY("正在游戏",ChatFormatting.AQUA);
        final String label;
        final ChatFormatting color;
        State(String label,ChatFormatting color){this.label=label;this.color=color;}
    }
    record Row(String place,String name,State state){
        Component display(){
            return Component.empty().append(Component.literal("["+place+"] ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(name).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" "+state.label).withStyle(state.color));
        }
    }
    static Row row(Room room,String hall,String name){
        if(room==null)return new Row(hall.isBlank()?"大厅":hall,name,State.LOBBY);
        boolean playing=room.returnAt==0&&!room.finished&&(room.contest!=null
            ||room.game!=null&&!room.building&&room.opening==null&&!room.skyWait);
        return new Row(room.pack.name(),name,playing?State.PLAY:State.READY);
    }
    private static void heads(Platform platform,ServerPlayer viewer,Platform.Session session,Room r){
        // The death hotbar uses client-side adventure mode. Allow these clients to see
        // invisible spectator heads without assigning real teams on the server.
        Set<String> names=Set.of();
        if(r!=null&&r.contest!=null&&r.contest.guessing()&&r.members.containsKey(viewer.getUUID())){
            var peers=new HashSet<String>();
            for(var id:r.members.keySet()){
                var other=platform.player(id);
                if(other!=null)peers.add(other.getScoreboardName());
            }
            names=peers;
        }else if(r!=null&&r.observing(viewer.getUUID())&&r.observerBar(viewer.getUUID())){
            var peers=new HashSet<String>();
            for(var id:r.spectators.keySet())addObserver(platform,r,id,peers);
            for(var id:r.guests)addObserver(platform,r,id,peers);
            if(peers.size()>1)names=peers;
        }
        if(session.observerNames.equals(names))return;
        var board=new Scoreboard();
        var team=board.addPlayerTeam("sg_observers");
        if(!session.observerNames.isEmpty()){
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createRemovePacket(team));
            for(var name:session.observerNames){
                var old=viewer.level().getScoreboard().getPlayersTeam(name);
                if(old!=null)viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(old,name,ClientboundSetPlayerTeamPacket.Action.ADD));
            }
        }
        if(!names.isEmpty()){
            team.setSeeFriendlyInvisibles(true);
            for(var name:names)board.addPlayerToTeam(name,team);
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team,true));
        }
        session.observerNames=names;
    }
    private static void addObserver(Platform platform,Room room,UUID id,Set<String> names){
        var player=platform.player(id);
        if(player!=null&&player.isSpectator()&&room.observing(id))names.add(player.getScoreboardName());
    }
    private static final ChatFormatting[] COLORS={ChatFormatting.RED,ChatFormatting.AQUA,ChatFormatting.GREEN,ChatFormatting.YELLOW};
    private static void teams(ServerPlayer viewer,Platform.Session session,Map<String,Integer> sides){
        if(session.tabSides.equals(sides))return;
        var board=new Scoreboard();
        for(var side:new HashSet<>(session.tabSides.values()))
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createRemovePacket(board.addPlayerTeam("sg_side_"+side)));
        for(var name:session.tabSides.keySet()){
            var old=viewer.level().getScoreboard().getPlayersTeam(name);
            if(old!=null)viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(old,name,ClientboundSetPlayerTeamPacket.Action.ADD));
        }
        var fresh=new Scoreboard();
        for(var side:new HashSet<>(sides.values())){
            var team=fresh.addPlayerTeam("sg_side_"+side);
            team.setColor(COLORS[side%COLORS.length]);
            for(var e:sides.entrySet())if(e.getValue().equals(side))fresh.addPlayerToTeam(e.getKey(),team);
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team,true));
        }
        session.tabSides=sides;
    }
    static void refresh(Platform platform,List<ServerPlayer> online){
        var group=new HashMap<Room,Map<String,Integer>>();
        var changed=new ArrayList<ServerPlayer>();
        boolean initial=false;
        for(var p:online){
            var id=p.getUUID();
            var s=platform.session(p);
            var room=platform.seats.get(id);
            var scope=room!=null&&room.competitor(id)?room:null;
            if(s.tabScope!=scope){s.tabFull=true;s.tabScope=scope;}
            teams(p,s,room!=null&&room.liveMatch()?group.computeIfAbsent(room,r->{
                var sides=new HashMap<String,Integer>();
                for(var member:r.members.keySet()){
                    int side=r.side(member);
                    var player=platform.player(member);
                    if(side>=0&&player!=null&&r.competitor(member))sides.put(player.getScoreboardName(),side);
                }
                return sides;
            }):Map.of());
            heads(platform,p,s,room);
            initial|=s.tabFull;
            var hall=room==null?platform.catalog.get(platform.arenas.hall(id)):null;
            var next=row(room,hall==null?"":hall.name(),p.getGameProfile().name());
            if(!next.equals(s.tabRow)||room!=s.tabRoom){
                s.tabRoom=room;
                s.tabRow=next;
                changed.add(p);
            }
        }
        if(!initial&&changed.isEmpty())return;
        var entries=new HashMap<UUID,ClientboundPlayerInfoUpdatePacket.Entry>();
        for(var p:initial?online:changed){
            var id=p.getUUID();
            entries.put(id,new ClientboundPlayerInfoUpdatePacket.Entry(id,p.getGameProfile(),true,0,
                p.gameMode.getGameModeForPlayer(),platform.session(p).tabRow.display(),true,0,null));
        }
        for(var viewer:online){
            var s=platform.session(viewer);
            var updates=new ArrayList<ClientboundPlayerInfoUpdatePacket.Entry>();
            var listing=new ArrayList<ClientboundPlayerInfoUpdatePacket.Entry>();
            boolean joining=!s.tabInitialized;
            s.tabInitialized=true;
            for(var target:s.tabFull?online:changed){
                var id=target.getUUID();
                var entry=entries.get(id);
                var batch=joining||!s.tabFull||changed.contains(target)?updates:listing;
                if(s.tabScope!=null&&!s.tabScope.members.containsKey(id)&&!s.tabScope.guests.contains(id)){
                    batch.add(new ClientboundPlayerInfoUpdatePacket.Entry(id,target.getGameProfile(),false,0,
                        target.gameMode.getGameModeForPlayer(),entry.displayName(),true,0,null));
                    continue;
                }
                batch.add(entry);
            }
            s.tabFull=false;
            sendRows(viewer,updates,true);
            sendRows(viewer,listing,false);
        }
    }
    private static void sendRows(ServerPlayer viewer,List<ClientboundPlayerInfoUpdatePacket.Entry> rows,boolean names){
        if(rows.isEmpty())return;
        // Scope changes only toggle listing. Preserve display names rewritten by the proxy.
        var actions=EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED);
        if(names)actions.add(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME);
        var packet=new ClientboundPlayerInfoUpdatePacket(actions,List.of());
        ((RoleInfo)packet).smallgameEntries(rows);
        viewer.connection.send(packet);
    }
    static String round(Room room,UUID id,long now){
        if(room.returnAt!=0)return "结算 · "+Timers.seconds(now,0,room.returnAt)+" 秒后返回准备区";
        if(room.contest!=null)return "比赛中";
        if(room.game!=null&&!room.building){
            if(room.safeUntil>now)return "开局保护 · "+Timers.seconds(now,0,room.safeUntil)+" 秒";
            long end=room.game.deadline();
            if(room.game.releasing())return "猎人放行 · "+Timers.seconds(now,0,end)+" 秒";
            if(end==0&&room.start>0)return (room.observerBar(id)||room.guests.contains(id)?"旁观":"比赛中")+" · 已进行 "+Timers.seconds(now,room.start,0)+" 秒";
            return (room.observerBar(id)||room.guests.contains(id)?"旁观":"比赛中")+
                (end>now&&room.game.roles==null&&room.game.ownership()==null?" · 剩余 "+Timers.seconds(now,0,end)+" 秒":"");
        }
        long waiting=room.waitingDeadline(now);
        String state=room.bufferUntil>now?"续局等候":room.ballot!=null&&room.game==null?"选图中":room.building?"即将开始":
            room.ready.contains(id)?"已准备":"未准备";
        return room.members.size()+" 人 · 至少 "+room.minimum()+" 人 · 准备 "+room.ready.size()+"/"+room.members.size()
            +"\n"+(id.equals(room.leader())?"房主 · ":"")+state+(waiting>now?" · "+Timers.seconds(now,0,waiting)+" 秒":"");
    }
    static void send(Platform platform,ServerPlayer p,Platform.Session session,long now){
        var id=p.getUUID();var room=platform.seats.get(id);
        String title="PWT 小游戏服 · "+platform.online()+" 人在线",body="";
        if(room!=null){
            title=room.pack.name()+" · "+room.slot+" 号房 · "+room.modeLabel();
            body=round(room,id,now);
            if(!Wire.enhanced(p)&&room.competitor(id)&&Routes.admin(p.createCommandSourceStack())){
                var report=new StringBuilder(body).append("\n§6公平监测 · 仅供核实");
                for(var target:room.members.keySet()){
                    var other=platform.player(target);
                    if(other!=null)report.append("\n§f").append(room.members.get(target)).append(" §7").append(platform.session(other).fair.summary(now));
                }
                body=report.toString();
            }
            if(room.returnAt!=0&&session.report!=null)body+="\n"+session.report.result().label+" · "+session.report.place();
        }else{
            var pack=platform.catalog.get(platform.arenas.hall(id));
            if(pack!=null){
                int used=0,online=0,free=0;
                for(int i=1;i<=4;i++){
                    var r=platform.rooms.get(pack.id()+":"+i);
                    if(r!=null){used++;online+=r.members.size()-r.offline.size();}
                    if((r==null||r.game==null&&r.countdown==0)&&platform.reason(pack,i,id).isEmpty())free++;
                }
                title=pack.name()+" · 游戏大厅";
                body="在线 "+online+" · 已有房间 "+used+" · 可加入 "+free+"\n/sg quick "+pack.id()+" 快速开始";
            }else if(platform.arenas.hub.contains(p.level())){
                title="PWT 小游戏服 · 主城 · "+HubSeason.current().title+" · "+platform.online()+" 人在线";
                long friends=platform.social.list(id).keySet().stream().filter(u->platform.player(u)!=null).count();
                body=p.getScoreboardName()+" · 好友在线 "+friends+" · 队伍 "+platform.social.roster(id).size()+" 人";
            }
        }
        String key=title.isEmpty()?"":title+"\n"+body;
        if(key.equals(session.lastTab))return;
        session.lastTab=key;
        p.connection.send(new ClientboundTabListPacket(Component.literal(title.isEmpty()?"":"§b"+title),Component.literal(body)));
    }
}
