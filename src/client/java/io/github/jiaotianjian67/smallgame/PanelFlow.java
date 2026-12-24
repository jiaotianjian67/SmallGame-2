package io.github.jiaotianjian67.smallgame;

/** One frame for every page. Leave room for the charm chain at the right edge. */
record PanelFlow(int x,int y,int w,int h) {
    static final int PREVIEW=92, COLUMNS=3;
    static PanelFlow fit(int width,int height){
        int w=Math.min(486,width-60),h=Math.min(286,height-12);
        return new PanelFlow(Math.min((width-w)/2,width-w-52),(height-h)/2,w,h);
    }
    static int roomColumns(int actions){return Math.clamp(actions,1,4);}
    static int snowCount(double age){return age<4?18:12;}
}
