package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

// Offline probe only. The archive contains four UTF-8 JSON files.
public class PaintCheck {
    static final Effects sink=new Effects(){
        public void block(Pos cell,String id){}
        public void particle(Pos cell){}
    };
    static final Pos center=new Pos(0,0,0);
    static final List<UUID> seats=java.util.stream.IntStream.range(0,16)
        .mapToObj(i->new UUID(0,i+1)).toList();

    static void build(Path file,boolean square,int max) throws Exception {
        try(var out=new ZipOutputStream(Files.newOutputStream(file))){
            for(String part:List.of("manifest","arena","rules","views")){
                byte[] bytes=Files.readAllBytes(Path.of("src",part+".json"));
                if(part.equals("arena") && (square||max!=51)){
                    var json=com.google.gson.JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    var spec=json.getAsJsonObject("territory");
                    if(square) spec.addProperty("shape","square");
                    int[] sides=square?new int[]{21,31,37,45}:new int[]{25,35,43,max};
                    for(int i=0;i<4;i++) spec.getAsJsonArray("steps").get(i).getAsJsonObject().addProperty("size",sides[i]);
                    bytes=json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                var entry=new ZipEntry(part+".json");
                entry.setTimeLocal(LocalDateTime.of(2026,1,1,0,0));
                out.putNextEntry(entry);
                out.write(bytes);
                out.closeEntry();
            }
        }
    }

    static void matrix(Pack pack,boolean square) {
        var modes=Room.modes(pack);
        assert modes.size()==10;
        Room lobby=new Room(pack,1);
        lobby.members.put(seats.get(0),"A");
        lobby.members.put(seats.get(1),"B");
        try {
            lobby.selectMode(seats.get(1),"team");
            throw new AssertionError("non-leader switched mode");
        } catch (IllegalStateException expected) {
            assert lobby.selectedMode().id().equals("classic");
        }
        var visited=new HashSet<String>();
        for(int i=0;i<10;i++){
            assert visited.add(lobby.selectedMode().id());
            lobby.selectMode(seats.getFirst(),lobby.nextMode().id());
        }
        assert lobby.selectedMode().id().equals("classic");
        int[] areas=square?new int[]{441,961,1369,2025}:new int[]{441,901,1373,1961};
        for(var mode:modes)for(int n=2;n<=16;n++){
            var ids=seats.subList(0,n);
            Game game=new Game(pack,ids,0,82,mode);
            ArenaGeometry.validate(game.board());
            var t=game.territory;
            int teams=switch(mode.id()){
                case "winter" -> 2;
                case "team" -> n<=5?2:n<=8?3:4;
                case "team2","team3","team4" -> Math.min(n,mode.id().charAt(4)-'0');
                default -> 0;
            };
            assert t.teams==teams;
            for(int i=0;i<n;i++)assert t.owner(ids.get(i))==(teams==0?i:i%teams);
            assert t.cells.size()==areas[(n-1)/4];
            assert new HashSet<>(t.starts()).size()==n;
            if(mode.id().equals("classic")){
                expansion(game,ids);
                continue;
            }
            assert t.owners.isEmpty();
            assert game.board().cells().values().stream().allMatch("minecraft:stone"::equals);
            UUID a=ids.get(0),b=ids.get(1);
            var feet=Map.of(a,new Foot(.5,1,.5,true),b,new Foot(.5,1,.5,true));
            assert (t.tools!=null)==Set.of("party","winter","winter_solo").contains(mode.id());
            assert !t.offer(a,new Pos(100,0,0),1);
            assert !t.offer(a,center,Double.NaN);
            assert t.offer(a,center,2)&&!t.offer(a,center,0)&&t.offer(b,center,2);
            game.tick(1,feet,sink);
            assert t.owners.isEmpty();
            assert t.offer(b,center,2)&&t.offer(a,center,1);
            game.tick(2,Map.of(a,feet.get(a),b,new Foot(1.5,1,.5,true)),sink);
            assert t.points(a)==1&&t.points(b)==0;
            assert game.fields(a).stream().filter(f->f.id().equals("points")).findFirst().orElseThrow().value().equals("1");
            assert game.fields(a).stream().filter(f->f.id().equals("color")).findFirst().orElseThrow().value().equals("1号·红");
            String pct=String.format(Locale.ROOT,"%.1f%%",100.0/t.cells.size());
            assert field(game,a,"standing").equals("第1名 · "+pct+" · 差1");
            assert field(game,b,"standing").equals("第2名 · 0.0% · 差-1");
            assert field(game,a,"countdown").equals("120 秒");
            assert t.offer(b,center,1);
            game.tick(3,feet,sink);
            boolean steal=t.tools!=null||teams>0||mode.id().equals("contest");
            assert t.points(b)==(steal?1:0);
            if(mode.id().equals("fade")){
                assert t.offer(a,center,1);
                game.tick(4,Map.of(),sink);
                game.tick(302,Map.of(),sink);
                assert t.points(a)==1;
                assert t.offer(b,center,1);
                game.tick(304,Map.of(),sink);
                assert t.points(b)==1&&t.points(a)==0;
                game.tick(604,Map.of(),sink);
                assert t.owners.isEmpty();
            }
            if(teams>0&&n>teams+1)assert t.points(ids.get(teams+1))==1;
            if(n>2){
                game.eliminate(steal?b:a,605,"exit");
                game.tick(605,Map.of(),sink);
                assert t.owners.size()==(teams>0?1:0);
            }
            assert !game.done();
            game.tick(2400,Map.of(),sink);
            assert game.done()&&!t.offer(a,center,1);
            assert Arrays.stream(t.scores).sum()==t.owners.size();
        }
    }

    static String field(Game game,UUID id,String key){
        return game.fields(id).stream().filter(f->f.id().equals(key)).findFirst().orElseThrow().value();
    }

    static void festivals(Pack pack) {
        var a=seats.get(0);
        var b=seats.get(1);
        var foot=new Foot(.5,1,.5,true);
        var feet=Map.of(a,foot,b,foot);
        for(var mode:Room.modes(pack)){
            if(!Set.of("party","winter","winter_solo").contains(mode.id()))continue;
            var game=new Game(pack,seats.subList(0,4),0,82,mode);
            var t=game.territory;
            var tools=t.tools;
            assert tools.winter==mode.id().startsWith("winter");
            tools.drops.put(center,AreaTools.Tool.BUCKET);
            game.tick(1,feet,sink);
            assert tools.held.size()==1 && tools.use(a) && !tools.use(b);
            assert !t.offer(a,center,0) && t.offer(b,center,0);
            game.tick(2,feet,sink);
            assert t.points(a)==24 && !t.owners.containsKey(center);
            tools.held.put(a,AreaTools.Tool.BRUSH);
            game.tick(41,feet,sink);
            assert !tools.use(a);
            game.tick(42,feet,sink);
            assert tools.use(a);
            game.tick(43,feet,sink);
            assert t.offer(a,new Pos(5,0,0),25);
            game.tick(44,feet,sink);
            assert t.points(a)==33;
            var last=AreaTools.Event.NONE;
            for(int tick=45;tick<=2400;tick++){
                game.tick(tick,feet,sink);
                assert tools.drops.size()<=8;
                if(tick==160){
                    assert tools.drops.size()+tools.held.size()==1;
                    if(tools.winter)assert tools.drops.values().stream().allMatch(v->v==AreaTools.Tool.GIFT);
                }
                if(tick%400==0 && tick<2200){
                    assert tools.event!=last && tools.event!=AreaTools.Event.NONE;
                    assert field(game,a,"event").equals(tools.event.label);
                    last=tools.event;
                }
                if(tick%400==120 && tick<2200)assert tools.event==AreaTools.Event.NONE;
                if(tick>=2200 && tick<2400)assert tools.event==AreaTools.Event.FINAL;
                if(tick%20==0)assert Arrays.stream(t.scores).sum()==t.owners.size();
            }
            assert game.done() && tools.drops.isEmpty() && tools.held.isEmpty() && tools.ready.isEmpty();
            boolean ice=false;
            for(int seed=0;seed<96;seed++){
                var sample=new Game(pack,seats.subList(0,4),0,seed,mode);
                sample.tick(400,feet,sink);
                if(sample.territory.tools.event!=AreaTools.Event.ICE)continue;
                assert tools.winter && field(sample,a,"event").equals("冰面");
                ice=true;
                sample.tick(520,feet,sink);
                assert sample.territory.tools.event==AreaTools.Event.NONE;
                break;
            }
            assert ice==tools.winter;
            for(var tool:AreaTools.Tool.values()){
                var trial=new Game(pack,seats.subList(0,4),0,82,mode);
                var board=trial.territory;
                var kit=board.tools;
                assert board.offer(b,center,1);
                trial.tick(1,feet,sink);
                kit.held.put(a,tool);
                // Supply only the validated path, not a simulated world or raycast.
                if(tool==AreaTools.Tool.DASH||tool==AreaTools.Tool.SHOT){
                    assert !kit.use(a) && kit.held.get(a)==tool;
                    kit.paths.put(a,new AreaTools.Path(List.of(new Pos(1,0,0),new Pos(2,0,0),
                        new Pos(3,0,0)),tool==AreaTools.Tool.SHOT?4:0));
                }
                assert kit.use(a);
                trial.tick(2,feet,sink);
                assert !kit.held.containsKey(a) && kit.ready.get(a)==42;
                if(tool==AreaTools.Tool.ERASE)assert board.owners.isEmpty();
                assert board.offer(a,new Pos(5,0,0),25);
                trial.tick(3,feet,sink);
                switch(tool){
                    case SHOT -> {
                        assert kit.airborne.containsKey(a)&&board.points(a)==1;
                        trial.tick(4,feet,sink);
                        assert kit.airborne.isEmpty()&&board.points(a)==10;
                        assert !board.owners.containsKey(new Pos(1,0,0));
                    }
                    case DASH -> {
                        assert board.points(a)==4&&kit.paths.isEmpty();
                        for(int x=1;x<=3;x++)assert board.owners.get(new Pos(x,0,0))==0;
                    }
                    case SHIELD -> {assert kit.protectedAt(new Pos(5,0,0));}
                    case SPEED -> {assert kit.speed.containsKey(a);}
                    case RAINBOW -> {assert board.points(a)==25;}
                    case BRUSH,STAR -> {assert board.points(a)==9;}
                    default -> {}
                }
            }
        }
    }

    static void expansion(Game game,List<UUID> ids) {
        var t=game.territory;
        var starts=game.board().starts();
        assert t.owners.size()==ids.size();
        for(int i=0;i<ids.size();i++){
            assert t.points(ids.get(i))==1 && t.owners.get(starts.get(i))==i;
            assert game.board().cells().get(starts.get(i)).equals(t.colors.get(i));
        }
        UUID a=ids.getFirst();
        Pos p=starts.getFirst();
        int dz=p.z()<0?1:-1;
        var gap=new Pos(p.x(),0,p.z()+2*dz);
        var diagonal=new Pos(p.x()+1,0,p.z()+dz);
        t.offer(a,gap,1);
        game.tick(1,Map.of(),sink);
        assert !t.owners.containsKey(gap) && t.points(a)==1;
        assert t.offer(a,diagonal,2);
        game.tick(2,Map.of(),sink);
        assert t.points(a)==2 && t.owners.get(diagonal)==0;
        assert t.offer(a,gap,1);
        game.tick(3,Map.of(),sink);
        assert t.points(a)==3;
        t.offer(a,p,1);
        game.tick(4,Map.of(),sink);
        assert t.points(a)==3;
        if(ids.size()>2){
            game.eliminate(a,5,"exit");
            game.tick(5,Map.of(),sink);
            assert t.points(a)==0 && !t.owners.containsKey(p);
        }
        assert Arrays.stream(t.scores).sum()==t.owners.size();
    }

    static void directions(Pack pack) {
        var ids=seats.subList(0,2);
        var a=ids.get(0);
        var b=ids.get(1);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            if(x==0 && z==0)continue;
            var game=new Game(pack,ids,0,1);
            var t=game.territory;
            Pos start=t.starts().getFirst();
            int dz=-Integer.signum(start.z());
            // Approach from one of two directions so the destination is never the seed.
            Pos mid=new Pos(start.x()+(x==0 && z==-dz?1:0),0,start.z()+dz);
            assert t.offer(a,mid,1);
            game.tick(1,Map.of(),sink);
            assert t.points(a)==2;
            Pos next=new Pos(mid.x()+x,0,mid.z()+z);
            assert t.cells.contains(next) && !t.owners.containsKey(next);
            t.offer(b,next,.01);
            assert t.offer(a,next,2);
            game.tick(2,Map.of(),sink);
            assert t.owners.get(next)==0 && t.points(a)==3 && t.points(b)==1;
        }
    }

