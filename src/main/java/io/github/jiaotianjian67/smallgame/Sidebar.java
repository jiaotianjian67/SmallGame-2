package io.github.jiaotianjian67.smallgame;

import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.Field;

/** Layout for the vanilla objective only. Each score is a separately rendered component. */
final class Sidebar {
    static final int WIDTH=140,ROWS=15; // 预留两个全角字，避免短尾单独占一行。
    private static final String COLORS="0123456789abcdefr";
    private static final String STYLES="klmno";

    // Vanilla has no client width negotiation. Budget GUI pixels, including bold and wide glyphs.
    private static int advance(int cp){
        if(cp==' ')return 4;
        return cp<127?6:cp>0xffff?12:10;
    }
    private static boolean identifier(int c){
        return c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_';
    }
    static List<String> wrap(String text){return wrap(text,WIDTH);}
    private static List<String> wrap(String text,int budget){
        var rows=new ArrayList<String>();
        var line=new StringBuilder();
        String color="",styles="";
        int width=0;
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);
            i+=Character.charCount(cp);
            if(cp=='\r')continue;
            if(cp=='§'&&i<text.length()){
                char code=Character.toLowerCase(text.charAt(i));
                if(COLORS.indexOf(code)>=0||STYLES.indexOf(code)>=0){
                    i++;
                    if(COLORS.indexOf(code)>=0){
                        color=code=='r'?"":"§"+code;
                        styles="";
                    }else if(styles.indexOf(code)<0)styles+="§"+code;
                    line.append('§').append(code);
                    continue;
                }
            }
            int pixels=advance(cp)+(styles.contains("§l")?1:0);
            boolean moveWord=false;
            if(width>0&&identifier(cp)&&i>=2&&text.charAt(i-2)==' '){
                int end=i;
                while(end<text.length()&&identifier(text.charAt(end))&&(end-i+1)*pixels<=budget)end++;
                int wordWidth=(end-i+1)*pixels;
                moveWord=wordWidth<=budget&&width+wordWidth>budget;
            }
            if(cp=='\n'||width+pixels>budget||moveWord){
                if(width>0)rows.add(line.toString());
                line.setLength(0);
                line.append(color).append(styles);
                width=0;
                if(cp=='\n'||cp==' ')continue;
            }
            line.appendCodePoint(cp);
            width+=pixels;
        }
        if(width>0||rows.isEmpty())rows.add(line.toString());
        return rows;
    }

    private static String shorten(String row){
        return wrap(row,WIDTH-11).getFirst()+"…";
    }

    static List<String> lines(List<Field> fields,List<String> title){
        boolean ranked=fields.stream().anyMatch(Standings::header);
        var groups=new ArrayList<List<String>>();
        boolean live=ranked&&!fields.isEmpty()&&fields.getFirst().id().equals("alive");
        if(!live&&title.size()>1)groups.add(title.subList(1,title.size()));
        for(var f:fields){
            if(live&&!f.id().equals("alive"))continue;
            if(f.id().equals("time")||f.id().equals("sg:config")||Standings.contains(f))continue;
            if(groups.size()==(ranked?12:ROWS))break;
            groups.add(wrap("§7"+f.label()+" §f"+f.value()));
        }
        int parameters=groups.size();
        var ranks=Standings.visible(fields,Math.min(1+Standings.DEFAULT_ROWS,ROWS-parameters));
        for(var f:ranks){
            String color=Standings.header(f)?"§6":Standings.self(f)?"§b":"§f";
            groups.add(wrap(color+f.label()+" §7"+f.value()));
        }
        if(live)for(var f:fields){
            if(groups.size()>=ROWS)break;
            if(f.id().equals("alive")||f.id().equals("time")||Standings.contains(f))continue;
            groups.add(wrap("§7"+f.label()+" §f"+f.value()));
        }
        // Reserve the first line of each field before sharing spare lines among continuations.
        int[] take=new int[groups.size()];
        Arrays.fill(take,1);
        int spare=ROWS-groups.size();
        for(int depth=1;spare>0;depth++){
            int before=spare;
            for(int i=0;i<groups.size()&&spare>0;i++){
                if(groups.get(i).size()>depth){take[i]++;spare--;}
            }
            if(before==spare)break;
        }
        var result=new ArrayList<String>(ROWS);
        for(int i=0;i<groups.size();i++){
            var group=groups.get(i);
            result.addAll(group.subList(0,take[i]));
            if(take[i]==group.size())continue;
            // With no second row keep both rank and score, shortening only the player name.
            if(i>=parameters&&i<parameters+ranks.size()&&take[i]==1&&!Standings.header(ranks.get(i-parameters))){
                var f=ranks.get(i-parameters);
                String name=f.label(),score=f.value();
                int keep=120-14-score.codePoints().map(Sidebar::advance).sum();
                if(keep>=30){
                    result.set(result.size()-1,(Standings.self(f)?"§b":"§f")
                        +wrap(name,keep).getFirst()+"… §7"+score);
                    continue;
                }
            }
            result.set(result.size()-1,shorten(result.getLast()));
        }
        return result;
    }
}
