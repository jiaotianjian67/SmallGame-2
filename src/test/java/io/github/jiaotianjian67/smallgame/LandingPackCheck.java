package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class LandingPackCheck {
    static void write(Path path,int height)throws Exception{
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(String part:Schema.PARTS){
                String body=switch(part){
                    case "arena" -> """
                        {"size":11,"layers":1,"spacing":4,"palette":{"blue_wool":"水面","orange_wool":"已封","stone":"跳台"},
                         "landing":{"height":%d,"pool":"blue_wool","platform":"stone","seal":"orange_wool"}}
                        """.formatted(height);
                    case "rules" -> """
                        {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],"end":"lastAlive","tie":"none",
                         "modes":[{"id":"classic","label":"经典","landing":{"window":100,"lives":3,"limit":0}},
                                  {"id":"race","label":"竞速","landing":{"window":100,"lives":0,"limit":1800}}]}
                        """;
                    default -> Files.readString(Path.of("examples/TNTRun",part+".json"))
                        .replace("arena:underlay","arena:landing\",\"rules:landing\",\"room:modes")
                        .replace("\"max\": 8","\"max\": 16");
                };
                zip.putNextEntry(new ZipEntry(part+".json"));
                zip.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("landing");
        var loader=new Packs(root);
        loader.reload();
        var path=root.resolve("packs/test.zip");
        write(path,40);
        var report=loader.reload();
        assert loader.all().size()==1:report;
        var pack=loader.all().values().iterator().next();
        var players=new ArrayList<UUID>();
        for(int n=1;n<=16;n++){
            players.add(UUID.randomUUID());
            var probe=new Game(pack,players,0,1);
            var m=probe.landing;
            m.resets.clear();
            for(int tick=1;tick<=4;tick++){
                var samples=new HashMap<UUID,Foot>();
                for(int j=0;j<n;j++){
                    UUID key=players.get(j);
                    var spot=m.spawn(j);
                    m.turn(key,(j+(tick==2||tick==4?1:0))%4);
                    samples.put(key,tick==4?new Foot(.5,40,.5,false):
                        new Foot(spot.x()+.5,tick==2?41.42:41,spot.z()+.5,tick!=2));
                }
                probe.tick(tick,samples,null);
                assert m.resets.isEmpty();
                for(var key:players){
                    var player=m.player(key);
                    assert player.due==100&&player.failures==0&&player.air==(tick==4);
                }
            }
            var game=new Game(pack,players,0,1);
            var b=game.board();
            ArenaGeometry.validate(b);
            assert b.cells().size()==121+8*Math.max(3,(n+1)/2)&&new HashSet<>(b.starts()).size()==n;
            for(Pos p:b.cells().keySet())assert ArenaGeometry.contains(b,p);
            var id=players.getFirst();
            var deck=new HashMap<UUID,Foot>();
            for(UUID key:players){
                game.landing.turn(key,2);
                deck.put(key,new Foot(.5,41,-5.5,true));
            }
            game.tick(1,deck,null);
            var spots=new HashSet<Pos>();
            for(int i=0;i<n;i++){
                Pos spot=game.landing.spawn(i);
                assert spots.add(spot)&&spot.z()>=6&&b.cells().containsKey(spot);
                assert game.landing.player(players.get(i)).due==100;
            }
            assert game.landing.player(id).due==100&&game.landing.spawn(0).z()==6;
            var jump=new HashMap<UUID,Foot>();
            var hit=new HashMap<UUID,Foot>();
            for(UUID key:players){
                jump.put(key,new Foot(.5,2,.5,false));
                hit.put(key,new Foot(.5,1,.5,true));
            }
            game.tick(2,jump,null);
            var writes=new ArrayList<Pos>();
            game.tick(3,hit,new Effects(){
                public void block(Pos p,String s){writes.add(p);assert s.equals("minecraft:orange_wool");}
                public void particle(Pos p){}
            });
            assert writes.equals(List.of(new Pos(0,0,0)));
            assert game.landing.round.owners.get(60)==0;
            for(UUID key:players)assert game.landing.player(key).points==1;
            for(UUID key:players)assert game.rankingPoints(key)==1;
        }
        var timed=new Game(pack,players,500,1,Room.modes(pack).get(1));
        var classic=new Game(pack,players,500,1,Room.modes(pack).get(0));
        assert timed.deadline()==2300:timed.deadline();
        timed.rebase(780);
        classic.rebase(780);
        assert timed.deadline()==2580&&classic.deadline()==0;
        timed.tick(781,Map.of(),null);
        assert timed.deadline()==2580&&timed.landing.player(players.getFirst()).due==100;
        for(int t=782;t<2580;t++)timed.tick(t,Map.of(),null);
        assert !timed.done()&&timed.deadline()==2580;
        timed.tick(2580,Map.of(),null);
        assert timed.done()&&timed.deadline()==0;
        write(path,51);
        loader.reload();
        assert loader.all().get(pack.id()).hash().equals(pack.hash());
    }
}
