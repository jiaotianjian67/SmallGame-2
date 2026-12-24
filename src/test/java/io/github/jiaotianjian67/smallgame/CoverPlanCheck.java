package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class CoverPlanCheck {
    static void run(){
        var data=new com.google.gson.JsonObject();
        try{
            for(String part:List.of("manifest","arena","rules","views")){
                var path=java.nio.file.Path.of("gamepacks/snowfight/src",part+".json");
                data.add(part,com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)));
            }
        }catch(java.io.IOException e){throw new AssertionError(e);}
        var raw=com.google.gson.JsonParser.parseString("""
            {"shapes":["circle","ring","octagon","clover"],"hole":3,
            "collapse":{"first":400,"interval":200,"steps":9,"warning":60,"radius":8}}
            """).getAsJsonObject();
        data.getAsJsonObject("arena").getAsJsonObject("cover").add("plan",raw);
        var plan=CoverPlan.parse(raw);
        for(int seed=0;seed<256;seed++){
            var name=plan.choose(seed,null);
            assert !plan.choose(seed,name).equals(name);
        }
        var next=data.deepCopy();
        var fill=next.getAsJsonObject("arena").getAsJsonObject("cover").getAsJsonObject("plan");
        fill.addProperty("hole",12);fill.addProperty("fill",true);
        fill.add("shapes",com.google.gson.JsonParser.parseString("[\"ring\"]"));
        fill.getAsJsonObject("collapse").addProperty("steps",8);
        fill.getAsJsonObject("collapse").addProperty("first",200);
        var ring=new Game(Schema.validate(next,"0".repeat(64)),List.of(new UUID(0,1),new UUID(0,2)),0,1);
        for(String name:List.of("ring","clover","octagon","circle")){
            var spec=next.deepCopy();
            var planSpec=spec.getAsJsonObject("arena").getAsJsonObject("cover").getAsJsonObject("plan");
            if(!name.equals("ring")){
                planSpec.remove("fill");
                planSpec.remove("hole");
                var single=new com.google.gson.JsonArray();single.add(name);planSpec.add("shapes",single);
            }
            var extended=Schema.validate(spec,"0".repeat(64));
            for(int n:new int[]{17,64,128}){
                var ids=java.util.stream.IntStream.range(0,n).mapToObj(i->new UUID(2,i)).toList();
                var wide=new Game(extended,ids,0,13);
                var occupied=new HashSet<Pos>();
                for(int i=0;i<n;i++){
                    var p=ArenaGeometry.spawn(wide.board(),i,n);
                    assert occupied.add(p)&&wide.cover().layers(p)>0&&wide.cover().height(p)==0:name+" "+n+" "+p;
                }
            }
        }
        var center=new Pos(0,0,0);
        var c0=ring.cover();
        var w=c0.collapse;
        var filled=new HashSet<Pos>();
        assert c0.layers(center)==0;
        for(int step=1;step<=8;step++){
            w.advance(step*200);
            int before=filled.size();
            for(int i=0;i<100&&w.due();i++){
                boolean clear=i!=0;
                assert w.drain(c0,192,p->{},p->clear&&filled.add(p))<=192;
            }
            assert !w.due()&&filled.size()>before;
            if(step==5)while(c0.harvest(new Pos(7,0,0),v->{})){}
        }
        assert c0.layers(center)==16&&c0.layers(new Pos(7,0,0))==0&&filled.size()==441;
        var pack=Schema.validate(data,"0".repeat(64));
        for(int n:new int[]{2,9,11,12,14,16}){
            var ids=new ArrayList<UUID>();
            for(int i=0;i<n;i++)ids.add(new UUID(1,i));
            var seen=new HashSet<String>();
            for(int seed=0;seed<64&&seen.size()<4;seed++){
                var game=new Game(pack,ids,0,seed);
                var b=game.board();
                if(!seen.add(b.footprint()))continue;
                ArenaGeometry.validate(b);
                var c=game.cover();
                var reached=new HashSet<Pos>();
                var queue=new ArrayDeque<Pos>();
                queue.add(new Pos(7,0,0));
                while(!queue.isEmpty()){
                    var p=queue.remove();
                    if(!reached.add(p))continue;
                    for(int i:new int[]{-1,1})for(var q:List.of(new Pos(p.x()+i,0,p.z()),new Pos(p.x(),0,p.z()+i))){
                        if(c.layers(q)>0&&c.ice(q)==0&&Math.abs(c.layers(p)-c.layers(q))<=8&&!reached.contains(q))queue.add(q);
                    }
                }
                for(int i=0;i<n;i++){
                    var p=ArenaGeometry.spawn(b,i,n);
                    assert reached.contains(p)&&c.height(p)==0:p;
                }
                assert b.cells().keySet().stream().anyMatch(p->Math.hypot(p.x(),p.z())>b.size()/3+3&&c.layers(p)>24);
                var wave=c.collapse;
                assert wave.advance(339).isEmpty()&&!wave.advance(340).isEmpty()&&!wave.due();
                wave.advance(2000);
                assert wave.radius==8&&wave.due();
                assert wave.drain(c,1,p->{throw new AssertionError();})==0;
                try{wave.drain(c,224,p->{throw new IllegalStateException();});throw new AssertionError();}
                catch(IllegalStateException expected){assert wave.cursor==0;}
                var gone=new HashSet<Pos>();
                while(wave.due()){
                    int used=wave.drain(c,224,p->{assert gone.add(p);});
                    assert used>0&&used<=224;
                }
                for(var p:b.cells().keySet())assert (c.layers(p)>0)==(CoverPlan.distance(p)<=64);
            }
            assert seen.size()==4;
        }
    }
}
