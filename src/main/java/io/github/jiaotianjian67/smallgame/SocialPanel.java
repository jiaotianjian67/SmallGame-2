package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

record SocialPanel(List<Field> fields,List<Button> buttons){
    void row(String label,String detail,String action,String icon){
        var item="minecraft:"+icon;
        var key="ui "+action;
        fields.add(new Field("do:"+key,label,detail,item));
        buttons.add(new Button(label,key,item));
    }

    private int page(String list,int index,int count){
        int pages=Math.max(1,Math.ceilDiv(count,14));
        int page=Math.clamp(index,0,pages-1);
        if(page>0)row("上一页","翻页","list "+list+" "+(page-1),"arrow");
        if(page+1<pages)row("下一页","翻页","list "+list+" "+(page+1),"arrow");
        return page;
    }

    static String build(Platform platform,UUID id,Platform.Session s,List<Field> fields,List<Button> buttons){
        var panel=new SocialPanel(fields,buttons);
        var social=platform.social;
        var friends=social.list(id);
        var team=social.roster(id);
        var inbox=social.inbox(id,platform.now);
        boolean leader=social.leader(id);
        if(s.page.equals("social")){
            panel.row("收到的邀请",inbox.size()+" 人 · 有效期 60 秒","list inbox 0","writable_book");
            panel.row("我的好友",friends.size()+" / 100","list friends 0","heart_of_the_sea");
            panel.row("在线玩家","添加好友或邀请组队","list online 0","player_head");
            if(!social.grouped(id))panel.row("创建队伍","成为队长并邀请玩家","party create","campfire");
            else{
                panel.row("我的队伍",team.size()+" / 24 · "+(leader?"队长":"队员"),"list team 0","campfire");
                panel.row("退出队伍","队长离开后按入队顺序接任","party leave","oak_door");
                if(leader)panel.row("解散队伍","全员离队，保留当前房间","party disband","barrier");
            }
            if(!platform.seats.containsKey(id)&&(leader||!social.grouped(id))){
                panel.row("指定游戏",team.size()+" 人 · 选择游戏后自动找房","list games 0","map");
                panel.row("快速匹配",team.size()+" 人 · 优先有人的准备房","quick","compass");
                panel.row("随机游戏",team.size()+" 人 · 整队进入同一房间","random","ender_pearl");
            }
            return "好友与队伍";
        }
        if(s.page.equals("people")){
            if(s.socialList.equals("games")){
                var games=platform.catalog.values().stream().filter(pack->pack.max()>=team.size()).toList();
                int page=s.socialPage=panel.page("games",s.socialPage,games.size());
                for(var pack:games.subList(page*14,Math.min(games.size(),page*14+14)))
                    panel.row(pack.name(),team.size()+" 人匹配 · 上限 "+pack.max(),"quick "+pack.id(),pack.icon().replace("minecraft:",""));
                return games.isEmpty()?"暂无适合全队的游戏":"指定游戏 · "+team.size()+" 人";
            }
            var entries=switch(s.socialList){
                case "inbox"->inbox;
                case "friends"->friends.keySet().stream().sorted().toList();
                case "team"->team;
                default->platform.onlineIds().stream().filter(u->!u.equals(id)).sorted().toList();
            };
            int pages=Math.max(1,Math.ceilDiv(entries.size(),14));
            int page=s.socialPage=panel.page(s.socialList,s.socialPage,entries.size());
            for(var u:entries.subList(14*page,Math.min(entries.size(),14*(page+1)))){
                var online=platform.player(u);
                String name=online==null?friends.getOrDefault(u,"离线"):online.getScoreboardName();
                String role=team.contains(u)&&social.grouped(id)?(social.leader(u)?"队长 · ":"队员 · "):"";
                var seat=platform.seats.get(u);
                String state=team.contains(u)&&seat!=null&&seat.game==null&&seat.ready.contains(u)?"已准备":platform.socialState(u);
                panel.row(name,role+state+(inbox.contains(u)?" · 新邀请":""),"contact "+u,"player_head");
            }
            String title=switch(s.socialList){case "friends"->"好友";case "inbox"->"邀请";case "team"->"队伍";default->"在线玩家";};
            return title+" · "+(entries.isEmpty()?"暂无记录":(page+1)+"/"+pages);
        }
        UUID u=s.contact;
        if(id.equals(u))return "你 · "+(leader?"队长":"队员");
        var online=platform.player(u);
        if(online!=null){
            for(String kind:List.of("friend","party"))if(social.pending(u,id,kind,platform.now)){
                String label=kind.equals("friend")?"好友申请":"组队邀请";
                panel.row("接受"+label,"仅本次有效",kind+" accept","lime_dye");
                panel.row("拒绝"+label,"仅本次有效",kind+" reject","red_dye");
            }
            if(!friends.containsKey(u)&&!social.pending(u,id,"friend",platform.now))
                panel.row("添加好友","发送 60 秒申请","friend add","poppy");
            if(leader&&!social.grouped(u))panel.row("邀请组队","发送 60 秒邀请","party invite","campfire");
            if(leader&&team.contains(u)){
                panel.row("转让队长","将队伍交给该玩家","party transfer","golden_helmet");
                panel.row("移出队伍","保留当前房间","party kick","iron_door");
            }
            if(friends.containsKey(u)){
                var room=platform.seats.get(u);
                if(room!=null&&room.liveMatch()&&room.members.containsKey(u))
                    panel.row("观战好友","遵循房间权限","friend watch","spyglass");
                if(platform.seats.containsKey(id))panel.row("邀请入房","向好友发送房间信息","friend invite","bell");
            }
        }
        if(friends.containsKey(u))panel.row("解除好友","双方同时移除","forget","barrier");
        return (online==null?friends.getOrDefault(u,"玩家"):online.getScoreboardName())+" · "+platform.socialState(u);
    }
}
