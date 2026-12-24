package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public class CareerChartCheck {
    static Field f(String id,String text){return new Field(id,id,text,"");}
    static CareerChart read(String page,Field... fields){
        return CareerChart.read(new View("",page,"",List.of(fields),List.of(),0,0,0));
    }
    public static void main(String[] args){
        var rank=f("rank","0 分 · 暂无排名");
        var zero=f("total","0 局 · 0 胜 · 0秒 · 提前退出 0 次");
        assert read("profile",rank,zero).values()[2].equals("—");
        var games=read("profile",rank,zero,f("game1","3 局 · 1 胜 · 2分12秒"));
        assert games.entries().getFirst().last().equals("33.3%");
        assert read("profile",rank,zero,f("game1","3 局 · 4 胜 · 3秒"))==null;
        var board=read("points",f("total","1 分 · 第 2 名"),new Field("rank0","第 1 名 · Player","8 分",""),
            new Field("rank1","第 2 名 · Other","2 分",""));
        assert board.entries().get(1).fraction()==.25;
        assert read("points",f("total","0 分"),new Field("rank0","第 1 名 · Test","0 分","")).entries().getFirst().fraction()==0;
        System.out.println("CareerChartCheck PASS");
    }
}
