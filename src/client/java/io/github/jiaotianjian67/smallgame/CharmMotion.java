package io.github.jiaotianjian67.smallgame;

/** Logical GUI pixels. Integrate a damped spring in bounded steps, even after a stalled frame. */
final class CharmMotion {
    final int index;
    double anchorX,anchorY,restY;
    boolean held;
    private double px,py,vx,vy,offsetX,offsetY,maxX,maxY,minY,fx,fy;
    private CharmMotion above,below;
    private int size=1;
    private double spacing=44;
    static CharmMotion[] chain(){return chain(3);}
    static CharmMotion[] chain(int count){
        var nodes=new CharmMotion[count];
        for(int i=0;i<count;i++){nodes[i]=new CharmMotion(i);nodes[i].size=count;}
        for(int i=1;i<nodes.length;i++){nodes[i].above=nodes[i-1];nodes[i-1].below=nodes[i];}
        return nodes;
    }
    CharmMotion(int index){this.index=index;}
    double x(){return px;}
    double y(){return py;}
    void layout(int edge,int top,int height,int width,int screenHeight){
        double a=edge+Math.min(24,(width-edge)*.42);
        double b=top+12;
        double end=Math.min(screenHeight-23,top+height-25);
        double step=Math.min(48,(end-b-40)/Math.max(1,size-1));
        spacing=Math.min(44,step);
        double rest=b+40+index*step;
        double bottom=end-(size-1-index)*spacing;
        if(a==anchorX&&b==anchorY&&rest==restY&&maxX==width-19&&maxY==bottom)return;
        anchorX=a;anchorY=b;restY=rest;minY=b+24+index*spacing;
        maxX=width-19;maxY=bottom;
        held=false;px=a;py=restY;vx=vy=0;
    }
    boolean hit(double x,double y){
        return Math.abs(x-px)<=15&&Math.abs(y-py)<=Math.min(16,spacing/2);
    }
    boolean press(double x,double y){
        if(!hit(x,y))return false;
        offsetX=px-x;offsetY=py-y;held=true;vx=vy=0;
        return true;
    }
    void drag(double x,double y){
        if(!held)return;
        double dx=x+offsetX-anchorX,dy=y+offsetY-restY;
        double ratio=Math.min(1,94/Math.max(1,Math.hypot(dx,dy)));
        px=Math.clamp(anchorX+dx*ratio,19,maxX);
        py=Math.clamp(restY+dy*ratio,minY,maxY);
        separate();
    }
    void release(){
        if(!held)return;
        held=false;
        if(Math.hypot(px-anchorX,py-restY)<2){vx=-75;vy=32;}
    }
    // Resolve compressed links outward from the hand so the portraits cannot pass through each other.
    private void separate(){
        for(var c=this;c.above!=null;c=c.above){
            if(c.above.py<=c.py-spacing)break;
            c.above.py=c.py-spacing;c.above.vy=Math.min(0,c.above.vy);
        }
        for(var c=this;c.below!=null;c=c.below){
            if(c.below.py>=c.py+spacing)break;
            c.below.py=c.py+spacing;c.below.vy=Math.max(0,c.below.vy);
        }
    }
    static void advance(CharmMotion[] nodes,double seconds){
        double energy=0;
        for(var c:nodes)energy+=Math.abs(c.px-c.anchorX)+Math.abs(c.py-c.restY)+Math.abs(c.vx)+Math.abs(c.vy);
        if(energy==0)return;
        if(energy<.04){
            for(var c:nodes)if(!c.held){c.px=c.anchorX;c.py=c.restY;c.vx=c.vy=0;}
            return;
        }
        for(double left=Math.min(seconds,.1);left>0;left-=1.0/120){
            double dt=Math.min(left,1.0/120);
            for(var c:nodes){
                c.fx=-5.4*c.vx;
                c.fy=-8.5*c.vy;
            }
            // The ceiling is fixed. Every other link pulls on both endpoints.
            for(var c:nodes){
                var a=c.above;
                double dx=c.px-(a==null?c.anchorX:a.px);
                double dy=c.py-(a==null?c.anchorY:a.py);
                double length=Math.hypot(dx,dy);
                double rest=c.restY-(a==null?c.anchorY:a.restY);
                double tension=(length-rest)*420/length;
                double fx=dx*(115+Math.max(0,tension));
                double fy=dy*tension;
                c.fx-=fx;c.fy-=fy;
                if(a!=null){a.fx+=fx;a.fy+=fy;}
            }
            CharmMotion hand=nodes[0];
            for(var c:nodes){
                if(c.held){hand=c;continue;}
                c.vx+=c.fx*dt;c.vy+=c.fy*dt;
                c.px+=c.vx*dt;c.py+=c.vy*dt;
                if(c.px>c.maxX||c.px<19){c.px=Math.clamp(c.px,19,c.maxX);c.vx*=-.38;}
                if(c.py>c.maxY||c.py<c.minY){c.py=Math.clamp(c.py,c.minY,c.maxY);c.vy*=-.38;}
            }
            hand.separate();
            for(int i=1;i<nodes.length;i++)
                if(nodes[i].py<nodes[i-1].py+nodes[i].spacing)nodes[i-1].separate();
        }
    }
    float tilt(){
        double dx=px-(above==null?anchorX:above.px);
        double dy=py-(above==null?anchorY:above.py);
        return (float)(-.42*Math.atan2(dx,dy));
    }
}
