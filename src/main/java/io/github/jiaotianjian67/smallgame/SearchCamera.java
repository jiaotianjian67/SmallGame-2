package io.github.jiaotianjian67.smallgame;

/** One seat. The activating Shift must be released before counting another press. */
final class SearchCamera {
    boolean flying=true,armed;
    private int held;
    SearchCamera(boolean down){armed=!down;}
    boolean update(boolean down){
        if(!down){armed=true;held=0;return false;}
        if(!armed)return false;
        flying=false;
        return ++held>=100;
    }
    static boolean inside(double x,double y,double z,int edge){
        return Math.abs(x)<=edge+.49&&Math.abs(z)<=edge+.49&&y>=1&&y<=12;
    }
}
