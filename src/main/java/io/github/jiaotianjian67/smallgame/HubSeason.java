package io.github.jiaotianjian67.smallgame;

import java.time.LocalDate;

/** Public hub calendar. Personal panel overrides never change another player's event. */
enum HubSeason {
    REGULAR("小游戏季","祝你玩得开心！"),CHRISTMAS("圣诞特别版","圣诞快乐！"),NEW_YEAR("元旦特别版","新年快乐！");
    final String title,greeting;
    HubSeason(String title,String greeting){this.title=title;this.greeting=greeting;}
    static HubSeason on(LocalDate date){
        int day=date.getMonthValue()*100+date.getDayOfMonth();
        return day>=1228||day<=107?NEW_YEAR:day>=1215?CHRISTMAS:REGULAR;
    }
    static volatile HubSeason active=on(LocalDate.now(java.time.ZoneOffset.ofHours(8)));
    static HubSeason current(){return active;}
}
