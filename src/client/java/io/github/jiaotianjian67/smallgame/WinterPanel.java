package io.github.jiaotianjian67.smallgame;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Decorative only. Coordinates are logical GUI pixels, outside control hit boxes. */
final class WinterPanel {
    private static final int SNOW=0xfff6fcff,ICE=0xffabd7ea,GOLD=0xffffcf6a,
        COAL=0xff182135,RED=0xffcc3645,RIBBON=0xfff6675e;

    static void ornaments(GuiGraphicsExtractor g,int x,int y,int w,boolean gift,boolean clock){
        if(gift){
            int l=x+7,t=y+8;
            g.fill(l,t,l+12,t+10,RED);
            g.fill(l-1,t,l+13,t+3,RIBBON);
            g.fill(l+5,t-1,l+7,t+10,GOLD);
            g.fill(l+2,t-4,l+5,t-1,GOLD);
            g.fill(l+7,t-4,l+10,t-1,GOLD);
            g.fill(l+4,t-2,l+8,t,GOLD);
        }
        int l=x+w-(clock?66:21),t=y+1;
        // Top hat, scarf and two stepped snowballs. Leave the timer strip clear.
        g.fill(l+4,t,l+12,t+4,COAL);
        g.fill(l+4,t+2,l+12,t+4,RED);
        g.fill(l+2,t+4,l+14,t+5,COAL);
        g.fill(l+3,t+5,l+13,t+10,ICE);
        g.fill(l+4,t+5,l+13,t+9,SNOW);
        g.fill(l+5,t+6,l+6,t+7,COAL);
        g.fill(l+10,t+6,l+11,t+7,COAL);
        g.fill(l+6,t+7,l+9,t+8,0xffff8629);
        g.fill(l+2,t+12,l+14,t+17,ICE);
        g.fill(l+4,t+17,l+12,t+18,ICE);
        g.fill(l+4,t+12,l+14,t+16,SNOW);
        g.fill(l+7,t+13,l+8,t+14,COAL);
        g.fill(l+7,t+15,l+8,t+16,COAL);
        g.fill(l+2,t+10,l+14,t+12,RED);
        g.fill(l+11,t+11,l+13,t+15,RIBBON);
    }

    static void trim(GuiGraphicsExtractor g,int x,int y,int w,int h,double age){
        g.fill(x-1,y-2,x+w+1,y+1,ICE);
        g.fill(x,y-2,x+w,y,SNOW);
        for(int i=0;i<5;i++){
            int l=x+3+i*(w-6)/5,r=l+(i%2==0?26:16);
            g.fill(l,y-3,r,y+1,SNOW);
            g.fill(l+5,y-4,r-4,y-3,SNOW);
            g.fill(l+3,y+1,l+6,y+3,ICE);
            g.fill(r-5,y+1,r-3,y+2,ICE);
        }
        if(age>=4)return;
        // Fade once per screen opening, independent of network updates and frame rate.
        for(int i=0;i<24;i++){
            double elapsed=age-(i%6)*.19;
            if(elapsed<=0)continue;
            int alpha=(int)(210*Math.min(1,Math.min(elapsed*4,4-age)));
            int drift=3+(i*11%Math.clamp(x-4,1,42));
            int px=(i%2==0?x-drift:x+w+drift-1)+(int)(1.9*Math.sin(i+elapsed*2));
            int py=y+(int)((i*37+elapsed*(12+i%7))%h);
            int color=(alpha<<24)|0xd5f4ff;
            g.fill(px,py,px+1,py+1,color);
            if(i%3==0){
                g.fill(px-1,py,px+2,py+1,color);
                g.fill(px,py-1,px+1,py+2,color);
            }
        }
    }
}
