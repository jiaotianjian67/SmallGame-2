package io.github.jiaotianjian67.smallgame;

import java.util.ArrayList;

/** Precompute horizontal spans only when a new profile is opened. Clockwise from twelve. */
record CareerRing(Span[] spans,String other,boolean empty){
    record Span(int left,int right,int y,boolean win){}
    static CareerRing of(long games,long wins){
        var spans=new ArrayList<Span>();
        double sweep=games==0?0:Math.TAU*((double)wins/games);
        for(int y=-29;y<29;y++){
            int previous=0,start=-29;
            for(int x=-29;x<=29;x++){
                double dx=x+.5,dy=y+.5,r=dx*dx+dy*dy;
                int state=0;
                if(r>=21*21&&r<29*29){
                    double angle=Math.atan2(dx,-dy);
                    if(angle<0)angle+=Math.TAU;
                    state=angle<sweep?1:2;
                }
                if(state!=previous){
                    if(previous!=0)spans.add(new Span(start,x,y,previous==1));
                    start=x;previous=state;
                }
            }
        }
        return new CareerRing(spans.toArray(Span[]::new),Long.toString(games-wins),games==0);
    }
}
