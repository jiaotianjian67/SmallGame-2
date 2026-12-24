package io.github.jiaotianjian67.smallgame;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** One original pixel-art atlas. Coordinates stay in scaled GUI units, outside hit targets. */
final class WinterPanel {
    private static final Identifier YULE=Identifier.parse("smallgame:textures/gui/yule.png");
    enum Style {
        BUTTON(0x213648), HOVER(0x2c5056), PRIMARY(0x20443f), DANGER(0x472e39),
        HEADER(0x173437), ROW(0x192c3b), INFO(0x142735), ICE(0x243e4a),
        RANK(0x122431), DISABLED(0x232d38), SELECTED(0x233e3d), TOOLTIP(0x102432);
        final int rgb;
        Style(int rgb){this.rgb=rgb;}
    }
    private static void image(GuiGraphicsExtractor g,int x,int y,int w,int h,int u,int v,int sw,int sh,int tint){
        if(w>0&&h>0)g.blit(RenderPipelines.GUI_TEXTURED,YULE,x,y,(float)u,(float)v,w,h,sw,sh,512,512,tint);
    }
    static void backgroundTint(GuiGraphicsExtractor g,int x,int y,int w,int h,int tint){
        backgroundTint(g,x,y,w,h,tint,PanelPrefs.Part.BACK);
    }
    static void backgroundTint(GuiGraphicsExtractor g,int x,int y,int w,int h,int tint,PanelPrefs.Part part){
        if(!part.winter())return;
        image(g,x,y,w,h,0,0,486,286,(((tint>>>24)*46/255)<<24)|0xffffff);
    }
    static void background(GuiGraphicsExtractor g,int x,int y,int w,int h){
        background(g,x,y,w,h,PanelPrefs.Part.BACK);
    }
    static void background(GuiGraphicsExtractor g,int x,int y,int w,int h,PanelPrefs.Part part){
        var region=part==PanelPrefs.Part.PREVIEW?UiLayout.Part.PREVIEW:UiLayout.Part.PANEL;
        int alpha=UiLayout.tint(region,-1);
        if(part.newYear()){ClientMod.card(g,x,y,w,h,UiLayout.tint(region,0xff101932));Festival.skyline(g,x,y,w,h,alpha);return;}
        ClientMod.card(g,x,y,w,h,UiLayout.tint(region,part.winter()?0xff0e1e2a:0xff101b2a));
        backgroundTint(g,x+1,y+1,w-2,h-2,alpha,part);
    }
    static void strip(GuiGraphicsExtractor g,int x,int y,int w,int h,Style style){
        strip(g,x,y,w,h,style,-1);
    }
    static void strip(GuiGraphicsExtractor g,int x,int y,int w,int h,Style style,int tint){
        strip(g,x,y,w,h,style,tint,PanelPrefs.Part.BUTTON);
    }
    static void strip(GuiGraphicsExtractor g,int x,int y,int w,int h,Style style,int tint,PanelPrefs.Part part){
        if(w<=0||h<=0)return;
        int alpha=switch(part){
            case FILTER->UiLayout.tint(UiLayout.Part.FILTER,tint);
            case CARDS->UiLayout.tint(UiLayout.Part.GRID,tint);
            case HOME->UiLayout.tint(UiLayout.Part.HOME,tint);
            case DECISION->UiLayout.tint(UiLayout.Part.DECISION,tint);
            case TOP->UiLayout.tint(UiLayout.Part.PANEL,tint);
            default->tint;
        }&0xff000000;
        if(part.newYear()){
            int rgb=switch(style){
                case HOVER->0x824051;case PRIMARY,SELECTED->0x922f42;case HEADER->0x592038;
                case DANGER->0x742235;case BUTTON->0x343355;case ROW,ICE->0x222e50;
                case DISABLED->0x32364a;default->0x17223b;
            };
            ClientMod.card(g,x,y,w,h,alpha|rgb);
            if(w>9&&h>=8&&style!=Style.ROW&&style!=Style.DISABLED)
                g.fill(x+3,y,x+w-3,y+1,alpha|(style==Style.HOVER?0xffdb84:0xbb7657));
            if(style==Style.HOVER&&!PanelPrefs.reduce&&w>18){
                int dx=(int)((System.nanoTime()/12_000_000L)%(w-14));
                g.fill(x+3+dx,y,x+11+dx,y+1,alpha|0xffefba);
            }
            return;
        }
        if(!part.winter()){
            int rgb=switch(style){
                case BUTTON->0x1c344b;case HOVER->0x30556a;case PRIMARY->0x226456;
                case DANGER->0x543040;case HEADER->0x1b3449;case ROW->0x1a3044;
                case ICE->0x30485d;case DISABLED->0x394350;case SELECTED->0x23464b;
                case INFO,RANK->0x112032;case TOOLTIP->0x0e1b29;
            };
            if((style==Style.BUTTON||style==Style.PRIMARY||style==Style.DANGER)&&w>=8&&h>=8){
                int edge=style==Style.PRIMARY?0x378e7d:style==Style.DANGER?0x794654:0x304c63;
                ClientMod.card(g,x,y,w,h,alpha|edge);
                ClientMod.card(g,x+1,y+1,w-2,h-2,alpha|rgb);
            }else ClientMod.card(g,x,y,w,h,alpha|rgb);
            return;
        }
        ClientMod.card(g,x,y,w,h,alpha|style.rgb);
        if(w>=12&&h>=12&&(style==Style.BUTTON||style==Style.PRIMARY||style==Style.DANGER||style==Style.HOVER)){
            int edge=switch(style){
                case HOVER->0x82b5ad;
                case PRIMARY->0x497769;
                case DANGER->0x805561;
                default->0x354d5e;
            };
            int inset=Math.min(w,h)>=32?3:1;
            g.fill(x+inset,y,x+w-inset,y+1,alpha|edge);
        }
    }
    static void scroll(GuiGraphicsExtractor g,int x,int y,int height,boolean hot){
        int tint=PanelPrefs.Part.SCROLL.newYear()?(hot?0xffffd575:0xffce544c):PanelPrefs.Part.SCROLL.winter()?(hot?0xff8fcac0:0xff557c83):(hot?0xffa4ceff:0xff647a94);
        g.fill(x+3,y,x+4,y+height,tint);
        g.fill(x+2,y+1,x+3,y+height-1,tint);
        g.fill(x+4,y+1,x+5,y+height-1,tint);
        g.fill(x+1,y+2,x+2,y+height-2,tint);
        g.fill(x+5,y+2,x+6,y+height-2,tint);
    }
    static void ribbon(GuiGraphicsExtractor g,int x,int y,int width,int height,int filled){
        if(PanelPrefs.Part.TIMER.newYear()){
            int n=Math.clamp(filled,0,width);
            ClientMod.card(g,x,y,width,height,0xff52213b);
            if(n>0){
                ClientMod.card(g,x,y,n,height,0xffed5044);
                g.fill(x,y,x+n,y+1,0xffffbe53);
                g.fill(x+n-1,y,x+n,y+height,0xffffec99);
            }
            return;
        }
        if(!PanelPrefs.Part.TIMER.winter()){
            ClientMod.card(g,x,y,width,height,0xff304c63);
            int length=Math.clamp(filled,0,width);
            if(length>0)ClientMod.card(g,x,y,length,height,0xff9de5ce);
            return;
        }
        image(g,x,y,width,height,0,458,182,5,-1);
        int amount=Math.clamp(filled,0,width);
        if(amount>0)image(g,x,y,amount,height,0,450,Math.max(1,182*amount/width),5,-1);
    }
    private static final Identifier ATLAS=Identifier.parse("smallgame:textures/gui/frost.png");
    private static void tile(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int tint){
        g.blit(RenderPipelines.GUI_TEXTURED,ATLAS,x,y,(float)u,(float)v,w,h,128,64,tint);
    }
    static void ornaments(GuiGraphicsExtractor g,int x,int y,int w,boolean gift,boolean clock){
        if(PanelPrefs.Part.TOP.newYear()){
            if(gift)Festival.lantern(g,x+7,y+3);
            Festival.lantern(g,x+w-(clock?60:17),y+3);return;
        }
        if(gift)tile(g,x+5,y+4,20,32,16,14,-1);
        twig(g,x+w-(clock?64:20),y+7,-1);
    }
    static void snowman(GuiGraphicsExtractor g){
        g.blit(RenderPipelines.GUI_TEXTURED,ATLAS,-13,-14,0f,32f,26,28,16,17,128,64);
    }
    static void twig(GuiGraphicsExtractor g,int x,int y,int tint){
        tile(g,x,y,105,5,14,7,tint);
    }
    static void badge(GuiGraphicsExtractor g,int x,int y,int tint){
        tile(g,x,y,88,4,13,13,tint);
    }
    static void frost(GuiGraphicsExtractor g,int x,int y,int w,int tint){
        if(PanelPrefs.Part.SNOW.newYear()){
            int a=tint&0xff000000;
            g.fill(x,y,x+w,y+1,a|0xffbc55);
            for(int i=5;i<w-3;i+=24){
                g.fill(x+i,y-1,x+i+3,y+2,a|0xb52c42);
                g.fill(x+i+1,y-2,x+i+2,y+3,a|0xffdc82);
            }
            return;
        }
        if(!PanelPrefs.Part.SNOW.winter())return;
        for(int i=0;i<w;i+=64)tile(g,x+i,y-4,0,19,Math.min(64,w-i),8,tint);
    }
    static void trim(GuiGraphicsExtractor g,int x,int y,int w,int h,double age){
        if(PanelPrefs.Part.SNOW.newYear())Festival.sparks(g,x,y,w,h,age);
        if(PanelPrefs.Part.FOOT.newYear())for(int k=0;k<2;k++){
            int side=k==0?x+6:x+w-17;
            g.fill(side,y+h-8,side+11,y+h-7,Festival.GOLD);
            g.fill(side+4,y+h-12,side+7,y+h-4,0xffe95d50);
        }
        if(PanelPrefs.Part.SNOW.winter())for(int i=0;i<w;i+=64)tile(g,x+i,y-6,0,0,Math.min(64,w-i),13,0xffffffff);
        // The 16 px footer is separate from all action rows. Both trees stay inside its bounds.
        if(PanelPrefs.Part.FOOT.winter()){
        image(g,x+4,y+h-17,11,14,208,452,40,56,0xa6ffffff);
        image(g,x+w-15,y+h-17,11,14,208,452,40,56,0xa6ffffff);
        }
        snow(g,x,y,w,h,age,false);
    }
    static void snow(GuiGraphicsExtractor g,int x,int y,int w,int h,double age,boolean side){
        if(side&&PanelPrefs.Part.SNOW.newYear()&&!PanelPrefs.reduce){
            for(int i=0;i<10;i++){
                int px=i%2==0?x-3-i%5:x+w+1+i%4;
                int py=y+(int)((age*(6+i%4)+i*19)%Math.max(h,1));
                g.fill(px,py,px+1,py+2,i%3==0?0xb7ed3953:0xaaffc467);
            }
        }
        if(!PanelPrefs.Part.SNOW.winter())return;
        int count=side?12:2*PanelFlow.snowCount(age);
        for(int i=0;i<count;i++){
            int margin=side?(i%2==0?12:4):i%2==0?Math.clamp(x-3,3,42):42;
            int drift=2+(i*17+5)%(margin-1);
            int px=i%2==0?x-drift:x+w+drift-1;
            int py=y+(int)((i*37+age*(12+i%7))%h);
            int alpha=76+(i*23)%70;
            g.fill(px,py,px+1,py+1,(alpha<<24)|0xffffff);
            if(!side&&i%4==1){
                g.fill(px-1,py,px+2,py+1,0x86ffffff);
                g.fill(px,py-1,px+1,py+2,0x86ffffff);
            }
        }
    }
}
