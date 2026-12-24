package io.github.jiaotianjian67.smallgame;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Integer pixel art, no entity, atlas upload or tick/network traffic. */
final class Festival {
    static final int GOLD=0xffffce78;
    private static final net.minecraft.resources.Identifier ATLAS=net.minecraft.resources.Identifier.parse("smallgame:textures/gui/celebration.png");
    private static void art(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int sw,int sh,int color){
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,ATLAS,x,y,(float)u,(float)v,w,h,sw,sh,512,512,color);
    }
    static void lantern(GuiGraphicsExtractor g,int x,int y){art(g,x,y,0,288,13,17,13,17,-1);}
    static void knot(GuiGraphicsExtractor g,int x,int y){art(g,x,y,16,288,9,9,9,9,-1);}
    static void mascot(GuiGraphicsExtractor g,boolean body){
        if(body)art(g,-12,-15,65,288,25,30,17,20,-1);
        else art(g,-11,-9,65,288,23,18,17,12,-1);
    }
    private static final int[] STAR={32,32,112,112,2047,1022,508,248,476,396,260};
    static void star(GuiGraphicsExtractor g,int x,int y,boolean pinned,boolean hover){
        if(PanelPrefs.Part.CARDS.winter()){
            art(g,x,y,pinned?32:48,288,11,11,13,13,hover||pinned?-1:0xcaffffff);
            return;
        }
        boolean holiday=PanelPrefs.Part.CARDS.newYear();
        int rim=holiday?0xffffbd50:hover?0xffffffff:0xffa2b3c5;
        int core=pinned?(holiday?0xffef4434:0xffffd756):hover?0x80fff1ae:0x44142739;
        for(int j=0;j<11;j++){
            int row=STAR[j];
            for(int i=0;i<11;i++)if((row&(1<<i))!=0){
                boolean edge=j==0||j==10||((row>>i&3)!=3)||i==0||(row&1<<(i-1))==0||
                    ((STAR[j-1]&STAR[j+1])&(1<<i))==0;
                g.fill(x+i,y+j,x+i+1,y+j+1,edge?rim:core);
            }
        }
        if(holiday){
            g.fill(x+4,y+5,x+7,y+6,0xffffe79a);
            g.fill(x+5,y+4,x+6,y+7,0xffffe79a);
        }
    }
    static void skyline(GuiGraphicsExtractor g,int x,int y,int w,int h,int alpha){
        if(w>=64&&h>=55)art(g,x+1,y+1,0,0,w-2,h-2,486,286,(((alpha>>>24)*46/255)<<24)|0xffffff);
    }
    static void sparks(GuiGraphicsExtractor g,int x,int y,int w,int h,double age){
        if(PanelPrefs.reduce||w<48||h<48)return;
        int beat=(int)(age/1.8);
        double t=age/1.8-beat;
        int cx=x+16+(beat*113+47)%(w-32),cy=y+16+(beat*43+9)%Math.max(1,h/3);
        int r=(int)(14*t*(2-t)),alpha=(int)(135*(1-t));
        for(int i=0;i<8;i++){
            int a=cx+DX[i]*r/10,b=cy+DY[i]*r/10;
            g.fill(a,b,a+2,b+2,(alpha<<24)|((i&1)==0?0xffcf71:0xff6761));
        }
        for(int i=0;i<12;i++){
            int a=x+3+(47*i)%(w-6),b=y+2+(int)((age*(7+i%5)+23*i)%(h-5));
            g.fill(a,b,a+1,b+2,(i&1)==0?0x78ffcb70:0x72f66c62);
        }
    }
    private static final int[] DX={0,7,10,7,0,-7,-10,-7},DY={-10,-7,0,7,10,7,0,-7};
}
