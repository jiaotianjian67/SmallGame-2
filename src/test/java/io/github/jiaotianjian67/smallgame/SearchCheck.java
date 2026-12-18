package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.*;

public final class SearchCheck {
    static Shape wood=new Shape("spruce_log","x");
    static void advance(SearchRound r,int end){
        while(r.tick<end){r.settle();r.begin(r.tick+1);}
    }
    public static void main(String[] args){
        for(int n=2;n<=16;n++)for(boolean infection:List.of(false,true)){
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
                assert r.view(b,c).fixed()==null;
            }
            r.pose(b,true,false,p,true);
            assert r.free(p);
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
                advance(r,4900);
                assert r.probe(a,true,64)==1&&r.probe(a,true,1)==-1;
                for(int j=1;j<hidden.size()-1;j++){
                    advance(r,r.tick+10);
                    assert r.inspect(a,hidden.get(j),false,1,true)==Hit.FOUND;
                }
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
