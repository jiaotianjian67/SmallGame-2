package io.github.jiaotianjian67.smallgame;

import java.nio.file.Path;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.MatchReport.Result.*;

public final class ReportCheck {
    public static void main(String[] args)throws Exception{
        for(int i=0;i<9;i++)assert Pages.settlementShortcut(i).equals(i==0?"controls":i==4?"view cycle":i==8?"leave":"");
        var a1=UUID.randomUUID();var a2=UUID.randomUUID();
        var ids=Map.of(a1,"A",a2,"B");
        var empty=new Honors(ids,List.of());
        empty.best("MVP",id->id.equals(a1)?2:1);
        assert empty.lines.isEmpty();
        var podium=new Honors(ids,List.of(a1,a2));
        podium.best("MVP",id->3);
        assert podium.lines.isEmpty()&&podium.winners.size()==2;
        podium.best("MVP",id->id.equals(a2)?12:10);
        assert podium.lines.equals(List.of("MVP · B"));
        var mix=new Playlist();
        for(String key:List.of("play.a","ready.a","hall.hub","event.newyear","event.christmas","event.awards")){
            assert Playlist.valid(key)&&mix.allowed(key);
            assert mix.pick(key,62,0)==1&&mix.pick(key,62,4)==5&&mix.pick(key,30,4)==1;
            var pace=new MatchSounds.Pace();
            assert pace.sample(0,3,0,false,false,false,1)==0;
            assert pace.sample(0,2,0,true,false,false,2)==4;
            assert pace.sample(8,2,0,true,false,false,3)==0;
            assert pace.sample(9,2,0,true,false,true,4)==0;
            assert pace.sample(10,2,0,true,false,false,5)==0;
            assert pace.sample(11,2,0,true,false,false,6)==0;
            assert pace.sample(12,2,0,true,false,false,7)==1;
            assert pace.sample(12,2,0,false,true,false,8)==2;
            assert pace.sample(13,2,0,false,true,false,9)==0;
            assert pace.sample(14,2,0,false,true,false,12)==3;
            mix.toggle(key,1);assert mix.pick(key,2,0)==0;
            assert mix.pick(key,30,4)==2;
            mix.pin(key,1);assert mix.pick(key,62,5)==1;
            mix.pin(key,1);assert mix.pick(key,6,1)==2;
        }
        mix.toggle("ready",0);assert !mix.allowed("ready.a")&&mix.allowed("play.a");
        var prefs=new Properties();mix.write(prefs);var again=new Playlist();again.read(prefs);
        assert !again.allowed("ready.a")&&!Playlist.valid("play../oops");
        var old=new Properties();old.setProperty("mix.play.old","322");
        var migrated=new Playlist();migrated.read(old);
        assert migrated.pinned("play.old")==5&&!migrated.on("play.old",1)&&migrated.on("play.old",6);
        migrated.pin("play.old",20);migrated.toggle("play.old",12);
        var saved=new Properties();migrated.write(saved);again.read(saved);
        assert again.pinned("play.old")==20&&!again.on("play.old",12);
        assert again.pick("play.old",(1<<20)|2,1)==20;
        again.toggle("play.old",20);assert again.pinned("play.old")==0;
        assert again.pick("play.old",(1<<20)|(1<<12)|4,19)==2;
        assert MusicFiles.files.size()==311;
        for(var entry:MusicFiles.files.entrySet())assert entry.getKey().length()<=24;
        assert MusicFiles.events.get("music.hall.hub.20")==MusicFiles.events.get("music.hall.buildguess.20");
        var feel=new Feel();
        var firstMatch=UUID.randomUUID();var secondMatch=UUID.randomUUID();
        feel.offer(firstMatch,1,Feel.Event.CLICK,"");
        feel.offer(firstMatch,1,Feel.Event.HIT,"命中");
        assert feel.take(firstMatch,2)==Feel.Event.HIT;
        assert feel.take(firstMatch,2)==null&&feel.notice(firstMatch,2).equals("命中");
        assert feel.notice(secondMatch,2).isEmpty()&&feel.notice(firstMatch,22).isEmpty();
        feel.offer(firstMatch,3,Feel.Event.HIT,"命中");
        assert feel.take(firstMatch,3)==null&&feel.notice(firstMatch,3).equals("命中");
        feel.offer(firstMatch,4,Feel.Event.READY,"");
        assert feel.take(secondMatch,4)==null;
        feel.offer(secondMatch,5,Feel.Event.READY,"");
        assert feel.take(secondMatch,5)==Feel.Event.READY;
        for(int n=0;n<=7;n++){
            assert Feel.count(true,false,n)==(n>=1&&n<=3);
            assert !Feel.count(false,false,n)&&!Feel.count(true,true,n);
        }
        var seen=EnumSet.noneOf(CameraPath.class);
        for(int i=0;i<CameraPath.values().length;i++)assert seen.add(CameraPath.next());
        var loader=new Packs(Path.of("build"));loader.reload();
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        for(var pack:loader.all().values())for(boolean tie:List.of(false,true)){
            Room r=new Room(pack,1);
            r.add(a,"A",pack);r.add(b,"B",pack);
            r.game=new Game(pack,List.of(a,b),1,123);
            var origin=net.minecraft.world.phys.Vec3.ZERO;
            var candidates=List.of("out","high","first","equal");
            assert SpectatorView.nearest(candidates,origin,id->switch(id){
                case "out"->null;
                case "high"->origin.add(0,10,0);
                case "first"->origin.add(3,0,4);
                default->origin.add(0,0,5);
            }).equals("first");
            assert SpectatorView.nearest(candidates,origin,id->null)==null;
            var view=new SpectatorView(10,SpectatorView.overview(r,161));
            assert view.held(69)&&!view.held(70);
            var board=r.game.board();
            assert SpectatorView.SETTLEMENT==240;
            for(int n:new int[]{1,49,113,361,4782,8173})for(int first:new int[]{0,8,25}){
                int prev=0;
                for(int tick=0;tick<=100;tick++){
                    int goal=Arenas.placementTarget(n,first,tick);
                    assert goal==n;
                    prev=goal;
                }
            }
            var guest=UUID.randomUUID();
            r.admitGuest(guest);
            assert r.viewers().contains(guest)&&!r.members.containsKey(guest)&&r.departure(guest)==null;
            var awards=new AwardShow(r,new Honors(r.members,List.of(a)),10);
            assert awards.summary.equals("冠军 · A");
            assert !new AwardShow(r,new Honors(r.members,List.of()),10).hasWinners;
                        var next=r.nextRound(pack);
            assert next.guests.isEmpty()&&!next.members.containsKey(guest);
            r.guests.remove(guest);
            assert next.match!=r.match&&next.members.isEmpty()&&next.game==null&&next.ready.isEmpty();
            assert next.minimum()==r.minimum()&&next.maximum()==r.maximum()&&next.modeLabel().equals(r.modeLabel());
            assert r.nextRound(null)==null;
            assert r.ready.isEmpty();
            next.add(a,"A",pack);next.evaluate(10);
            assert next.ready.isEmpty()&&next.countdown==0;
            next.resetBuffer(10);next.ready(a,true,10);
            next.add(b,"B",pack);next.evaluate(11);
            assert next.ready.equals(Set.of(a));
            next.ready(b,true,11);next.evaluate(309);assert next.countdown==0;
            next.evaluate(310);assert (next.countdown>310)==(next.minimum()<=2);
            next.resetBuffer(311);assert next.countdown==0&&next.bufferUntil==611;
            next.ready(a,false,11);assert next.countdown==0;
            next.ready(a,true,11);
            next.offline.put(b,100L);next.evaluate(11);assert next.countdown==0;
            next.offline.remove(b);next.resumeReady(b,11);
            assert Math.abs(FollowRail.turn(179,-179)-179.9f)<.01;
            assert Math.abs(FollowRail.turn(0,170))<=22;
            var passenger=FollowRail.seat(65538,4000);
            assert passenger.getVehicle()==65538&&Arrays.equals(passenger.getPassengers(),new int[]{4000});
            assert FollowRail.range(.7,3.5)==.7;
            assert FollowRail.range(3.5,.7)>.7&&FollowRail.range(3.5,.7)<3.5;
            assert FollowRail.range(0,1)==0;
            assert SpectatorView.resumeTarget(List.of(a,b),a,x->true)==a;
            assert SpectatorView.resumeTarget(List.of(a,b),a,x->x==b)==b;
            assert SpectatorView.resumeTarget(List.of(a,b),b,x->x==a)==a;
            assert SpectatorView.resumeTarget(List.of(a,b),a,x->false)==null;
            assert SpectatorView.nextFocus(List.of(a,b),null,true)==a;
            assert SpectatorView.nextFocus(List.of(a,b),a,true)==b;
            assert SpectatorView.nextFocus(List.of(a,b),b,true)==null;
            assert SpectatorView.nextFocus(List.of(a,b),b,false)==a;
            assert SpectatorView.nextFocus(List.of(b),a,true)==b;
            assert next.countdown==0;
            next.ready(b,true,611);assert next.countdown>611;
            next.begin(611);
            assert next.game!=null&&next.countdown>611;
            assert CameraPath.values().length>=20;
            var paths=new HashSet<List<SpectatorView.Shot>>();
            for(var path:CameraPath.values()){
                var samples=new ArrayList<SpectatorView.Shot>();
                for(int step=0;step<=OpeningCamera.ORBIT;step++){
                    var shot=path.sample(board,1,step/(double)OpeningCamera.ORBIT);
                    assert shot.eye().y>166&&shot.eye().y<260;
                    assert shot.pitch()>0&&shot.pitch()<=90;
                    double angle=Math.toRadians(shot.yaw());
                    double dx=shot.eye().x-512.5,dz=shot.eye().z-.5;
                    assert Math.abs(dx*Math.cos(angle)+dz*Math.sin(angle))<1e-4;
                    assert dx*Math.sin(angle)-dz*Math.cos(angle)>=-1e-6;
                    if(step>0){
                        var prev=samples.getLast();
                        assert Math.abs(shot.yaw()-prev.yaw())<2:path;
                        assert Math.abs(shot.pitch()-prev.pitch())<2.5:path;
                        assert shot.eye().distanceTo(prev.eye())<Math.max(18,board.size())*.045:path;
                    }
                    samples.add(shot);
                }
                assert paths.add(samples);
                assert samples.getFirst().eye().distanceTo(samples.get(1).eye())<.03;
                assert samples.getLast().eye().distanceTo(samples.get(119).eye())<.03;
            }
            assert CameraPath.PULLBACK.sample(board,1,0).pitch()==90;
            assert OpeningCamera.LIFT>=8&&OpeningCamera.LIFT<=9;
            assert OpeningCamera.HOLD==60&&OpeningCamera.ORBIT==120;
            var here=new net.minecraft.world.phys.Vec3(512.5,161,.5);
            assert SpectatorView.constrain(board,1,here)==here;
            var fixed=SpectatorView.constrain(board,1,here.add(512,300,512));
            assert fixed.y==288&&Math.abs(Math.hypot(fixed.x-512.5,fixed.z-.5)-126)<.001;
            var high=here.add(128,100,0);
            assert SpectatorView.constrain(board,1,high)==high;
            assert SpectatorView.constrain(board,1,high.add(.01,0,0)).x==638.5;
            assert SpectatorView.constrain(board,1,fixed)==fixed;
            UUID c=UUID.randomUUID();
            var pending=new Room(pack,2);
            for(var who:List.of(a,b,c)){pending.add(who,who.toString(),pack);pending.ready(who,true,1);}
            pending.begin(2);pending.building=true;
            assert pending.departure(a)==null;
            pending.remove(a,3);
            var cleanup=pending.restartPreparation(3);
            assert cleanup.finished&&pending.countdown>3&&pending.members.size()==2;
            assert pending.ready.equals(Set.of(b,c))&&!pending.finished&&pending.game==null;
            pending.begin(4);pending.skyWait=pending.building=true;
            pending.remove(b,5);pending.restartPreparation(5);
            assert pending.members.size()==1&&pending.ready.contains(c)&&!pending.skyWait;
            assert (pending.countdown==0)==(pending.minimum()>1);
            pending.add(a,"A",pack);pending.ready(a,true,6);pending.begin(6);
            assert pending.departure(a).result().equals("退出");
            pending.game.eliminate(a,7,"出局");
            var totals=new Career.Totals();
            totals.add(pack.name(),pending.departure(a));
            assert totals.games==1&&totals.exits==0;
            var scores=new ArrayList<Api.Field>();
            Pages.scoreBoard(pending,c,scores);
            assert scores.getFirst().value().equals("1 / 2")&&Standings.header(scores.get(1));
            scores.add(new Api.Field("extra","状态","测试",""));
            var lines=Sidebar.lines(scores,List.of());
            assert lines.getFirst().contains("存活人数")&&lines.get(1).contains("排名");
            pending.returnAt=10;assert pending.departure(c)==null;
            var three=new Game(pack,List.of(a,b,c),1,123);
            three.quit(a,5);
            assert three.rank(a)==3;
            three.quit(b,10);
            assert three.rank(a)==3&&three.rank(b)==2&&three.rank(c)==1;
            r.game.quit(a,2);
            if(tie)r.game.quit(b,2);
            r.game.tick(2,Map.of(),null);
            if(!tie){
                assert !r.game.done()&&b.equals(r.game.winner());
                r.game.quit(b,3);
                r.game.tick(3,Map.of(),null);
            }
            assert r.game.done()&&r.finish()&&!r.finish();
            var one=MatchReport.create(r,a,3);
            var two=MatchReport.create(r,b,3);
            var honors=Honors.match(r,Map.of(a,one,b,two));
            assert honors.places.equals(tie?Map.of():Map.of(a,2,b,1)):honors.places;
            var show=new AwardShow(r,honors,3);
            assert !show.showing(67)&&show.showing(68)==!tie&&show.showing(207)==!tie&&!show.showing(208);
            assert SeriesHost.points(r,a,one.result())==(tie?50:0);
            assert SeriesHost.points(r,b,two.result())==(tie?50:100);
            assert show.hasWinners==!tie;
            var inbox=new MatchReport.Inbox();
            inbox.save(a,one,4);
            assert inbox.take(b,5)==null;
            assert inbox.take(a,5)==one&&inbox.take(a,6)==null;
            inbox.save(a,one,8);
            inbox.expire(6003);
            assert inbox.take(a,6003)==null;
            assert one.result()==(tie?DRAW:LOSS)&&two.result()==(tie?DRAW:WIN);
            assert one.place().equals(tie?"不排名":"第 2 名");
            assert two.place().equals(tie?"不排名":"第 1 名");
            assert !tie||!one.outcome().contains("冠军");
            assert one.valid(6002,one.ticket())&&!one.valid(6003,one.ticket());
            assert !one.valid(3,two.ticket())&&!one.valid(3,"bad");
            for(String key:List.of("detail","lobby"))
                assert one.command(key).equals("/sg report "+one.ticket()+" "+key);
        }
        String md=Routes.markdown(loader.all().values());
        assert !md.contains("/sg again")&&!md.contains("确认弃权");
        assert md.contains("shape circle")&&md.contains("shape square")&&md.contains("/sg report");
        assert Routes.list(loader.all().values(),false).stream().noneMatch(r->r.path().contains("shape"));
        System.out.println("ReportCheck PASS");
    }
}
