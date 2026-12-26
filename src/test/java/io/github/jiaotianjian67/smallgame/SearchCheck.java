package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.*;

public final class SearchCheck {
    static Shape wood=new Shape("spruce_log","x");
    static void advance(SearchRound r,int end){
        while(r.tick<end){r.settle();r.begin(r.tick+1);}
    }
    static void scored(boolean infection){
        var r=new SearchRound(6,infection,123,List.of(wood),true,true);
        List<Integer> seeks=new ArrayList<>(),hides=new ArrayList<>();
        for(int i=0;i<6;i++)(r.hiding(i)?hides:seeks).add(i);
        int a=seeks.getFirst(),b=seeks.getLast(),h=hides.getFirst(),other=hides.getLast();
        advance(r,699);
        assert !r.activate(a,3,true)&&!r.activate(h,4,true);
        r.begin(700);
        assert r.activate(a,3,true)&&!r.activate(a,3,true)&&r.seats[a].boostUntil==760;
        assert !r.activate(a,4,false)&&r.activate(a,4,true)&&!r.activate(a,4,true);
        assert r.activate(other,4,false)&&!r.activate(other,4,false)&&r.ring(other);
        assert r.activate(h,5,false)&&!r.activate(h,5,false)&&r.seats[h].smokeUntil==740;
        assert r.inspect(a,h,false,3.01,true)==Hit.REJECT&&r.inspect(a,h,false,2,false)==Hit.REJECT;
        assert r.inspect(a,-1,false,1,true)==Hit.MISS&&r.seats[a].points==0&&r.seats[a].energy==4;
        advance(r,759);
        assert r.inspect(a,h,false,2,true)==Hit.REJECT;
        r.begin(760);
        r.seats[h].health=10; // 此处专测最后一斧的计分和转队
        assert r.inspect(a,h,false,3,true)==Hit.FOUND&&r.seats[a].points==5&&r.seats[a].energy==5;
        assert r.inspect(b,h,false,2,true)==Hit.REJECT&&r.seats[b].points==0;
        assert r.seats[h].smokeUntil==0&&r.seats[a].nextCheck==780;
        assert r.decoy(other,new Cell(2,1,2),true);
        advance(r,780);
        assert r.inspect(a,other,true,2,true)==Hit.DECOY&&r.seats[a].points==5;
        assert r.inspect(b,other,true,2,true)==Hit.REJECT&&r.seats[b].misses==0;
        advance(r,919);
        assert !r.seeking(h);
        r.begin(920);
        assert r.seeking(h)==infection&&r.activate(h,3,true)==infection;
        advance(r,1900);
        assert !r.autoBell(other);
        advance(r,3100);
        assert r.autoBell(other);
        advance(r,4300);
        assert !r.activate(hides.get(1),4,true);
        advance(r,4899);
        assert r.activate(a,3,true)&&r.activate(a,4,true)&&r.probe(a,false,1)==0;
        assert r.seats[a].nextCompass==5099&&r.seats[a].nextSprint==5139;
        advance(r,4900);
        assert r.seats[a].nextCompass==4960&&r.seats[a].nextSprint==4960&&r.seats[a].nextDetect==4960;
        assert r.probe(a,true,1)==1;
        advance(r,4959);
        assert !r.activate(a,3,true)&&r.probe(a,true,1)==-1;
        advance(r,4960);
        assert r.activate(a,3,true)&&r.activate(a,4,true)&&r.probe(a,true,1)==1&&r.probe(a,false,1)==0;
        assert r.seats[a].nextSprint==5020;
        advance(r,5500);
        r.settle();
        assert r.won(other)&&r.won(h)==infection&&!r.won(a);
        assert r.stats(a).found()==1&&r.stats(a).misses()==2;
    }
    static void combat(boolean infection){
        var r=new SearchRound(6,infection,124,List.of(wood),true,true);
        for(int tick=0;tick<=700;tick++){
            advance(r,tick);
            assert r.releaseCue()==(tick>=600&&tick%20==0?(700-tick)/20:-1);
        }
        int h=0,a=0;
        while(!r.hiding(h))h++;
        while(!r.seeking(a))a++;
        assert r.strike(a,h,false,3.1,1,true)==Hit.REJECT;
        assert r.strike(a,h,false,3,1,true)==Hit.DAMAGED;
        assert r.flashing(a,h)&&!r.flashing(-1,h)&&!r.flashing(h,h);
        assert r.seats[h].health==5&&r.hiding(h)&&r.seats[a].points==0;
        assert r.strike(a,h,false,2,1,false)==Hit.REJECT;
        advance(r,706);
        assert !r.flashing(a,h)&&r.releaseCue()==-1;
        advance(r,720);
        assert r.strike(a,h,false,2,1,false)==Hit.FOUND;
        assert !r.hiding(h)&&r.seats[a].points==5&&r.seats[a].found==1;
        assert r.strike(a,h,false,2,1,false)==Hit.REJECT;
    }
    public static void main(String[] args){
        assert Sidebar.wrap("状态 生命 20/20 · spruce_stairs").stream().anyMatch(line->line.contains("spruce_stairs"));
        for(int slot:new int[]{1,2,3,4,5,7,8}){
            var file=java.nio.file.Path.of("src/client/resources/assets/smallgame/items/tool_"+slot+".json");
            try{
                var model=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject().getAsJsonObject("model");
                var entry=model.getAsJsonArray("cases").get(0).getAsJsonObject();
                assert entry.get("when").getAsString().equals("gui");
                if(slot==7)assert entry.getAsJsonObject("model").get("model").getAsString().equals("minecraft:item/ender_eye");
            }catch(java.io.IOException e){throw new AssertionError(file.toString(),e);}
        }
        combat(true);combat(false);
        assert EXTRA.size()==24;
        for(String shape:EXTRA)new Shape(shape,"");
        for(int i=0;i<16;i++){
            var c=new SearchCamera(i%2==0);
            if(!c.armed)for(int t=0;t<110;t++)assert !c.update(true)&&c.flying;
            assert !c.update(false)&&c.flying;
            for(int t=1;t<=59;t++){
                assert !c.update(true)&&!c.flying;
                assert c.progress().endsWith(t*100/60+"%");
            }
            assert !c.update(false)&&c.progress().isEmpty();
            assert !c.flying&&!c.update(true)&&!c.update(false)&&c.flying;
            assert !c.update(true)&&!c.update(false)&&!c.flying;
            for(int t=1;t<=60;t++)assert c.update(true)==(t==60);
            assert c.progress().endsWith("100%");
            var landing=new SearchCamera.Landing();
            assert !landing.consume(false,false);
            assert !landing.consume(true,false);
            assert landing.consume(false,true)&&landing.done();
            assert !landing.consume(false,true);
            var held=new SearchCamera.Landing();
            assert !held.consume(false,true)&&held.done();
            var late=new SearchCamera.Landing();
            for(int t=0;t<10;t++)assert !late.consume(t==0,false);
            assert late.done()&&!late.consume(false,true);
            assert new SearchCamera.Landing().consume(true,true);
        }
        assert SearchCamera.inside(-16,1,16,16)&&!SearchCamera.inside(17,1,0,16);
        assert !SearchCamera.inside(0,13,0,16)&&!SearchCamera.inside(Double.NaN,1,1,16);
        scored(false);scored(true);
        var directions=new HashSet<String>();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)directions.add(bearing(x,z));
        assert directions.size()==9&&bearing(1,-1).equals("东北");
        for(int n=2;n<=32;n++)for(boolean infection:List.of(false,true)){
            var r=new SearchRound(n,infection,n,List.of(wood));
            var seekers=new ArrayList<Integer>();
            var hidden=new ArrayList<Integer>();
            for(int i=0;i<n;i++)(r.hiding(i)?hidden:seekers).add(i);
            assert seekers.size()==(n<=5?1:n<=10?2:3);
            int a=seekers.getFirst(),b=hidden.getFirst();
            assert r.view(a,b)==null&&r.view(-1,b)==null;
            var p=new Cell(1,1,1);
            r.pose(b,true,false,p,true);
            r.pose(b,false,false,p,true);
            assert r.copyError(b,new Shape("green_wool","")).contains("固定");
            assert r.view(b,b).fixed().equals(p)&&r.view(b,b).marked();
            if(hidden.size()>1){
                int c=hidden.get(1);
                r.pose(c,true,false,p,true);
                assert infection?r.view(b,c)==null:r.view(b,c).fixed()==null;
            }
            r.pose(b,true,false,p,true);
            assert r.free(p);
            for(var location:List.of(p,p,new Cell(2,1,1),p)){
                var landing=new SearchCamera.Landing();
                assert !landing.consume(false,false);
                assert !landing.consume(true,false)&&landing.consume(false,true);
                assert r.free(location);
                r.seats[b].fixed=location;
                assert !r.free(location);
                var camera=new SearchCamera(false);
                for(int tick=1;tick<=60;tick++)assert camera.update(true)==(tick==60);
                r.seats[b].fixed=null;
                assert r.free(location);
            }
            advance(r,699);
            assert r.inspect(a,b,false,1,true)==Hit.REJECT;
            advance(r,700);
            assert !r.view(a,b).marked()&&!r.copy(b,wood)&&!r.seats[b].copied;
            assert r.copyError(b,wood).contains("相同")&&r.copyError(b,null).contains("场内");
            assert r.copy(b,new Shape("spruce_log","y"))&&!r.copy(b,wood);
            assert r.copyError(b,wood).contains("用完");
            assert r.boost(b)&&!r.boost(b)&&r.ring(b)&&!r.ring(b);
            assert r.decoy(b,p,true)&&r.inspect(a,b,true,3,true)==Hit.DECOY;
            assert r.inspect(a,b,false,3,true)==Hit.REJECT;
            advance(r,710);
            assert r.inspect(a,b,false,3.001,true)==Hit.REJECT;
            assert r.inspect(a,b,false,3,false)==Hit.REJECT;
            r.seats[b].health=10;
            assert r.inspect(a,b,false,3,true)==Hit.FOUND;
            assert r.view(b,b)==null&&r.seats[a].energy==5;
            for(int who:seekers)assert r.inspect(who,b,false,2,true)==Hit.REJECT;
            if(hidden.size()>1){
                advance(r,869);
                assert !r.seeking(b);
                advance(r,870);
                assert r.seeking(b)==infection;
                int c=hidden.get(1);
                assert !r.view(b,c).marked();
                advance(r,1840);
                assert r.scheduled(c,true);
                advance(r,1900);
                assert r.scheduled(c,false);
                advance(r,4500);
                for(int j=1;j<hidden.size()-1;j++){
                    advance(r,r.tick+10);
                    assert r.inspect(a,hidden.get(j),false,1,true)==Hit.DAMAGED;
                    advance(r,r.tick+20);
                    assert r.inspect(a,hidden.get(j),false,1,true)==Hit.FOUND;
                }
                advance(r,Math.max(4900,r.tick));
                assert r.probe(a,true,64)==1&&r.probe(a,true,1)==-1;
                advance(r,5480);
                assert r.inspect(a,hidden.getLast(),false,1,true)==Hit.DAMAGED;
                advance(r,5500);
                assert r.inspect(a,hidden.getLast(),false,1,true)==Hit.FOUND;
            }
            r.settle();
            assert r.won(a)&&!r.won(b)&&r.stats(a).found()==hidden.size();
        }
        var timeout=new SearchRound(2,true,1,List.of(wood));
        advance(timeout,5500);
        timeout.settle();
        assert timeout.won(timeout.hiding(0)?0:1);
    }
}
