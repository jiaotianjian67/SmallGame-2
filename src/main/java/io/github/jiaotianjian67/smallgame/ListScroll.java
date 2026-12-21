package io.github.jiaotianjian67.smallgame;

/** Logical GUI pixels. The thumb reaches both limits even on short tracks. */
final class ListScroll {
    private int height,content;
    private double offset;
    private double grab=-1;
    void resize(int height,int content){
        this.height=Math.max(1,height);
        this.content=content;
        move(offset);
        if(max()==0)release();
    }
    void reset(){offset=0;release();}
    int max(){return Math.max(0,content-height);}
    int position(){return (int)Math.round(offset);}
    int thumb(){return max()==0?0:Math.min(height-1,Math.max(12,height*height/content));}
    int top(){return max()==0?0:(int)Math.round(offset*(height-thumb())/max());}
    void move(double value){offset=Math.clamp(value,0,max());}
    void wheel(double delta,int row){move(offset-delta*row/2.0);}
    boolean press(double y){
        if(max()==0||height<2||y<0||y>=height)return false;
        grab=y>=top()&&y<top()+thumb()?y-top():thumb()/2.0;
        drag(y);
        return true;
    }
    boolean drag(double y){
        if(grab<0)return false;
        move((y-grab)*max()/(height-thumb()));
        return true;
    }
    void release(){grab=-1;}
    int window(int total,int row){
        int first=position()/row;
        return Math.min(Lobby.lastWindow(total),Math.max(0,(first-8)/Lobby.STEP));
    }
}
