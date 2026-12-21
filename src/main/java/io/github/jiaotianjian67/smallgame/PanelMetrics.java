package io.github.jiaotianjian67.smallgame;

/** Coordinates are logical GUI units. Round once, at the final physical pixel. */
final class PanelMetrics {
    // The window already reports scaled GUI units. Shrink only if the menu cannot fit.
    static float zoom(int width,int height){
        return Math.min(1f,Math.min(width/320f,height/252f));
    }
    record Rail(int y,int step,int ranking,float fit){}
    static int slots(int available,int fields,boolean actions){
        return Math.max(2,(available-fields*14-(actions?14:0)-6)/15);
    }
    static Rail rail(int height,int top,int bottom,int fields,boolean actions,int ranks){
        int available=bottom-top;
        int hint=actions?14:0;
        int gap=ranks>0&&(fields>0||actions)?6:0;
        int step=Math.clamp((available-hint-ranks*15-gap)/Math.max(1,fields),14,21);
        int before=fields*step+hint+gap;
        int total=before+ranks*15;
        float fit=Math.min(1f,available/(float)Math.max(1,total));
        int y=Math.clamp((height-total)/2,top,Math.max(top,bottom-total));
        int down=ranks==0?0:Math.clamp(bottom-y-total,0,8);
        return new Rail(y,step,y+before+down,fit);
    }
    static float snap(float value,int scale){
        return Math.round(value*scale)/(float)scale;
    }
    static float center(float origin,float extent,float content,int scale){
        return snap(origin+(extent-content)/2f,scale);
    }
    static float smooth(float t){
        t=Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }
    static int rankWidth(int rowWidth){return Math.round(rowWidth*.8f);}
    static float nameScale(float normal,int textWidth,int available){
        return textWidth<=0?normal:Math.min(normal,Math.max(0,available)/(float)textWidth);
    }
    static int sidebarWidth(int screenWidth){return Math.min(99,screenWidth/2-6);}
    static boolean wrapValue(int labelWidth,int valueWidth,int width){
        return labelWidth+valueWidth+18>width;
    }
    static int progress(int width,long remaining,long span,float opening){
        return Math.round(width*Math.clamp(remaining/(float)Math.max(1,span),0f,1f)*opening);
    }
    private PanelMetrics(){}
}
