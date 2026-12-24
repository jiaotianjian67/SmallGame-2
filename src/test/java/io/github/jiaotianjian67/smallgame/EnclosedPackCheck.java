package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class EnclosedPackCheck {
    static void profiles(com.google.gson.JsonObject data,List<UUID> players)throws Exception{
        var rules=data.getAsJsonObject("rules");
        var requires=data.getAsJsonObject("manifest").getAsJsonArray("requires");
        var template=rules.getAsJsonObject("targets").getAsJsonArray("templates").get(0).getAsJsonObject();
        template.addProperty("key","base");
        var profiles=Schema.parse("""
            {"default":"wolf","choices":[
                {"id":"wolf","entity":"minecraft:wolf","label":"犬","looks":[{"key":"base","name":"汪"}]},
                {"id":"cat","entity":"minecraft:cat","label":"猫","looks":[{"key":"base","name":"喵","variant":"tabby"}]},
                {"id":"fox","entity":"minecraft:fox","label":"狐","looks":[{"key":"base","name":"雪","variant":"snow","particle":true,"color":"ABCDEF"}]}]}
            """).getAsJsonObject();
        rules.add("targetProfiles",profiles);
        try{Schema.validate(data,"missing");throw new AssertionError();}catch(IllegalArgumentException ok){}
        requires.add("room:target_profiles");
        requires.add("targets:species");
        var pack=Schema.validate(data,"profiles");
        var r=new Room(pack,1);
        var a=players.getFirst();
        var b=players.getLast();
        r.add(a,"A",pack);
        r.add(b,"B",pack);
        assert r.profile().id().equals("wolf");
        try{r.selectProfile(b,"cat",1);throw new AssertionError();}catch(IllegalStateException ok){}
        r.ready(a,true,1);
        r.selectProfile(a,"cat",1);
        assert r.ready.contains(a);
        try{r.selectProfile(a,"fox",1);throw new AssertionError();}catch(IllegalStateException ok){}
        r.selectProfile(a,"fox",2);
        assert new Room(pack,2).profile().id().equals("wolf");
        r.ready(b,true,2);
        r.begin(r.countdown);
        try{r.selectProfile(a,"cat",1000);throw new AssertionError();}catch(IllegalStateException ok){}
        var seen=new ArrayList<CaptureRound.Spawn>();
        r.game.targets.tick(0,Set.of(0,1),new CaptureRound.World(){
            public void begin(int tick){}
            public boolean present(UUID id){return true;}
            public boolean remove(UUID id){return true;}
            public UUID spawn(CaptureRound.Spawn s,int expiry){seen.add(s);return UUID.randomUUID();}
        });
        assert seen.size()==4&&seen.stream().allMatch(s->s.name().equals("雪")&&s.look().variant().equals("snow")&&s.look().particle());
        var config=rules.getAsJsonObject("targets");
        requires.add("targets:pick");requires.add("targets:wander");
        config.addProperty("pickPercent",300);config.addProperty("reachTenths",40);
        config.addProperty("wander",true);config.addProperty("terrainWalk",true);
        for(var entity:List.of("fish","chicken")){
            var choice=profiles.getAsJsonArray("choices").get(0).getAsJsonObject().deepCopy();
            choice.addProperty("id",entity);choice.addProperty("entity","minecraft:"+entity);
            profiles.getAsJsonArray("choices").add(choice);
            var look=choice.getAsJsonArray("looks").get(0).getAsJsonObject();
            look.addProperty("variant",entity.equals("fish")?"warm":"cod");
            try{Schema.validate(data,"cross");throw new AssertionError();}catch(IllegalArgumentException expected){}
            for(var kind:entity.equals("fish")?List.of("cod","salmon","tropical_fish","pufferfish"):List.of("warm","cold","temperate")){
                look.addProperty("variant",kind);
                Schema.validate(data,"valid");
            }
        }
        config.addProperty("pickPercent",301);
        try{Schema.validate(data,"reject");throw new AssertionError();}catch(IllegalArgumentException expected){}
        config.addProperty("pickPercent",300);
        var box=new net.minecraft.world.phys.AABB(-.5,0,-.5,.5,1,.5);
        var pt=new net.minecraft.world.phys.Vec3(1.4,2.9,0);
        assert !TargetBoxes.expand(box,200).contains(pt)&&TargetBoxes.expand(box,300).contains(pt);
        for(double rise:new double[]{-1,-.5,.5,1}){
            assert TargetRules.Pace.progress(0,rise)==0&&TargetRules.Pace.progress(6,rise)==1;
            assert TargetRules.Pace.elevation(0,rise)==0&&TargetRules.Pace.elevation(6,rise)==rise;
            for(int age=1;age<=6;age++){
                double x=TargetRules.Pace.progress(age,rise),y=TargetRules.Pace.elevation(age,rise);
                if(x>0&&x<1)assert y>=Math.max(0,rise);
            }
        }
        profiles.getAsJsonArray("choices").get(2).getAsJsonObject().getAsJsonArray("looks").get(0).getAsJsonObject().addProperty("variant","tabby");
        try{Schema.validate(data,"variant");throw new AssertionError();}catch(IllegalArgumentException ok){}
    }
    static void write(Path path,String arena,String capability,boolean erase) throws Exception {
        write(path,arena,capability,erase,null);
    }
    static void write(Path path,String arena,String capability,boolean erase,String targets) throws Exception {
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(String part:Schema.PARTS){
                String json=Files.readString(Path.of("examples/TNTRun",part+".json"))
                        .replace("arena:underlay",capability).replace("\"max\": 8","\"max\": 16");
                if(part.equals("arena"))json=arena;
                if(part.equals("rules")&&!erase)json="""
                    {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
                     "end":{"type":"survival","timeout":1800},"tie":"none"}
                    """;
                if(capability.contains("rules:search")&&part.equals("rules"))json="""
                    {"variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
                     "end":"lastAlive","tie":"none","search":{"pool":[{"block":"snow_block"}],"decor":[{"x":12,"y":1,"z":0,"index":0}]},
                     "modes":[{"id":"classic","label":"经典","caught":"watch"},{"id":"convert","label":"感染","caught":"convert"}]}
                    """;
                if(targets!=null){
                    if(part.equals("manifest"))json=json.replace("\"arena:enclosure\"",
                            "\"arena:enclosure\",\"targets:wolf\",\"targets:capture\",\"scores:events\"");
                    if(part.equals("rules"))json=json.replace("\"variables\":","\"targets\":"+targets+",\"variables\":");
                    if(part.equals("views"))json=json.replace("\"fields\": [","\"fields\": [{\"id\":\"points\",\"label\":\"积分\"},");
                }
                zip.putNextEntry(new ZipEntry(part+".json"));
                zip.write(json.getBytes(UTF_8));
                zip.closeEntry();
            }
        }
    }
    static void capture(Packs packs,Path path,String arena) throws Exception {
        String targets="""
            {"entity":"minecraft:wolf","perSeat":4,"interval":5,"cooldown":6,
             "templates":[{"name":"示例","weight":1,"life":200,"hits":1,"points":3,"baby":false}]}
            """;
        write(path,arena,"arena:enclosure",false,targets);
        var report=packs.reload();
        var pack=packs.all().values().iterator().next();
        assert pack.data().getAsJsonObject("rules").has("targets"):report;
        byte[] original=Files.readAllBytes(path);
        String agile=targets.replace("\"baby\":false","\"baby\":false,\"agile\":true,\"armorColor\":\"Ffa500\"");
        String flags="arena:enclosure\",\"targets:agility\",\"targets:armor";
        write(path,arena,flags,false,agile);
        var loaded=packs.reload();
        var colored=packs.all().get(pack.id());
        assert !colored.hash().equals(pack.hash()):loaded;
        var seen=new ArrayList<CaptureRound.Spawn>();
        var run=new Game(colored,List.of(UUID.randomUUID(),UUID.randomUUID()),0,17);
        run.targets.tick(0,Set.of(0,1),new CaptureRound.World(){
            public void begin(int now){}
            public UUID spawn(CaptureRound.Spawn s,int expiry){seen.add(s);return UUID.randomUUID();}
            public boolean present(UUID id){return true;}
            public boolean remove(UUID id){return true;}
        });
        assert seen.size()==4&&seen.stream().allMatch(s->s.agile()&&s.armorColor()==0xffa500);
        for(String invalid:List.of("123456","\"12345\"","\"#ffaa00\"","\"12345g\"","null")){
            write(path,arena,flags,false,agile.replace("\"Ffa500\"",invalid));
            packs.reload();
            assert packs.all().get(pack.id()).hash().equals(colored.hash());
        }
        for(String cap:List.of("targets:agility","targets:armor")){
            write(path,arena,"arena:enclosure\",\""+cap,false,agile.replace("Ffa500","000000"));
            packs.reload();
            assert packs.all().get(pack.id()).hash().equals(colored.hash());
        }
        Files.write(path,original);
        packs.reload();
        assert packs.all().get(pack.id()).hash().equals(pack.hash());
        var live=new LinkedHashMap<UUID,Integer>();
        var world=new CaptureRound.World(){
            public void begin(int now){live.values().removeIf(t->t<=now);}
            public boolean present(UUID id){return live.containsKey(id);}
            public boolean remove(UUID id){return live.remove(id)!=null;}
            public UUID spawn(CaptureRound.Spawn s,int expiry){
                UUID id=UUID.randomUUID();
                assert !s.agile()&&s.armorColor()==-1;
                live.put(id,expiry);
                return id;
            }
        };
        var players=List.of(UUID.randomUUID(),UUID.randomUUID());
        for(int delay:new int[]{0,6}){
            var game=new Game(pack,players,0,17);
            var match=game.targets;
            for(int tick=0;tick<=1800;tick++){
                if(tick==1 || tick==1+delay || tick==1800){
                    var ids=new ArrayList<>(live.keySet());
                    for(int seat=0;seat<2;seat++)if(tick==1+delay*seat || tick==1800)
                        for(var button:CaptureRound.Button.values())
                            match.offer(new CaptureRound.Request(seat,ids.get(seat),button,true,true,2));
                }
                match.tick(tick,Set.of(0,1),world);
                assert live.size()<=8;
            }
            assert live.isEmpty();
            game.tick(1800,Map.of(),new PacksCheck.Stub());
            assert game.done() && game.champions.equals(players.subList(0,delay==0?2:1));
            for(var id:players)assert game.fields(id).stream().anyMatch(f->f.id().equals("points")&&f.value().equals("3"));
            assert game.rank(players.get(1))==(delay==0?1:2);
            for(var id:players)assert game.rankingPoints(id)==3;
        }
        profiles(pack.data().deepCopy(),players);
        var data=pack.data();
        data.getAsJsonObject("manifest").getAsJsonArray("requires").add("room:modes");
        String giant=targets.replace("\"hits\":1","\"speedPercent\":150,\"rare\":true,\"perHit\":true,\"hits\":5")
                .replace("\"points\":3","\"points\":2")
                .replace("\"perSeat\":4","\"grouping\":\"pairs\",\"rushTicks\":300,\"rushInterval\":10,\"perSeat\":4");
        data.getAsJsonObject("rules").add("modes",Schema.parse("""
            [{"id":"basic","label":"基础"},{"id":"teams","label":"团队","targets":%s},
            {"id":"solo","label":"单人","targets":%s}]
            """.formatted(giant,giant.replace("pairs","solo"))));
        var modesPack=Schema.validate(data,"modes");
        var four=List.of(players.getFirst(),players.getLast(),UUID.randomUUID(),UUID.randomUUID());
        var teamGame=new Game(modesPack,four,0,17,Room.modes(modesPack).get(1));
        var teams=teamGame.targets;
        var online=Set.of(0,1,2,3);
        teams.tick(0,online,world);
        assert teams.notice(0).contains("稀有") && teams.settings.templates().getFirst().speed()==150;
        UUID giantId=live.keySet().iterator().next();
        for(int n=0;n<5;n++){
            teams.offer(new CaptureRound.Request(n%2,giantId,CaptureRound.Button.ATTACK,true,true,1));
            teams.tick(1+6*n,online,world);
        }
        assert !live.containsKey(giantId) && Arrays.equals(teams.personal,new int[]{6,4,0,0});
        assert teams.points(four.get(2))==6 && teams.points(four.get(3))==4;
        teams.tick(1500,online,world);
        assert teams.notice(1500).contains("末段狂欢");
        teams.tick(1800,online,world);
        teamGame.tick(1800,Map.of(),new PacksCheck.Stub());
        assert teamGame.champions.equals(List.of(four.get(0),four.get(2))) && live.isEmpty();
        assert teamGame.rank(four.get(1))==2;
        var soloMode=Room.modes(modesPack).get(2);
        try {new Game(modesPack,players,0,1,soloMode);throw new AssertionError();}catch(IllegalArgumentException expected){}
        assert new Game(modesPack,players.subList(0,1),0,1,soloMode).targets.seats.size()==1;
        var rules=data.getAsJsonObject("rules");
        rules.remove("modes");
        var requires=data.getAsJsonObject("manifest").getAsJsonArray("requires");
        requires.add("targets:effects");
        requires.add("targets:events");
        var spec=rules.getAsJsonObject("targets");
        spec.addProperty("grouping","pairs");
        spec.addProperty("eventInterval",400);
        spec.addProperty("eventTicks",120);
        spec.addProperty("rushTicks",300);
        spec.addProperty("rushInterval",10);
        spec.add("events",Schema.parse("[\"giant\"]"));
        var regular=spec.getAsJsonArray("templates").get(0).getAsJsonObject();
        regular.addProperty("effect","blast");
        var big=regular.deepCopy();
        big.addProperty("tag","giant");
        big.addProperty("name","巨型");
        big.addProperty("scalePercent",180);
        big.addProperty("hits",5);
        spec.getAsJsonArray("templates").add(big);
        var party=new Game(Schema.validate(data,"party"),four,0,17).targets;
        var pushed=new HashSet<Integer>();
        var frozen=new HashSet<UUID>();
        var blasts=new HashSet<UUID>();
        var tools=party.tools;
        tools.area=new CaptureTools.Area(){
            public List<CaptureRound.Request> near(int seat){
                return live.keySet().stream().map(id->new CaptureRound.Request(seat,id,CaptureRound.Button.NET,true,true,2)).toList();
            }
            public Set<Integer> victims(UUID id){return Set.of(0,1,2,3);}
            public void burst(UUID id){assert blasts.add(id);}
            public void push(UUID id,int seat){assert pushed.add(seat);}
            public void freeze(UUID id,int until){frozen.add(id);}
        };
        tools.held[0]=CaptureTools.Item.NET;
        tools.use(0);
        party.tick(0,online,world);
        assert tools.held[0]==CaptureTools.Item.NET;
        for(int tick=1;tick<=3;tick++)party.tick(tick,online,world);
        assert live.size()==16;
        tools.use(0);
        tools.use(0);
        UUID same=live.keySet().iterator().next();
        party.offer(new CaptureRound.Request(0,same,CaptureRound.Button.ATTACK,true,true,1));
        party.offer(new CaptureRound.Request(2,same,CaptureRound.Button.INTERACT,true,true,1));
        tools.held[1]=CaptureTools.Item.FREEZE;
        tools.use(1);
        party.tick(4,online,world);
        assert party.captures[0]>=4 && party.captures[0]<=5 && party.captures[2]==1 && live.size()==16-party.captures[0]-1;
        assert party.breakdown(0).getFirst().contains("连击 "+party.captures[0]);
        assert party.breakdown(0).getLast().endsWith("× "+party.captures[0]);
        assert blasts.size()==16-live.size();
        assert pushed.equals(Set.of(1,3)) && frozen.size()==16 && tools.held[0]==null;
        assert party.points(four.get(1))==0 && party.points(four.get(0))==3*(16-live.size());
        for(var item:CaptureTools.Item.values()){
            if(item==CaptureTools.Item.NET || item==CaptureTools.Item.FREEZE)continue;
            tools.held[0]=item;
            tools.use(0);
            party.tick(10+item.ordinal(),online,world);
            assert tools.active(0,item,10+item.ordinal());
        }
        assert tools.highlight(0,14,true,64) && tools.highlight(0,113,true,0);
        assert !tools.highlight(0,114,true,1) && !tools.highlight(0,14,true,144.01);
        assert !tools.highlight(1,14,true,1) && tools.highlight(0,14,false,144);
        var lucky=new TargetMatch.Template("test",1,200,1,2,false,100,false,false,100,"lucky","normal");
        var noDrop=new Random(1){@Override public boolean nextBoolean(){return false;}};
        tools.reward(party,20,new CaptureRound.Contribution(0,same,1,true),lucky,online,new int[4],noDrop);
        assert tools.held[0]==null;
        tools.event="double";
        var hit=new CaptureRound.Contribution(0,same,1,true);
        var penalty=new int[4];
        for(String effect:List.of("double","slow","lucky")){
            var template=new TargetMatch.Template("test",1,200,1,2,false,100,false,false,100,effect,"normal");
            assert tools.reward(party,20,hit,template,online,penalty,new Random(1))==4;
        }
        assert tools.slow[1]==40 && tools.slow[3]==40 && tools.slow[2]==0;
        assert tools.held[0]!=null && !tools.active(0,CaptureTools.Item.DOUBLE,140);
        party.tick(400,online,world);
        assert party.notice(400).contains("巨型");
        party.tick(1500,online,world);
        assert tools.event.isEmpty();
        party.tick(1800,online,world);
        assert live.isEmpty();
        System.out.println("OFFLINE net, 7 items, 4 effects, ally exclusion, giant and rush");
        System.out.println("OFFLINE modes, 6/4 contribution, team rank and rush");
        for(String invalid:List.of(targets.replace("wolf","pig"),targets.replace("200","1801"),targets.replace("hits\":1","hits\":17"))){
            write(path,arena,"arena:enclosure",false,invalid);
            packs.reload();
            assert packs.all().get(pack.id()).hash().equals(pack.hash());
        }
        System.out.println("OFFLINE capture loader, duplicate input, cutoff, tied and first-to-score winners");
    }
    public static void main(String[] args) throws Exception {
        if(!EnclosedPackCheck.class.desiredAssertionStatus())throw new AssertionError();
        var root=Files.createTempDirectory("sg-enclosed");
        var packs=new Packs(root);
        packs.reload();
        var path=root.resolve("packs/test.zip");
        var starts=new StringJoiner(",");
        for(int i=-8;i<8;i++)starts.add("{\"x\":"+i+",\"z\":0}");
        var houses=new StringJoiner(",");
        for(int x:List.of(-7,3))for(int z:List.of(-7,3))
            houses.add("""
                {"x0":%d,"z0":%d,"x1":%d,"z1":%d,"height":4}
                """.formatted(x,z,x+4,z+4));
        String arena="""
            {"size":25,"layers":1,"spacing":4,"palette":{"stone":"路","glass":"墙"},
             "enclosure":{"floor":"stone","barrier":"glass","wall":3,"obstacles":[%s],"starts":[%s]}}
            """.formatted(houses,starts);
        write(path,arena,"arena:enclosure",false);
        var report=packs.reload();
        assert packs.all().size()==1:report;
        var pack=packs.all().values().iterator().next();
        assert pack.max()==16;
        var ids=new ArrayList<UUID>();
        for(int n=1;n<=16;n++){
            ids.add(UUID.randomUUID());
            var b=new Game(pack,ids,0,17).board();
            ArenaGeometry.validate(b);
            assert b.cells().size()==1313;
            assert b.cells().keySet().stream().allMatch(p->ArenaGeometry.contains(b,p));
            var used=new HashSet<Api.Pos>();
            for(int i=0;i<n;i++){
                var p=ArenaGeometry.spawn(b,i,n);
                assert used.add(p)&&p.z()==0&&b.cells().get(p).equals("minecraft:stone");
            }
        }
        for(int i=0;i<5;i++){
            String bad=switch(i){
                case 0->arena.replace(":-8,",":-7,");
                case 1->arena.replace("height\":4","height\":7");
                case 2->arena.replace("wall\":3","wall\":3.5");
                default->arena;
            };
            write(path,bad,i==3?"arena:underlay":"arena:enclosure",i==4);
            packs.reload();
            assert packs.all().get(pack.id()).hash().equals(pack.hash()):i;
        }
        capture(packs,path,arena);
        write(path,arena,"arena:enclosure\",\"rules:search\",\"views:disguise\",\"room:modes",false);
        var check=packs.reload();
        var searchPack=packs.all().get(pack.id());
        assert searchPack.data().getAsJsonObject("rules").has("search"):check;
        for(var mode:Room.modes(searchPack)){
            var match=new Game(searchPack,ids,0,7,mode);
            match.tick(5500,Map.of(),null);
            assert match.done()&&match.champions.size()==13;
        }
        // A valid projection can start below the legacy town's -2 elimination plane.
        var projected=searchPack.data().deepCopy();
        projected.getAsJsonObject("manifest").getAsJsonArray("requires").add("arena:search_pool");
        projected.getAsJsonObject("arena").add("searchPool",Schema.parse("{\"pool\":\"hide\",\"voteTicks\":200}"));
        var hidePack=Schema.validate(projected,"below");
        var card=new MapVote.Card("below","below","author","test");
        var entry=new MapVote.Entry("hide",card,2,16,"a".repeat(64),true);
        var belowStarts=java.util.stream.IntStream.range(0,16).mapToObj(i->new net.minecraft.core.BlockPos(i,-16,0)).toList();
        var map=new MapLibrary.Copy(entry,null,null,belowStarts,List.of(),null,false,Map.of(),null,true,true,"test");
        var feet=new HashMap<UUID,Api.Foot>();
        for(var id:ids)feet.put(id,new Api.Foot(feet.size()+.5,-15,.5,true));
        for(var mode:Room.modes(hidePack)){
            var projectedGame=new Game(hidePack,ids,0,7,mode,null,(i,pos)->pos,null,map);
            projectedGame.tick(720,feet,null);
            assert !projectedGame.done()&&ids.stream().allMatch(projectedGame::alive);
            var oldTown=new Game(searchPack,ids,0,7,mode);
            oldTown.tick(1,feet,null);
            assert ids.stream().noneMatch(oldTown::alive);
        }
        var ext=searchPack.data().deepCopy();
        var req=ext.getAsJsonObject("manifest").getAsJsonArray("requires");
        var spec=ext.getAsJsonObject("rules").getAsJsonObject("search");
        for(var name:SearchRound.EXTRA){
            var shape=new com.google.gson.JsonObject();
            shape.addProperty("block",name);
            spec.getAsJsonArray("pool").add(shape);
        }
        for(int step=0;step<3;step++){
            try{Schema.validate(ext,"reject");throw new AssertionError(step);}catch(IllegalArgumentException expected){}
            if(step==0)spec.addProperty("extendedShapes",true);
            if(step==1){req.add("views:extended_shapes");spec.addProperty("freeLook",true);}
            if(step==2)req.add("rules:free_look");
        }
        var enabled=Schema.validate(ext,"enabled");
        var session=new Game(enabled,ids,0,7,Room.modes(enabled).getFirst()).search;
        assert session.freeLook&&session.extendedShapes&&session.pool.size()==25;
        assert !new Game(searchPack,ids,0,7,Room.modes(searchPack).getFirst()).search.freeLook;
        String large="arena:enclosure\",\"arena:large_enclosure";
        for(int size:new int[]{31,39}){
            write(path,arena.replace("size\":25","size\":"+size),large,false);
            var loaded=packs.reload();
            var board=new Game(packs.all().get(pack.id()),ids,0,17).board();
            assert board.size()==size:loaded;
            ArenaGeometry.validate(board);
        }
        for(String cap:List.of(large,"arena:enclosure")){
            write(path,arena.replace("size\":25","size\":"+(cap.equals(large)?41:31)),cap,false);
            packs.reload();
            assert new Game(packs.all().get(pack.id()),ids,0,17).board().size()==39;
        }
        System.out.println("OFFLINE enclosure ZIP, 136 starts, 1313 blocks and 5 rejections");
    }
}
