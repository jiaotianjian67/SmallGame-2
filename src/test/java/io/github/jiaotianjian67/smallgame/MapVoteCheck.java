package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import static io.github.jiaotianjian67.smallgame.MapVote.*;
import static io.github.jiaotianjian67.smallgame.MapMarkers.*;

public final class MapVoteCheck {
    static Entry map(String id,int min,boolean enabled){
        return new Entry("test",new Card(id,id,"author","intro"),min,24,"a".repeat(64),enabled);
    }
    static void reject(Runnable action){
        try{action.run();throw new AssertionError("expected rejection");}catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args)throws Exception{
        var policy=Policy.parse(Schema.parse("""
            {"pool":"test","choices":3,"voteTicks":200,"avoidRepeat":true}
            """).getAsJsonObject());
        var a=map("a",4,true);var b=map("b",4,true);var c=map("c",4,true);
        var catalog=List.of(a,b,c,map("disabled",4,false),map("large",8,true));
        var p=UUID.randomUUID();var q=UUID.randomUUID();
        var seats=Set.of(p,q,UUID.randomUUID(),UUID.randomUUID());
        var r=new Random(123);
        reject(()->new MapVote(policy,List.of(a,a),seats,null,null,0,r));
        reject(()->new MapVote(policy,catalog,seats,null,"disabled",0,r));
        reject(()->new MapVote(policy,catalog,Set.of(p),null,null,0,r));
        var single=new MapVote(policy,catalog,seats,"a","a",10,r);
        assert single.finish(seats,10)==a&&!single.cast(p,"a",10);
        var mutable=new ArrayList<>(catalog);
        var frozen=new MapVote(policy,mutable,seats,null,null,10,r);
        mutable.clear();
        assert !frozen.cast(p,"a",9)&&frozen.cast(p,"a",10);
        assert frozen.finish(seats,210)==a;
        var counts=new HashMap<String,Integer>();
        var ties=new HashSet<Entry>();
        for(int i=0;i<3000;i++){
            var vote=new MapVote(policy,catalog,seats,"c",null,10,r);
            assert vote.cards().size()==2&&!vote.cards().contains(c.card());
            assert !vote.cast(UUID.randomUUID(),"a",20)&&!vote.cast(p,"c",20);
            assert vote.cast(p,"a",20)&&vote.cast(p,"b",209)&&!vote.cast(p,"a",210);
            reject(()->vote.finish(seats,209));
            reject(()->vote.finish(Set.of(p,q),210));
            assert vote.finish(seats,210)==b&&vote.finish(seats,220)==b;
            var other=new MapVote(policy,catalog,seats,null,null,10,r);
            counts.merge(other.finish(seats,210).card().id(),1,Integer::sum);
            var tied=new MapVote(policy,catalog,seats,null,null,10,r);
            assert tied.cast(p,"a",20)&&tied.cast(q,"b",20);
            ties.add(tied.finish(seats,210));
        }
        assert ties.equals(Set.of(a,b))&&counts.size()==3;
        for(int n:counts.values())assert n>850&&n<1150;
        var pt=new Point(Kind.SPAWN,new BlockPos(1,5,2));
        var area=new Zone(Area.PICKUP,new BlockPos(0,4,0),new BlockPos(3,6,3));
        var data=new MapMarkers(List.of(pt),List.of(area));
        reject(()->new MapMarkers(List.of(pt,pt),List.of()));
        reject(()->new MapMarkers(List.of(pt),List.of(new Zone(Area.EXCLUDE,pt.at(),pt.at()))));
        reject(()->new MapMarkers(List.of(),Collections.nCopies(65,area)));
        reject(()->new MapMarkers(Collections.nCopies(513,pt),List.of()));
        for(var rotation:Rotation.values())for(int room=1;room<=4;room++){
            var origin=new BlockPos(room*512,160,0);
            var bound=new Zone(Area.PICKUP,origin.offset(-6,0,-6),origin.offset(6,6,6));
            var result=data.place(rotation,origin,bound);
            assert result.points().getFirst().at().equals(pt.at().rotate(rotation).offset(origin));
            assert result.zones().getFirst().contains(result.points().getFirst().at());
            reject(()->data.place(rotation,origin.above(2),bound));
        }
        var sixIds=List.of("f","a","b","c","d","e");
        var six=new MapVote(Policy.full("test",200,sixIds),
            List.of(a,b,c,map("d",4,true),map("e",4,true),map("f",4,true)),seats,"f",null,40,r);
        assert six.cards().stream().map(Card::id).toList().equals(sixIds);
        assert six.deadline==240&&six.cast(p,"f",40)&&six.cast(p,"e",239)&&!six.cast(p,"a",240);
        assert six.finish(seats,240).card().id().equals("e");
        var full=Policy.full("test",200,List.of("c","b","a"));
        var all=new MapVote(full,catalog,seats,"c",null,5,r);
        assert all.cards().stream().map(Card::id).toList().equals(List.of("c","b","a","large"));
        assert all.cast(p,"c",5)&&all.cast(p,"b",6)&&!all.cast(p,"large",7);
        assert all.status(p,"b").startsWith("已选择")&&!all.eligible("large");
        assert all.finish(seats,205)==b;
        for(int i=0;i<200;i++)assert new MapVote(full,catalog,seats,"b",null,0,r).finish(seats,200).accepts(seats.size());
        assert new MapVote(full,catalog,seats,"a","a",5,r).deadline==5;
        reject(()->Policy.full("test",200,List.of("c","c")));
        reject(()->new MapVote(full,catalog,seats,null,"large",0,r));
        System.out.println("MapVoteCheck PASS "+counts);
    }
}
