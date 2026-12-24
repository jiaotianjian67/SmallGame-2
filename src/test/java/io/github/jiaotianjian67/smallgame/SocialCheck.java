package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

public final class SocialCheck {
    static void reject(Runnable r){
        try{r.run();throw new AssertionError("应拒绝");}catch(IllegalStateException expected){}
    }
    public static void main(String[] args)throws Exception{
        UUID contact=UUID.randomUUID();
        if(!contact.equals(SocialPanel.contactId("do:ui contact "+contact))
            ||SocialPanel.contactId("do:ui invite "+contact)!=null
            ||SocialPanel.contactId("do:ui contact "+"x".repeat(36))!=null)throw new AssertionError();
        for(int n=2;n<=128;n++){
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++)ids.add(new UUID(0,i));
            for(int sides=2;sides<=Math.min(n,4);sides++){
                var teams=new TeamRound(ids,sides,id->ids.indexOf(id)<2?ids.subList(0,2):List.of(id),n);
                var board=teams.score(ids,id->1);
                for(long total:board.totals())assert total==n/sides||total==Math.ceilDiv(n,sides);
                if(n>sides)assert teams.allies(ids.getFirst(),ids.get(1));
                for(int i=0;i<sides;i++)assert teams.score(ids,id->0).rank(i)==1;
                assert Arrays.stream(board.totals()).sum()==n;
                assert Arrays.stream(teams.score(ids.subList(1,n),id->2).totals()).sum()==(n-1)*2;
            }
        }
        var root=Files.createTempDirectory("sg-social");
        var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();
        var s=new Social(root);
        s.offer(a,c,"friend",0);
        assert s.seconds(a,c,"friend",0)==60&&s.seconds(a,c,"friend",1199)==1;
        s.toggle(c,Social.Option.FRIEND);
        assert s.inbox(c,2).isEmpty();
        reject(()->s.offer(a,c,"friend",3));
        s.toggle(c,Social.Option.ROOM);
        reject(()->s.checkRoom(c));
        s.toggle(c,Social.Option.PARTY);
        var policy=new Social(root);policy.load(c);
        assert !policy.allows(c,Social.Option.FRIEND)&&!policy.allows(c,Social.Option.ROOM);
        assert policy.allows(a,Social.Option.ROOM)&&policy.allows(c,Social.Option.ALERT);
        policy.create(a);reject(()->policy.offer(a,c,"party",5));
        for(var option:Social.Option.values())if(!s.allows(c,option))s.toggle(c,option);
        Files.delete(root.resolve("social-settings").resolve(c+".txt"));
        Files.delete(root.resolve("social-settings"));
        var fields=new ArrayList<Api.Field>();
        var buttons=new ArrayList<Api.Button>();
        var panel=new SocialPanel(fields,buttons);
        for(int i=0;i<16;i++)panel.row("玩家"+i,"在线","contact "+UUID.randomUUID(),"player_head");
        var ui=new Api.View("k","people","队伍",fields,buttons,1,0,0);
        var decoded=Frames.decode(null,Frames.encode(null,ui,true)).view();
        for(var f:decoded.fields())assert Frames.permits(decoded,Lobby.action(f));
        assert !Frames.permits(decoded,"ui party disband");
        reject(()->s.offer(a,a,"friend",0));
        s.offer(a,b,"friend",1);
        assert s.inbox(b,1200).equals(List.of(a))&&s.inbox(c,10).isEmpty();
        assert !s.pending(a,b,"friend",1201)&&s.inbox(b,1201).isEmpty();
        var targets=List.of(a,b);
        assert SpectatorView.cycle(targets,null,"prev").equals(b);
        assert SpectatorView.cycle(targets,c,"next").equals(a);
        assert SpectatorView.cycle(targets,a,"prev").equals(b);
        assert SpectatorView.cycle(targets,b,"next").equals(a);
        reject(()->SpectatorView.cycle(List.of(),a,"next"));
        reject(()->SpectatorView.cycle(targets,a,"cross"));
        assert Lobby.socialPage("contact")&&Lobby.slot("social")==3;
        assert Lobby.action(new Api.Field("do:ui quick","匹配","","minecraft:compass")).equals("ui quick");
        reject(()->s.accept(c,"C",a,"A",2));
        reject(()->s.accept(b,"B",a,"A",1201));
        s.offer(a,b,"friend",1202);
        s.accept(b,"B",a,"A",1203);
        var reboot=new Social(root);
        assert reboot.has(a,b)&&reboot.has(b,a)&&!reboot.has(a,c);
        reboot.forget(b,a);
        assert !new Social(root).has(a,b);
        s.create(a);
        s.offer(a,b,"party",1);s.join(b,a,2);
        reject(()->s.manage(b,"kick",a));
        s.offer(a,c,"party",3);s.manage(a,"transfer",b);
        reject(()->s.join(c,a,4));
        assert s.leader(b)&&s.roster(a).equals(List.of(b,a));
        s.disconnect(b);assert s.leader(a)&&!s.grouped(b);
        s.offer(a,c,"party",5);s.join(c,a,6);
        s.manage(a,"kick",c);assert !s.grouped(c);
        s.manage(a,"disband",a);assert !s.grouped(a);
        var choices=List.of(new Social.Choice("a:1",7,8),new Social.Choice("b:1",0,8),
            new Social.Choice("b:2",4,6),new Social.Choice("c:1",1,4));
        var rng=new Random(3);
        assert Social.pick(choices,2,false,rng).room().equals("b:2");
        reject(()->Social.pick(choices,9,true,rng));
        assert Social.pick(List.of(new Social.Choice("a:1",8,16,12,1),
            new Social.Choice("a:2",3,8,4,2)),1,false,rng).room().equals("a:1");
        assert Social.pick(List.of(new Social.Choice("a:1",4,8,6,2),
            new Social.Choice("a:2",4,8,6,1)),1,false,rng).room().equals("a:2");
        var hits=new HashSet<String>();
        for(int i=0;i<1000;i++)hits.add(Social.pick(choices,2,true,rng).room());
        assert hits.equals(Set.of("b:2","c:1"));
        Files.delete(root.resolve("friends.tsv"));Files.delete(root);
        System.out.println("SocialCheck PASS");
    }
}
