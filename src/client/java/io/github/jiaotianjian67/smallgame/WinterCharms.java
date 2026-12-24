package io.github.jiaotianjian67.smallgame;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Player profile portraits rendered directly from the vanilla skin cache. No packets or world entities. */
final class WinterCharms {
    private java.util.List<CharmSet.Entry> items=java.util.List.of();
    private CharmMotion[] charms=CharmMotion.chain(0);
    private CharmMotion active;
    private int edge;
    private long last;

    void layout(int edge,int top,int h,int width,int height){
        if(items!=CharmSet.items()){
            release();items=CharmSet.items();charms=CharmMotion.chain(items.size());
        }
        this.edge=edge;
        for(var c:charms)c.layout(edge,top,h,width,height);
        if(active!=null&&!active.held)active=null;

    }
    boolean press(double x,double y){
        if(x<=edge+2)return false;
        for(var c:charms)if(c.press(x,y)){active=c;return true;}
        return false;
    }
    boolean drag(double x,double y){
        if(active==null)return false;
        active.drag(x,y);return true;
    }
    boolean release(){
        if(active==null)return false;
        active.release();active=null;return true;
    }
    String draw(GuiGraphicsExtractor g,int mx,int my){
        if(charms.length==0)return null;
        long now=System.nanoTime();
        double dt=last==0?0:(now-last)*1.e-9;
        last=now;
        CharmMotion.advance(charms,dt);
        drawChain(g);
        String hint=null;
        for(var c:charms){

            if(c==active)continue;
            boolean hover=active==null&&mx>edge+2&&c.hit(mx,my);
            drawOne(g,c,hover);
            if(hover)hint=items.get(c.index).name()+" · 按住左键拖动";
        }
        if(active!=null)drawOne(g,active,true);
        return hint;
    }
    private void drawChain(GuiGraphicsExtractor g){
        int ax=(int)charms[0].anchorX,ay=(int)charms[0].anchorY;
        int gold=active!=null?0xffffed95:0xffd69b50;
        g.fill(edge,ay,ax+2,ay+3,0xff633122);
        g.fill(edge,ay,ax+2,ay+1,gold);
        boolean festive=PanelPrefs.Part.TOP.newYear();
        if(festive)Festival.knot(g,edge+1,ay-3);
        else if(PanelPrefs.Part.TOP.winter())WinterPanel.twig(g,edge+1,ay-3,-1);
        double x=ax,y=ay;
        var pose=g.pose();
        for(var c:charms){
            double dx=c.x()-x,dy=c.y()-y;
            int length=(int)Math.ceil(Math.hypot(dx,dy));
            pose.pushMatrix();
            try{
                pose.translate((float)x,(float)y);
                pose.rotate((float)-Math.atan2(dx,dy));
                g.fill(-1,0,1,length,festive?0xffb2223b:0xff633122);
                g.fill(-1,0,0,length,gold);
                int bead=length/2;
                if(festive)Festival.knot(g,-4,bead-4);
                else{
                    g.fill(-2,bead-2,2,bead+2,gold);
                    g.fill(-1,bead-1,1,bead+1,c.index==1?0xff26a984:0xffba3840);
                }
            }finally{pose.popMatrix();}
            x=c.x();y=c.y();
        }
        g.fill(ax-2,ay-1,ax+2,ay+3,gold);
        g.fill(ax-1,ay,ax+1,ay+2,0xfffff4ce);
    }
    private void drawOne(GuiGraphicsExtractor g,CharmMotion c,boolean hot){
        var pose=g.pose();
        pose.pushMatrix();
        try{
            pose.translate((float)c.x(),(float)c.y());
            pose.rotate(c.tilt());
            if(hot&&PanelPrefs.Part.TOP.newYear())Festival.lantern(g,10,-7);
            else if(hot&&PanelPrefs.Part.TOP.winter())WinterPanel.twig(g,10,-6,-1);
            sprite(g,items.get(c.index));
        }finally{pose.popMatrix();}
    }
    static void sprite(GuiGraphicsExtractor g,CharmSet.Entry e){
        if(PanelPrefs.Part.TOP.newYear()&&e.name().equals("小雪人")){Festival.mascot(g,e.body());return;}
        if(!e.player()){MobCharm.draw(g,e);return;}
        var skin=CharmSkins.lookup(e.name());
        if(skin==null){WinterPanel.badge(g,-6,-6,-1);return;}
        var t=skin.texture();
        if(!e.body()){portrait(g,t);return;}
        g.pose().pushMatrix();
        g.pose().scale(1.25f,1.25f);
        int arm=skin.slim()?3:4;
        part(g,t,-4,-4,8,10,20,20,8,12);
        part(g,t,-4,-4,8,10,20,36,8,12);
        part(g,t,-4-arm,-4,arm,10,44,20,arm,12);
        part(g,t,-4-arm,-4,arm,10,44,36,arm,12);
        part(g,t,4,-4,arm,10,36,52,arm,12);
        part(g,t,4,-4,arm,10,52,52,arm,12);
        part(g,t,-4,6,4,9,4,20,4,12);
        part(g,t,-4,6,4,9,4,36,4,12);
        part(g,t,0,6,4,9,20,52,4,12);
        part(g,t,0,6,4,9,4,52,4,12);
        part(g,t,-6,-16,12,12,8,8,8,8);
        part(g,t,-7,-17,14,14,40,8,8,8);
        g.pose().popMatrix();
    }
    private static void part(GuiGraphicsExtractor g,Identifier tex,int x,int y,int w,int h,int u,int v,int sw,int sh){
        g.blit(RenderPipelines.GUI_TEXTURED,tex,x,y,(float)u,(float)v,w,h,sw,sh,64,64);
    }
    private static void portrait(GuiGraphicsExtractor g,Identifier t){
        part(g,t,-10,-10,20,20,8,8,8,8);
        part(g,t,-11,-11,22,22,40,8,8,8);
    }
}
