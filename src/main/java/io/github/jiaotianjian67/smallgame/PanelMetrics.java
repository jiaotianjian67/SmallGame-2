package io.github.jiaotianjian67.smallgame;

/** Coordinates are logical GUI units. Round once, at the final physical pixel. */
final class PanelMetrics {
    // Convert GUI units to the same design canvas across Minecraft GUI scales.
    static float zoom(int width,int height,int gui){
        float fit=Math.min(width/600f,height/338f);
        float min=1f/gui;
        return Math.min(Math.min(width/320f,height/252f),Math.max(min,fit));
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
