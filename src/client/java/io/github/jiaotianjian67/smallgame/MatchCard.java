package io.github.jiaotianjian67.smallgame;

/** Presentation only. Retain the original field for tooltips and unknown server formats. */
record MatchCard(String game,String result,String context,String date,String detail) {
    static MatchCard from(Api.Field f){
        if(!f.id().startsWith("match")&&!f.id().startsWith("history_match"))return null;
        int split=f.label().lastIndexOf(" · ");
        String[] parts=f.value().split(" · ",5);
        if(split<1||parts.length!=5)return null;
        return new MatchCard(f.label().substring(0,split),f.label().substring(split+3),
            parts[1]+" · "+parts[0]+" · "+parts[2],parts[3],parts[4]);
    }
    int color(){
        return switch(result){
            case "胜利"->0xff78e6bf;
            case "失败"->0xffffa6a6;
            case "退出"->0xffffcc82;
            case "已淘汰"->0xffcbbaff;
            default->0xffa6d9fc;
        };
    }
    static String nav(String name){
        return name.endsWith("中心")&&name.length()>2?name.substring(0,name.length()-2):name;
    }
}
