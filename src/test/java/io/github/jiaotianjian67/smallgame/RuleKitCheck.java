package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;
import com.google.gson.JsonParser;

public final class RuleKitCheck {
    private static final UUID A=new UUID(1,1),B=new UUID(1,2),C=new UUID(1,3);
    private static final String BALL="knockback_snowball",FEATHER="double_jump_feather";
    private static final BiConsumer<UUID,String> NO_ITEM=(id,item)->{throw new AssertionError(item);};
    private static RuleKit.Plan read(String kit)throws Exception{
        return RuleKit.read(Schema.parse("{\"modes\":[{\"id\":\"classic\"},{\"id\":\"party\"}],\"kit\":"+kit+"}").getAsJsonObject());
    }
    private static void invalid(String kit)throws Exception{
        try{read(kit);throw new AssertionError(kit);}
        catch(IllegalArgumentException expected){assert !expected.getMessage().isBlank();}
    }
    private static void validate()throws Exception{
        assert RuleKit.read(Schema.parse("{}").getAsJsonObject())==null;
        for(String kit:List.of("1","{}","{\"events\":{}}","{\"events\":[]}","{\"events\":[false]}",
                "{\"events\":[{\"on\":\"start\",\"points\":1}],\"scoreWin\":1}",
                "{\"events\":[{\"on\":\"start\",\"points\":1}],\"script\":\"x\"}",
                "{\"events\":[{\"on\":\"start\",\"grant\":\"knockback_snowball\"}],\"scoreWin\":true}",
                "{\"events\":[{\"on\":\"start\",\"mode\":\"party\",\"points\":1}],\"scoreWin\":true}"))invalid(kit);
        for(String row:List.of("{}", "{\"on\":\"start\"}",
                "{\"on\":\"start\",\"points\":0}", "{\"on\":\"start\",\"points\":101}",
                "{\"on\":\"start\",\"points\":-101}", "{\"on\":\"start\",\"points\":\"2\"}",
                "{\"on\":\"start\",\"points\":1,\"mode\":\"unknown\"}",
                "{\"on\":\"start\",\"command\":\"kill\",\"points\":1}",
                "{\"on\":\"eliminate\",\"grant\":\"knockback_snowball\"}",
                "{\"on\":\"skill\",\"id\":\"boost\",\"cooldown\":19,\"points\":2}",
                "{\"on\":\"skill\",\"id\":\"drop all\",\"cooldown\":100,\"points\":1}",
                "{\"on\":\"skill\",\"id\":\"boost\",\"cooldown\":100,\"grant\":\"diamond\"}",
                "{\"on\":\"survive\",\"every\":1,\"points\":2}",
                "{\"on\":\"round\",\"from\":2,\"repeatFrom\":2,\"every\":3,\"points\":5}",
                "{\"on\":\"round\",\"from\":0,\"every\":3,\"points\":5}",
                "{\"on\":\"timer\",\"after\":0,\"points\":5}",
                "{\"on\":\"timer\",\"after\":1,\"every\":72001,\"points\":5}",
                "{\"on\":\"exec\",\"points\":4}"))
            invalid("{\"events\":["+row+"]}");
        String skill="{\"on\":\"skill\",\"id\":\"jump\",\"cooldown\":20,\"points\":1}";
        invalid("{\"events\":["+skill+","+skill+"]}");
        invalid("{\"events\":["+String.join(",",IntStream.range(0,9).mapToObj(i->skill.replace("jump","s"+i)).toList())+"]}");
        invalid("{\"events\":["+String.join(",",Collections.nCopies(17,"{\"on\":\"start\",\"points\":1}"))+"]}");
        try{
            RuleKit.read(JsonParser.parseString("{\"kit\":{\"events\":[{\"on\":\"start\",\"points\":1.25}]}}").getAsJsonObject());
            throw new AssertionError("fractional points");
        }catch(IllegalArgumentException expected){}
    }
    private static void roundGrants()throws Exception{
        var plan=read("""
            {"events":[{"on":"round","mode":"party","from":11,"repeatFrom":16,"every":3,"grant":"knockback_snowball"}]}
            """);
        assert !plan.scoreWin()&&!plan.hasScores()&&plan.hasRounds()&&plan.hasGrants()&&plan.grants().equals(Set.of(BALL));
        var ids=IntStream.range(1,33).mapToObj(i->new UUID(1,i)).toList();
        var party=new RuleKit(plan,ids,"party");
        var classic=new RuleKit(plan,ids,"classic");
        var grants=new HashSet<UUID>();
        for(int round=0;round<512;round++){
            boolean expected=round==11||round>=16&&(round-16)%3==0;
            assert expected==RuleKit.scheduled(round,11,16,3);
            assert RuleKit.scheduled(round,2,0,4)==(round>=2&&(round-2)%4==0);
            assert !RuleKit.scheduled(round,0,0,0);
            assert !classic.tick(round,round,id->true,NO_ITEM);
            grants.clear();
            boolean issued=party.tick(round,round,id->!A.equals(id),(id,item)->{
                assert BALL.equals(item)&&!A.equals(id)&&grants.add(id);
            });
            assert issued==expected&&grants.size()==(expected?31:0);
            assert !party.tick(round,round,id->true,NO_ITEM);
        }
        assert !party.tick(513,11,id->true,NO_ITEM);
    }
    private static void skillsAndScores()throws Exception{
        var plan=read("""
            {"scoreWin":true,"events":[
                {"on":"start","points":-10},
                {"on":"timer","after":5,"points":1},
                {"on":"survive","every":20,"points":3},
                {"on":"eliminate","points":-4},
                {"on":"skill","id":"jump","cooldown":40,"grant":"double_jump_feather","points":2},
                {"on":"skill","id":"ball","mode":"party","cooldown":100,"grant":"knockback_snowball"}
            ]}
            """);
        assert plan.scoreWin()&&plan.hasScores()&&!plan.hasRounds()&&plan.grants().equals(Set.of(BALL,FEATHER));
        var r=new RuleKit(plan,List.of(A,B),"party");
        var next=new RuleKit(plan,List.of(A,B),"classic");
        assert r.skills().equals(Set.of("jump","ball"))&&next.skills().equals(Set.of("jump"));
        assert !r.tick(-1,0,id->true,NO_ITEM)&&!r.tick(0,0,id->true,NO_ITEM)&&!r.tick(0,0,id->true,NO_ITEM);
        assert r.points(A)==-10&&r.points(B)==-10&&r.points(C)==0&&next.points(A)==0;
        assert r.winners(id->true).equals(List.of(A,B))&&r.winners(id->false).isEmpty();
        var issued=new ArrayList<String>();
        BiConsumer<UUID,String> give=(id,item)->issued.add(item);
        assert !r.use(C,"jump",0,NO_ITEM)&&!r.use(A,"bad",0,NO_ITEM);
        assert r.use(A,"jump",0,give)&&r.use(B,"jump",0,give)&&r.use(A,"ball",0,give);
        assert issued.equals(List.of(FEATHER,FEATHER,BALL));
        assert !r.use(A,"jump",39,NO_ITEM)&&r.remaining(A,"jump",39)==1&&r.remaining(A,"ball",39)==61;
        assert !r.tick(5,0,id->true,NO_ITEM)&&!r.tick(6,0,id->true,NO_ITEM);
        assert r.points(A)==-7&&r.points(B)==-7;
        r.eliminate(B);r.eliminate(B);r.eliminate(C);
        assert !r.tick(20,0,id->true,NO_ITEM)&&r.points(A)==-4&&r.points(B)==-11;
        assert !r.tick(40,0,id->false,NO_ITEM)&&r.points(A)==-4;
        assert !r.use(B,"jump",40,NO_ITEM)&&r.use(A,"jump",40,give)&&r.points(A)==-2;
        assert r.winners(id->true).equals(List.of(A))&&r.winners(B::equals).equals(List.of(B));
        assert next.remaining(A,"jump",40)==0&&next.points(B)==0;
    }
    private static void budgets()throws Exception{
        var plan=read("""
            {"events":[{"on":"timer","after":5,"every":20,"grant":"double_jump_feather"},
                       {"on":"timer","after":5,"every":20,"grant":"knockback_snowball","points":100}]}
            """);
        var r=new RuleKit(plan,List.of(A),null);
        var grants=new ArrayList<String>();
        assert r.tick(500,0,id->true,(id,item)->grants.add(item));
        assert grants.equals(List.of(BALL))&&r.points(A)==100;
        assert !r.tick(504,0,id->true,NO_ITEM)&&!r.tick(5,0,id->true,NO_ITEM);
        for(int i=0;i<10_002;i++)assert r.tick(505+20L*i,0,id->true,(id,item)->{});
        assert r.points(A)==1_000_000;
        for(var roster:List.of(List.<UUID>of(),List.of(A,A),IntStream.range(0,129).mapToObj(i->new UUID(0,i)).toList())){
            try{new RuleKit(plan,roster,null);throw new AssertionError("invalid roster");}
            catch(IllegalArgumentException expected){}
        }
    }
    static void roomIntegration()throws Exception{
        var data=new com.google.gson.JsonObject();
        for(String key:List.of("manifest","arena","rules","views"))
            data.add(key,Schema.parse(java.nio.file.Files.readString(java.nio.file.Path.of("gamepacks/colorparty/src/"+key+".json"))));
        var rules=data.getAsJsonObject("rules");
        var kit=rules.getAsJsonObject("kit");
        kit.addProperty("scoreWin",true);
        kit.getAsJsonArray("events").add(JsonParser.parseString("""
            {"on":"skill","id":"boost","cooldown":100,"points":5,"grant":"knockback_snowball"}
            """));
        var pack=Schema.validate(data,"kit");
        assert Pages.victory(pack).contains("个人积分");
        var room=new Room(pack,1);
        for(var id:List.of(A,B,C))room.add(id,id.toString(),pack);
        room.selectMode(A,"party");
        for(var id:List.of(A,B,C))room.ready(id,true,1);
        room.begin(200);
        room.grantItems(200);
        assert room.skill(A,"boost",201).startsWith("已使用");
        assert room.item(A).equals(BALL)&&room.consumeItem(A,201)&&room.item(A).isEmpty();
        assert room.skill(A,"boost",202).contains("冷却");
        room.game.eliminate(A,202,"fall");
        assert !room.skill(A,"boost",302).startsWith("已使用");
        room.game.eliminate(B,202,"fall");
        room.game.tick(203,Map.of(),null);
        assert room.game.done()&&A.equals(room.game.winner())&&room.game.rank(A)==1;
        assert MatchReport.create(room,A,203).result()==MatchReport.Result.WIN;
        var next=new Game(pack,List.of(A,B,C),200,7);
        assert next.kit.use(A,"boost",1,(id,item)->{});
        next.quit(A,202);
        next.eliminate(B,202,"fall");
        next.tick(203,Map.of(),null);
        assert next.champions.size()==2&&next.rank(B)==1&&next.snapshotRanks().applyAsInt(C)==1;
    }
    public static void main(String[] args)throws Exception{
        roomIntegration();
        if(!RuleKitCheck.class.desiredAssertionStatus())throw new AssertionError("需要 -ea");
        validate();roundGrants();skillsAndScores();budgets();
        System.out.println("RuleKitCheck PASS 32 seats, 512 rounds, schedules, skill isolation, scoring, budgets, invalid inputs");
    }
}
