package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;
import java.util.stream.IntStream;

public final class OwnershipCheck {
    private static final List<UUID> IDS=IntStream.range(0,16).mapToObj(i->new UUID(0,i+1)).toList();

    static JsonObject config(){
        return JsonParser.parseString("""
            {"startTicks":400,"decreaseTicks":40,"minTicks":120,"randomMinPercent":100,
            "hidden":false,"counts":[{"from":2,"count":1},{"from":6,"count":2},{"from":11,"count":3}],
            "rangeTenths":25,"cooldownTicks":10,"immunityTicks":30,"duelImmunityTicks":15,
            "speedPercent":10,"item":"minecraft:baked_potato","warningTicks":[100,40]}
            """).getAsJsonObject();
    }
    private static Ownership state(int size){
        return new Ownership(config(),IDS.subList(0,size),0,23);
    }
    private static UUID other(Ownership o){
        return IDS.stream().filter(id->!o.holds(id)).findFirst().orElseThrow();
    }
    private static void handoff(){
        for(int n:new int[]{2,3}){
            var o=state(n);
            UUID a=o.holders().iterator().next(),b=other(o);
            assert !o.transfer(a,IDS.getLast(),1)&&!o.transfer(a,a,1)&&!o.transfer(b,a,1);
            assert o.transfer(a,b,1);
            assert !o.transferable(b,10)&&o.transferable(b,11);
            int delay=n==2?15:30;
            assert !o.transfer(b,a,delay)&&o.transfer(b,a,delay+1);
            assert o.visibleDeadline()==400;
            assert o.transfer(a,b,399)&&!o.transfer(b,a,400);
            assert o.advance(400).equals(List.of(b))&&o.expired(b);
            assert o.advance(400).isEmpty();
        }
        var o=state(16);
        var holders=List.copyOf(o.holders());
        UUID a=holders.getFirst(),b=holders.getLast(),c=other(o);
        assert !o.transfer(a,b,5);
        assert o.transfer(a,c,5)&&!o.transfer(b,c,5);
        assert !o.transfer(b,a,34)&&o.transfer(b,a,35);
        assert !o.transfer(a,b,400);
        var zero=config();
        zero.addProperty("cooldownTicks",0);
        zero.addProperty("immunityTicks",0);
        var fast=new Ownership(zero,IDS.subList(0,3),0,12);
        UUID x=fast.holders().iterator().next(),y=other(fast);
        assert fast.transfer(x,y,1)&&!fast.transfer(y,x,1)&&fast.transfer(y,x,2);
    }
    private static void departures(){
        var o=state(4);
        var first=o.holders().iterator().next();
        o.leave(first,399);
        var next=o.holders().iterator().next();
        assert !first.equals(next)&&!o.expired(first)&&o.visibleDeadline()==400;
        assert !o.transfer(next,first,399);
        o.leave(first,399);
        assert o.advance(400).equals(List.of(next))&&o.round()==2;
        assert o.visibleDeadline()==760;
        var last=o.holders().iterator().next();
        o.leave(last,760);
        assert o.expired(last)&&o.holders().isEmpty();
        assert o.advance(760).isEmpty()&&o.visibleDeadline()==0;

        var many=state(11);
        var ids=List.copyOf(many.holders());
        many.leave(ids.getFirst(),400);
        assert many.holders().size()==2;
        assert many.advance(400).size()==2;
        assert ids.stream().allMatch(many::expired)&&many.holders().size()==2;
        var reduced=state(6);
        for(var id:IDS.subList(0,6))if(!reduced.holds(id))reduced.leave(id,25);
        assert reduced.holders().size()==1&&reduced.visibleDeadline()==400;
    }
    private static void distribution(){
        for(int n=2;n<=16;n++){
            var ids=IDS.subList(0,n);
            int[] visits=new int[n];
            int count=n<6?1:n<11?2:3;
            var cfg=config();
            for(int seed=0;seed<2048;seed++){
                var o=new Ownership(cfg,ids,0,seed);
                assert o.holders().size()==count;
                for(UUID id:o.holders())visits[ids.indexOf(id)]++;
                if(seed==42)assert o.holders().equals(new Ownership(cfg,ids,0,seed).holders());
            }
            double mean=2048.0*count/n;
            for(int v:visits)assert Math.abs(v-mean)<mean*.30;
        }
    }
    private static void mystery(){
        var cfg=config();
        cfg.addProperty("hidden",true);
        cfg.addProperty("randomMinPercent",75);
        var lengths=new HashSet<Integer>();
        for(int seed=0;seed<512;seed++){
            var o=new Ownership(cfg,IDS,5,seed);
            o.rebase(180);
            assert o.hidden()&&o.visibleDeadline()==0&&o.advance(484).isEmpty();
            int elapsed=300;
            while(o.advance(185+elapsed).isEmpty()){
                elapsed++;
                assert elapsed<=400;
            }
            lengths.add(elapsed);
        }
        assert lengths.containsAll(List.of(300,400))&&lengths.size()>=95;
        var o=state(4);
        for(boolean hidden:List.of(false,true)){
            var rules=config();
            rules.addProperty("hidden",hidden);
            var alarm=new Ownership(rules,IDS.subList(0,4),0,23);
            var from=alarm.holders().iterator().next();
            var to=other(alarm);
            for(int tick=0;tick<=400;tick++){
                if(tick==327)assert alarm.transfer(from,to,tick);
                if(tick==361)alarm.leave(to,tick);
                if(tick>=361)assert !alarm.holds(to)&&alarm.holders().size()==1;
                assert alarm.warningBeat(tick)==(tick>=300&&tick<400&&tick%(tick<360?10:5)==0);
            }
            alarm.advance(400);
            assert !alarm.warningBeat(400);
            alarm.finish();
            assert !alarm.warningBeat(700);
        }
        var sources=List.of(IDS.get(0),IDS.get(1),IDS.get(2));
        assert HolderDisplay.closest(IDS.get(3),sources,x->Math.abs(x.getLeastSignificantBits()-2))==IDS.get(1);
        assert HolderDisplay.closest(IDS.get(2),sources,x->0)==IDS.get(2);
        assert HolderDisplay.closest(IDS.get(3),List.of(),x->0)==null;
        assert o.danger(299)==0&&o.danger(300)==1&&o.danger(359)==1&&o.danger(360)==2;
    }
    static JsonObject sample(){
        var data=JsonParser.parseString("""
            {"manifest":{"format":1,"level":"L1","requires":["core:1","room:large","arena:circle",
              "arena:radius_steps","room:modes","arena:inner_margin","rules:ownership","items:holder_speed"],
              "optional":[],"depends":[],"id":"sample","alias":"sample","name":"sample","mode":"solo",
              "version":"1.0.0","icon":"minecraft:snowball","description":"test","min":2,"max":16,"countdown":5,"grace":0},
             "views":{"title":"sample","goal":"sample","buttons":[],
               "fields":[{"id":"target","label":"goal"},{"id":"alive","label":"alive"},{"id":"time","label":"time"}]},
             "arena":{"shape":"circle","layers":1,"spacing":4,"outerMargin":0,"innerMargin":1,
                "radiusSteps":[{"from":2,"radius":6},{"from":9,"radius":12}],"palette":{"stone":"ground"}},
             "rules":{"end":"lastAlive","tie":"none","variables":{},
                 "modes":[{"id":"basic","label":"basic"}],
                 "events":[{"on":"fall","actions":[{"op":"eliminate"}]}]}}
            """).getAsJsonObject();
        data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().add("ownership",config());
        return data;
    }
    private static void invalid(String key,String json){
        var data=sample();
        var cfg=data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("ownership");
        cfg.add(key,JsonParser.parseString(json));
        try{
            Schema.validate(data,"bad");
            throw new AssertionError("Accepted "+key+"="+json);
        }catch(IllegalArgumentException expected){}
    }
    private static void integration(){
        invalid("speedPercent","31");
        invalid("speedPercent","1.5");
        invalid("startTicks","0");
        invalid("minTicks","401");
        invalid("rangeTenths","31");
        invalid("cooldownTicks","-1");
        invalid("hidden","1");
        invalid("warningTicks","[40,100]");
        invalid("counts","[{\"from\":2,\"count\":2}]");
        var data=sample();
        var pack=Schema.validate(data,"sample");
        for(int n=2;n<=16;n++){
            var game=new Game(pack,IDS.subList(0,n),20,99);
            game.rebase(200);
            assert game.deadline()==600;
            long now=200;
            for(int left=n,round=1;left>1;round++){
                int count=left<6?1:left<11?2:3;
                var victims=List.copyOf(game.ownership().holders());
                assert victims.size()==count&&game.round()==round;
                now+=Math.max(120,400-40*(round-1));
                game.tick(now-1,Map.of(),null);
                assert !game.done()&&game.deadline()==now;
                game.tick(now,Map.of(),null);
                for(var id:victims)assert !game.alive(id)&&game.ownership().expired(id)&&game.score(id)==now-200;
                left-=count;
                if(left==1)assert game.done()&&game.alive(game.winner())&&game.deadline()==0&&game.ownership().holders().isEmpty();
                else assert !game.done()&&game.winner()==null;
            }
        }
        var secret=data.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject().getAsJsonObject("ownership");
        // An exit at the exact expiry tick cannot pass that token to an innocent survivor.
        var exit=new Game(pack,IDS.subList(0,3),10,6);
        var owner=exit.ownership().holders().iterator().next();
        exit.quit(owner,410);
        exit.tick(410,Map.of(),null);
        assert !exit.done()&&exit.ownership().expired(owner)&&exit.round()==2;
        assert exit.ownership().holders().size()==1&&exit.deadline()==770;
        var replacement=exit.ownership().holders().iterator().next();
        exit.quit(replacement,769);
        exit.tick(769,Map.of(),null);
        assert exit.done()&&exit.alive(exit.winner())&&exit.ownership().holders().isEmpty();

        secret.remove("speedPercent");
        secret.getAsJsonArray("counts").remove(2);
        secret.getAsJsonArray("counts").remove(1);
        secret.addProperty("startTicks",240);
        secret.addProperty("decreaseTicks",20);
        secret.addProperty("minTicks",100);
        var fast=new Game(Schema.validate(data,"fast"),IDS,0,99);
        assert fast.ownership().speedPercent()==0;
        long elapsed=0;
        for(int i=0;i<15;i++){
            elapsed+=Math.max(100,240-i*20);
            assert fast.deadline()==elapsed;
            fast.tick(elapsed,Map.of(),null);
        }
        assert fast.done()&&fast.winner()!=null;

        secret.addProperty("startTicks",400);
        secret.addProperty("decreaseTicks",40);
        secret.addProperty("minTicks",120);
        secret.addProperty("hidden",true);
        secret.addProperty("randomMinPercent",75);
        var game=new Game(Schema.validate(data,"secret"),IDS,20,99);
        for(int tick=21;tick<500;tick++){
            game.tick(tick,Map.of(),null);
            assert game.deadline()==0;
        }
        assert game.round()==2;
    }
    public static void main(String[] args){
        integration();
        distribution();
        handoff();
        departures();
        mystery();
        System.out.println("OwnershipCheck PASS 2..16, assignment, expiry, leave, contest, immunity, hidden");
    }
}