    static void ending(Pack pack) {
        directions(pack);
        var ids=seats.subList(0,2);
        var game=new Game(pack,ids,0,1);
        var other=new Game(pack,ids,0,2);
        var t=game.territory;
        var queue=new ArrayDeque<Pos>();
        var seen=new HashSet<>(t.owners.keySet());
        queue.add(t.starts().getFirst());
        int tick=0;
        while(!queue.isEmpty()){
            Pos p=queue.removeFirst();
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                var next=new Pos(p.x()+x,0,p.z()+z);
                if(!t.cells.contains(next)||!seen.add(next))continue;
                assert !game.done()&&t.offer(ids.getFirst(),next,1);
                game.tick(++tick,Map.of(),sink);
                assert t.owners.get(next)==0;
                queue.addLast(next);
            }
        }
        assert game.done()&&tick==t.cells.size()-2&&t.winners.equals(List.of(ids.getFirst()));
        assert other.territory.owners.size()==2;
        for(int i=0;i<2;i++){
            var start=other.territory.starts().get(i);
            var next=new Pos(start.x(),0,start.z()-Integer.signum(start.z()));
            assert other.territory.offer(ids.get(i),next,1);
            other.tick(2399+i,Map.of(),sink);
            assert field(other,ids.get(i),"countdown").equals((1-i)+" 秒");
        }
        assert other.territory.winners.equals(ids);
        Room room=new Room(pack,1);
        room.game=other;
        room.members.put(ids.getFirst(),"A");
        room.members.put(ids.getLast(),"B");
        for(UUID id:ids){
            var report=MatchReport.create(room,id,2400);
            assert report.outcome().equals("冠军 · A、B");
            assert report.personal().equals("占领 2 格");
            assert report.breakdown().stream().anyMatch(v->v.contains("净领先 0"));
        }
    }

    public static void main(String[] args)throws Exception {
        if(!PaintCheck.class.desiredAssertionStatus())throw new IllegalStateException("enable -ea");
        Path root=Files.createTempDirectory(Path.of("build"),"paint-");
        var packs=new Packs(root);
        packs.reload();
        if(args.length>0){
            try(var entries=Files.newDirectoryStream(Path.of(args[0]),"*.zip")){
                for(Path old:entries) if(!old.getFileName().toString().equalsIgnoreCase("paintwar.zip")) Files.copy(old,root.resolve("packs").resolve(old.getFileName()));
            }
            String initial=packs.reload();
            assert packs.all().size()==9:initial;
        }
        var oldPacks=Map.copyOf(packs.all());
        var file=root.resolve("packs/paintwar.zip");
        var original=Path.of("releases/1.0.0/candidate-01/paintwar.zip");
        Files.copy(original,file);
        var before=packs.reload();
        var prior=packs.all().get("paintwar");
        assert prior!=null:before;
        var legacy=new Game(prior,seats.subList(0,2),0,1);
        assert legacy.territory.owners.isEmpty();
        build(file,false,51);
        var candidate=Path.of("releases/1.1.0/candidate-01/paintwar.zip");
        assert Files.mismatch(file,candidate)==-1;
        Files.copy(candidate,file,StandardCopyOption.REPLACE_EXISTING);
        var report=packs.reload();
        if(args.length>1 && args[1].equals("reject")){
            assert report.contains("rules:territory_expansion"):report;
            assert packs.all().get("paintwar").hash().equals(prior.hash()):report;
            System.out.println("old core retained 1.0.0: "+report);
            return;
        }
        var pack=packs.all().get("paintwar");
        assert pack!=null && !pack.hash().equals(prior.hash()):report;
        assert legacy.territory.offer(seats.getFirst(),center,1);
        legacy.tick(1,Map.of(),sink);
        assert legacy.territory.points(seats.getFirst())==1;
        for(var old:oldPacks.values())assert old.hash().equals(packs.all().get(old.id()).hash());
        matrix(pack,false);
        ending(pack);
        festivals(pack);
        build(file,false,53);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(pack.hash());
        build(file,true,45);
        packs.reload();
        var square=packs.all().get("paintwar");
        assert !square.hash().equals(pack.hash());
        matrix(square,true);
        ending(square);
        festivals(square);
        assert new Game(pack,seats,0,1).territory.cells.size()==1961;
        build(file,false,51);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(pack.hash());
        for(var old:oldPacks.values())assert old.hash().equals(packs.all().get(old.id()).hash());
        Files.copy(original,file,StandardCopyOption.REPLACE_EXISTING);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(prior.hash());
        assert new Game(packs.all().get("paintwar"),seats,0,1).territory.owners.isEmpty();
        build(file,false,51);
        packs.reload();
        assert packs.all().get("paintwar").hash().equals(pack.hash());
        System.out.println("preserved="+oldPacks.size());
        System.out.println("300 cases OK + full, tie, reload, rollback "+file+" "+pack.hash());
    }
}
