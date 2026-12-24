package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.regex.Pattern;
import static io.github.jiaotianjian67.smallgame.Api.*;

/** Read the existing career fields once per revision. Unknown formats use the ordinary field list. */
record CareerChart(boolean board,String title,String[] captions,String[] values,List<Row> entries,String warning){
    record Row(String name,String first,String second,String last,double fraction,String tip){}
    private static final Pattern TOTAL=Pattern.compile("(\\d+) 局 · (\\d+) 胜 · (.+)");
    private static final Pattern RANK=Pattern.compile("第 (\\d+) 名 · (.+)");
    private static final Pattern POINTS=Pattern.compile("(\\d+) 分");
    private record Counts(long games,long wins){
        double ratio(){return games==0?0:(double)wins/games;}
        String rate(){return games==0?"—":String.format(Locale.ROOT,"%.1f%%",100*ratio());}
    }
    private static Counts counts(Field field){
        var m=TOTAL.matcher(field.value());
        if(!m.matches())throw new IllegalArgumentException();
        long games=Long.parseLong(m.group(1)),wins=Long.parseLong(m.group(2));
        if(wins>games)throw new IllegalArgumentException();
        return new Counts(games,wins);
    }
    private static CareerChart playtime(View v){
        var rows=new ArrayList<Row>();
        String[] values=new String[3];
        String notice="",scope="";
        for(var f:v.fields()){
            switch(f.id()){
                case "duration"->values[0]=f.value();
                case "average"->values[1]=f.value();
                case "played"->values[2]=f.value();
                case "warning"->notice=f.label()+" · "+f.value();
                case "scope"->scope=f.value();
                default->{
                    if(!f.id().startsWith("spent"))return null;
                    String[] parts=f.value().split(" · ",4);
                    if(parts.length!=4||!parts[1].matches("—|[0-9]{1,3}\\.[0-9]%"))return null;
                    double share=parts[1].equals("—")?0:Double.parseDouble(parts[1].substring(0,parts[1].length()-1))/100;
                    if(share>1)return null;
                    rows.add(new Row(f.label(),parts[0],parts[2],parts[1],share,f.label()+" · "+f.value()));
                }
            }
        }
        if(Arrays.asList(values).contains(null)||rows.size()>10)return null;
        return new CareerChart(false,scope,new String[]{"累计参赛","场均时长","计入场次"},values,rows,notice);
    }
    static CareerChart read(View v){
        if(v.page().equals("playtime"))return playtime(v);
        boolean board=v.page().equals("points");
        if(!board&&!v.page().equals("profile"))return null;
        var rows=new ArrayList<Row>();
        String name="",rank="",warning="";
        String[] values=null;
        long max=0;
        try{
            for(var f:v.fields()){
                if(f.id().equals("warning"))warning=f.label()+" · "+f.value();
                else if(f.id().equals("player"))name=f.value();
                else if(f.id().equals("rank"))rank=f.value();
                else if(f.id().equals("total")){
                    if(board)rank=f.value();
                    else{
                        var c=counts(f);
                        values=new String[]{""+c.games,""+c.wins,c.rate()};
                    }
                }else if(!board&&f.id().startsWith("game")){
                    var c=counts(f);
                    rows.add(new Row(f.label(),""+c.games,""+c.wins,c.rate(),c.ratio(),f.label()+" · "+f.value()));
                }else if(board&&f.id().startsWith("rank")){
                    var m=RANK.matcher(f.label());
                    var p=POINTS.matcher(f.value());
                    if(!m.matches()||!p.matches())return null;
                    long score=Long.parseLong(p.group(1));
                    max=Math.max(score,max);
                    rows.add(new Row(m.group(2),"#"+m.group(1),"",f.value(),score,f.label()+" · "+f.value()));
                }
            }
        }catch(IllegalArgumentException invalid){return null;}
        if(rows.size()>10||rank.isEmpty())return null;
        if(board){
            double scale=Math.max(1,max);
            rows.replaceAll(r->new Row(r.name,r.first,"",r.last,r.fraction/scale,r.tip));
            return new CareerChart(true,"我的积分   "+rank,new String[]{"本组人数","本组最高","胜利奖励"},
                new String[]{""+rows.size(),max+" 分","+1 分"},rows,warning);
        }
        if(values==null)return null;
        return new CareerChart(false,name+"    ·    "+rank,new String[]{"总场次","总胜场","总胜率"},values,rows,warning);
    }
}
