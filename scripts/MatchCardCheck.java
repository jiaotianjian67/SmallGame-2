package io.github.jiaotianjian67.smallgame;

/** Run with assertions on the client runtime classpath. */
public final class MatchCardCheck {
    public static void main(String[] args){
        for(var b:Lobby.tabs){
            assert !MatchCard.nav(b.label()).endsWith("中心");
            assert b.icon().startsWith("minecraft:");
        }
        assert MatchCard.nav("一键快配").equals("一键快配");
        for(String outcome:new String[]{"胜利","失败","退出","已淘汰","无人获胜","个人成绩"}){
            var m=MatchCard.from(new Api.Field("match2","示例 · 游戏 · "+outcome,
                "2 号房 · 经典 · 4分10秒 · 2026-12-21 12:34 · 第 2 名 · 30 分",""));
            assert m.game().equals("示例 · 游戏")&&m.result().equals(outcome);
            assert m.context().equals("经典 · 2 号房 · 4分10秒");
            assert m.date().equals("2026-12-21 12:34")&&m.detail().equals("第 2 名 · 30 分");
        }
        for(String id:new String[]{"warning","empty","match1"})
            assert MatchCard.from(new Api.Field(id,"未知","缺少数据",""))==null;
        System.out.println("MatchCardCheck PASS");
    }
}
