package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import io.github.jiaotianjian67.smallgame.Api.Field;
import io.github.jiaotianjian67.smallgame.Api.View;

public final class ClientMod implements ClientModInitializer {
    private static final String VERSION=FabricLoader.getInstance().getModContainer("smallgame")
        .map(m->m.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    private static final int TEXT=0xffedf6ff, MUTED=0xffa2b7ce, MINT=0xff65ebc0, GOLD=0xffffd079;
    private static final Map<String,ItemStack> icons=new LinkedHashMap<>();
    private static Frames.State base;
    private static long opened,timerOpened,exitingAt;
    private static View exitingCard;
    private static long received, timerSpan, waiting, changed;
    private static int serial, attempts, delay, pendingTicks;
    private static boolean ready,visible,deferred;
    private static KeyMapping actions;
    private static boolean pinDown;
    private static boolean inventoryLocked;

    public static boolean blockInventory(Screen screen) {
        if(!inventoryLocked)return false;
        if(screen instanceof CreativeModeInventoryScreen){
            // The creative screen installs its menu during construction, before setScreen.
            var player=Minecraft.getInstance().player;
            if(player!=null)player.containerMenu=player.inventoryMenu;
            return true;
        }
        return false;
    }

    @Override public void onInitializeClient() {
        var group=KeyMapping.Category.register(Identifier.parse("smallgame:game"));
        var pin=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.smallgame.pin",org.lwjgl.glfw.GLFW.GLFW_KEY_CAPS_LOCK,group));
        ClientPlayNetworking.registerGlobalReceiver(Wire.Pin.TYPE,(msg,ctx)->{});
        actions=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.smallgame.actions",71,
            group));
        ClientPlayNetworking.registerGlobalReceiver(Wire.Down.TYPE,(data,ctx)->receive(ctx.client(),data.data()));
        ClientPlayNetworking.registerGlobalReceiver(InventoryLock.State.TYPE,(state,ctx)->{
            inventoryLocked=state.locked();
            if(blockInventory(ctx.client().screen))ctx.client().setScreen(null);
        });
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            reset(mc);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->reset(mc));
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(mc.getConnection()==null) return;
            if(deferred && visible && mc.screen==null && !hud()) {
                deferred=false;
                mc.setScreen(new Panel());
            }
            boolean channel=ClientPlayNetworking.canSend(Wire.Up.TYPE);
            if(!ready&&++pendingTicks==100)
                org.slf4j.LoggerFactory.getLogger("smallgame").info("SmallGame handshake pending: upstream={} offers={}",channel,attempts);
            if(!channel){
                if(ready){ready=false;pendingTicks=0;clear(mc);}
                attempts=delay=0;
            }else if(!ready){
                if(delay==0){
                    send(Frames.OFFER);
                    delay=Frames.retryDelay(++attempts);
                }
                delay--;
            }
            if(waiting>0 && System.nanoTime()-waiting>3_000_000_000L) {
                waiting=0;
                send(Frames.RESET);
            }
            if(visible&&mc.screen instanceof Panel panel)panel.loadWindow();
            boolean pinEdge=pin.consumeClick();
            while(pin.consumeClick()){} // discard repeats within this tick
            if(pinEdge&&!pinDown&&ready&&mc.screen==null&&ClientPlayNetworking.canSend(Wire.Pin.TYPE))
                ClientPlayNetworking.send(new Wire.Pin());
            pinDown=pin.isDown();
            while(actions.consumeClick()) {
                if(ready&&mc.screen==null)mc.getConnection().sendCommand("sg");
            }
        });
        HudElementRegistry.addLast(Identifier.parse("smallgame:overlay"),(g,partial)->{
            if(hud() && !(Minecraft.getInstance().screen instanceof Panel)) drawHud(g);
        });
    }

    private static void reset(Minecraft mc) {
        inventoryLocked=false;
        ready=false; serial=attempts=delay=pendingTicks=0;
        clear(mc);
    }
    private static void clear(Minecraft mc) {
        visible=false; deferred=false; waiting=0; base=null;exitingCard=null; icons.clear();
        if(mc.screen instanceof Panel) mc.setScreen(null);
    }
    private static void send(byte[] bytes) {
        if(ClientPlayNetworking.canSend(Wire.Up.TYPE)) ClientPlayNetworking.send(new Wire.Up(bytes));
    }
    private static void request(int kind,String action) {
        if(base==null) return;
        try {
            send(Frames.request(kind,++serial,view().key(),action));
        } catch(IOException ex) {send(Frames.RESET);}
    }
    private static void receive(Minecraft mc,byte[] bytes) {
        if(Arrays.equals(bytes,Frames.ACCEPT)) {
            if(!ready)org.slf4j.LoggerFactory.getLogger("smallgame").info("SmallGame handshake accepted");
            ready=true;return;
        }
        if(!ready) return;
        if(Arrays.equals(bytes,Frames.ERASE)) {clear(mc);return;}
        try {
            var next=Frames.decode(base,bytes);
            var v=next.view();
            boolean wasHud=hud();
            boolean actionAnswered=waiting!=0;
            boolean navigation=base==null||!view().page().equals(v.page())||!view().title().equals(v.title());
            boolean pageChange=navigation||!view().key().equals(v.key());
            boolean rebuild=pageChange || (v.page().equals("occupied")&&!view().fields().equals(v.fields())) || !view().buttons().equals(v.buttons()) || view().fields().size()!=v.fields().size();
            received=System.nanoTime();
            if(navigation||!visible)opened=received;
            if(wasHud&&!v.page().equals("hud")&&readyView(view())){
                exitingCard=view();exitingAt=received;
            }else if(v.page().equals("hud"))exitingCard=null;
            boolean timerChange=base==null||view().deadline()!=v.deadline();
            if(timerChange)timerSpan=Math.max(1,v.deadline()-v.now());
            if(timerChange||navigation)timerOpened=received;
            if(pageChange||timerChange)changed=received;
            if(pageChange || !visible) {
                icons.clear();
                org.slf4j.LoggerFactory.getLogger("smallgame").info("SmallGame view page={} fields={} actions={} seq={}",
                    v.page().replaceAll("[^a-z]",""),v.fields().size(),v.buttons().size(),next.seq());
            }
            base=next; visible=true; waiting=0;
            deferred=false;
            if(hud()) {
                if((!wasHud || actionAnswered) && mc.screen instanceof Panel) mc.setScreen(null);
                else if(rebuild && mc.screen instanceof Panel p) p.update(navigation);
            } else if(mc.screen instanceof Panel p) {
                if(rebuild) p.update(navigation);
            } else if(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen){
                request(Frames.CLOSED,"");visible=false;waiting=0;
            } else if(mc.screen instanceof LevelLoadingScreen) deferred=true;
            else mc.setScreen(new Panel());
        } catch(IOException ex) {
            clear(mc);send(Frames.RESET);
        }
    }

    private static View view(){return base.view();}
    private static boolean hud(){return visible && base!=null && "hud".equals(view().page());}
    private static long now(){return view().now()+Math.max(0,(System.nanoTime()-received)/50_000_000L);}
    private static String value(Field f) {
        if(f.id().equals("mode"))return f.value().split("\n",2)[0];
        long grant=GrantClock.end(f);
        if(grant>0)return GrantClock.remaining(grant,now());
        if(view().started()>0 && f.id().equals("time")) {
            long s=Math.max(0,now()-view().started())/20;
            return "%02d:%02d".formatted(s/60,s%60);
        }
        return f.value();
    }
    private static void icon(GuiGraphicsExtractor g,String id,int x,int y) {
        if(id==null || id.isBlank()) return;
        if(icons.size()>=256) icons.clear();
        ItemStack stack=icons.computeIfAbsent(id,key->{
            Identifier identifier=Identifier.tryParse(key);
            if(identifier==null || !identifier.getNamespace().equals("minecraft")) return ItemStack.EMPTY;
            var item=BuiltInRegistries.ITEM.getValue(identifier);
            return item==null?ItemStack.EMPTY:new ItemStack(item);
        });
        if(!stack.isEmpty()) g.item(stack,x,y);
    }
    private static int guiScale(){return Minecraft.getInstance().getWindow().getGuiScale();}
    private static float zoom(){
        var window=Minecraft.getInstance().getWindow();
        return PanelMetrics.zoom(window.getGuiScaledWidth(),window.getGuiScaledHeight());
    }
    private static int canvasWidth(){return Math.round(Minecraft.getInstance().getWindow().getGuiScaledWidth()/zoom());}
    private static int canvasHeight(){return Math.round(Minecraft.getInstance().getWindow().getGuiScaledHeight()/zoom());}
    private static int pixels(String s){return Minecraft.getInstance().font.width(s);}
    private static int units(int pixels){return Math.max(1,pixels);}
    private static void small(GuiGraphicsExtractor g,String s,int x,int y,int color){
        small(g,Component.literal(s).getVisualOrderText(),x,y,color);
    }
    private static void small(GuiGraphicsExtractor g,net.minecraft.util.FormattedCharSequence line,int x,int y,int color){
        textAt(g,line,x,y+1,color);
    }
    private static void textAt(GuiGraphicsExtractor g,net.minecraft.util.FormattedCharSequence line,float x,float y,int color){
        textAt(g,line,x,y,color,1f);
    }
    private static void textAt(GuiGraphicsExtractor g,net.minecraft.util.FormattedCharSequence line,float x,float y,int color,float size){
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(size,size);
        g.text(Minecraft.getInstance().font,line,0,0,color,false);
        pose.popMatrix();
    }
    private static void centered(GuiGraphicsExtractor g,String text,int x,int y,int w,int h,int color){
        var font=Minecraft.getInstance().font;
        int room=units(w-4);
        String fit=font.width(text)<=room?text:font.plainSubstrByWidth(text,Math.max(0,room-font.width("…")))+"…";
        float left=PanelMetrics.center(x,w,font.width(fit),guiScale());
        float top=PanelMetrics.center(y,h,font.lineHeight-1,guiScale());
        textAt(g,Component.literal(fit).getVisualOrderText(),left,top,color);
    }
    private static float ease(long start,int millis){
        return PanelMetrics.smooth((System.nanoTime()-start)/(millis*1_000_000f));
    }
    private static int blend(int a,int b,float t){
        int result=0;
        for(int i=0;i<=24;i+=8)
            result|=Math.round(((a>>>i)&255)*(1-t)+((b>>>i)&255)*t)<<i;
        return result;
    }
    // Solid, pixel-aligned edges. Clip only a single physical pixel at each corner.
    private static void card(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        // Steps are whole GUI pixels so they scale with the item sprites.
        int size=Math.min(w,h);
        if(size<4){g.fill(x,y,x+w,y+h,color);return;}
        int cut=size>=16?3:size>=8?2:1;
        g.fill(x+cut,y,x+w-cut,y+1,color);
        g.fill(x+cut,y+h-1,x+w-cut,y+h,color);
        if(cut>1){
            g.fill(x+1,y+1,x+w-1,y+cut,color);
            g.fill(x+1,y+h-cut,x+w-1,y+h-1,color);
        }
        g.fill(x,y+cut,x+w,y+h-cut,color);
    }
    private static void label(GuiGraphicsExtractor g,String text,int x,int y,int width,int color) {
        var font=Minecraft.getInstance().font;
        String fit=pixels(text)>width?font.plainSubstrByWidth(text,units(Math.max(1,width-7)))+"…":text;
        small(g,fit,x,y,color);
    }
    private static void header(GuiGraphicsExtractor g,int x,int y,int w,boolean winter) {
        var v=view();
        int edge=blend(GOLD,MINT,ease(changed,650));
        card(g,x,y,w,22,winter?0xff123c38:0xee102236);
        int inset=v.buttons().stream().anyMatch(b->b.action().equals("back"))?64:0;
        String heading=switch(v.page()){
            case "room","detail"->roomTitle(v.title(),false);
            default->v.title();
        };
        int padding=Math.max(inset+6,v.deadline()>0?48:6);
        if(winter){
            padding=Math.max(padding,v.deadline()>0?70:27);
            WinterPanel.ornaments(g,x,y,w,inset==0,v.deadline()>0);
        }
        int space=w-2*padding;
        centered(g,heading,x+(w-space)/2,y,space,20,TEXT);
        if(v.deadline()>0) {
            long left=Math.max(0,v.deadline()-now());
            label(g,((left+19)/20)+" 秒",x+w-45,y+6,42,left<=60?GOLD:MINT);
            timerLine(g,x+2,y+20,w-4,2,left,edge);
        }
    }
    private static void timerLine(GuiGraphicsExtractor g,int x,int y,int width,int height,long left,int color){
        float opening=ease(timerOpened,260);
        int length=PanelMetrics.progress(width,left,timerSpan,opening);
        int track=Math.round(width*opening);
        if(track>0)g.fill(x,y,x+track,y+height,0xff263f52);
        if(length>0)g.fill(x,y,x+length,y+height,color);
    }
    private static boolean readyView(View v){
        return !v.fields().isEmpty()&&Set.of("sg_ready","sg_hall").contains(v.fields().getFirst().id());
    }
    private static int fade(int color,float alpha){
        return (color&0xffffff)|(Math.round((color>>>24)*alpha)<<24);
    }
    private static String roomTitle(String title,boolean footer){
        int split=title.lastIndexOf(" · ");
        if(split<0)return footer?"":title;
        return footer?title.substring(split+3):title.substring(0,split);
    }
    private static void readyCard(GuiGraphicsExtractor g,View snapshot,float exit){
        var fields=snapshot.fields();
        float opacity=1-exit;
        if(opacity<.03f)return;
        var font=Minecraft.getInstance().font;
        int width=PanelMetrics.sidebarWidth(canvasWidth());
        int height=26;
        for(var f:fields){
            if(f.id().equals("sg_hall"))continue;
            boolean below=PanelMetrics.wrapValue(pixels(f.label()),pixels(f.value()),width);
            height+=13+(below?11*font.split(Component.literal(f.value()),units(width-14)).size():0);
        }
        int x=canvasWidth()-width-5+Math.round((width+6)*exit);
        int y=Math.max(20,(canvasHeight()-height)/2);
        g.pose().pushMatrix();
        try{
            fitRight(g,x+width,y,Math.min(1f,(canvasHeight()-y-24)/(float)height));
            readyFields(g,snapshot,opacity,x,y,width,height);
        }finally{g.pose().popMatrix();}
    }
    private static void readyFields(GuiGraphicsExtractor g,View snapshot,float opacity,int x,int y,int width,int height){
        var fields=snapshot.fields();
        var font=Minecraft.getInstance().font;
        card(g,x,y,width,height,fade(0xf6101d2c,opacity));
        card(g,x+2,y+2,width-4,18,fade(0xff1b3449,opacity));
        g.fill(x+4,y+6,x+6,y+16,fade(MINT,opacity));
        String heading=fields.getFirst().id().equals("sg_hall")?snapshot.title()+" · 大厅":snapshot.title();
        label(g,heading,x+11,y+7,width-17,fade(TEXT,opacity));
        int top=y+24;
        for(var f:fields){
            if(f.id().equals("sg_hall"))continue;
            label(g,f.label(),x+7,top,width-14,fade(MUTED,opacity));
            int color=fade(f.id().equals("sg_ready")?MINT:TEXT,opacity);
            if(PanelMetrics.wrapValue(pixels(f.label()),pixels(f.value()),width)){
                for(var line:font.split(Component.literal(f.value()),units(width-14)))
                    small(g,line,x+7,top+=11,color);
            }else small(g,f.value(),x+width-7-pixels(f.value()),top,color);
            top+=13;
        }
    }
    private static void drawHud(GuiGraphicsExtractor g) {
        g.pose().pushMatrix();
        g.pose().scale(zoom(),zoom());
        float slide=1-ease(opened,230);
        g.pose().translate(0,PanelMetrics.snap(-slide*6,guiScale()));
        try{drawHudContent(g);}finally{g.pose().popMatrix();}
    }
    private static void rankRow(GuiGraphicsExtractor g,Field f,int x,int y,int width){
        boolean header=Standings.header(f);
        int color=header?GOLD:Standings.self(f)?MINT:TEXT;
        card(g,x,y,width,14,header?0xee102236:Standings.self(f)?0xe523464b:0xd5112032);
        int scoreWidth=Math.min(width/2,pixels(f.value()));
        int edge=x+width-5-scoreWidth;
        label(g,f.value(),edge,y+3,scoreWidth,color);
        int split=f.label().indexOf(' ');
        if(header||split<0){
            label(g,f.label(),x+5,y+3,edge-x-8,color);
            return;
        }
        String name=f.label().substring(split+1);
        label(g,f.label().substring(0,split),x+4,y+3,22,color);
        var connection=Minecraft.getInstance().getConnection();
        var id=Standings.player(f);
        var info=connection==null||id==null?null:connection.getPlayerInfo(id);
        var skin=info==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin():info.getSkin();
        net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,skin,x+27,y+2,10);
        int available=edge-x-44;
        if(available<=0)return;
        var font=Minecraft.getInstance().font;
        var line=Component.literal(name).getVisualOrderText();
        float normal=1f;
        float size=PanelMetrics.nameScale(normal,font.width(line),available);
        textAt(g,line,x+41,y+4+(normal-size)*font.lineHeight/2,color,size);
    }
    private static void drawHudContent(GuiGraphicsExtractor g) {
        if(readyView(view())){
            readyCard(g,view(),1-ease(opened,210));
            long left=view().deadline()-now();
            if(left>0){
                int x=(canvasWidth()-182)/2;
                centered(g,"开局倒计时  "+((left+19)/20)+" 秒",x,1,182,10,TEXT);
                timerLine(g,x,12,182,5,left,left<=60?GOLD:MINT);
            }
            return;
        }
        int w=Math.min(220,canvasWidth()-16);
        int center=(canvasWidth()-w)/2;
        header(g,center,5,w,false);
        long grant=0;
        String notice="";
        for(var field:view().fields()){
            long end=GrantClock.end(field);
            if(end>0)grant=end;
            if(field.id().equals("sg:notice"))notice=field.value();
        }
        int top=32;
        if(grant>0){
            String countdown=GrantClock.remaining(grant,now());
            var font=Minecraft.getInstance().font;
            int offset=pixels(countdown)+16;
            boolean wrap=!notice.isEmpty()&&pixels(notice)>w-offset-6;
            card(g,center,28,w,wrap?31:17,0xee102236);
            label(g,countdown,center+8,32,w-16,MINT);
            if(wrap)label(g,notice,center+8,46,w-16,GOLD);
            else if(!notice.isEmpty())label(g,notice,center+offset,32,w-offset-6,GOLD);
            top=wrap?63:49;
        }
        int rowW=Math.min(165,canvasWidth()/2-25);
        if(rowW<32) return;
        int leftY=top,rightX=canvasWidth()-rowW-5;
        int bottom=canvasHeight()-48;
        int rightCount=0;
        for(var f:view().fields()){
            if(Standings.contains(f)||"left".equals(f.region()))continue;
            if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
            rightCount++;
        }
        boolean hint=!view().buttons().isEmpty();
        var ranks=Standings.visible(view().fields(),PanelMetrics.slots(bottom-top,rightCount,hint));
        var rail=PanelMetrics.rail(canvasHeight(),top,bottom,rightCount,hint,ranks.size());
        for(var f:view().fields()){
            if(!"left".equals(f.region())||Standings.contains(f))continue;
            if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
            if(leftY+21>bottom)break;
            hudField(g,f,5,leftY,rowW,21);
            leftY+=21;
        }
        g.pose().pushMatrix();
        try{
            boolean live=!ranks.isEmpty()&&!view().fields().isEmpty()&&view().fields().getFirst().id().equals("alive");
            int rightY=live?top:rail.y();
            fitRight(g,rightX+rowW,rightY,rail.fit());
            for(var f:view().fields()){
                if(Standings.contains(f)||"left".equals(f.region()))continue;
                if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
                hudField(g,f,rightX,rightY,rowW,rail.step());
                rightY+=rail.step();
            }
            if(hint&&!live)label(g,"["+actions.getTranslatedKeyMessage().getString()+"] 操作",rightX+3,rightY+2,rowW-3,MINT);
            int rankW=PanelMetrics.rankWidth(rowW);
            int rankY=live?rightY:rail.ranking();
            for(var f:ranks){
                rankRow(g,f,rightX+rowW-rankW,rankY,rankW);
                rankY+=15;
            }
            if(hint&&live)label(g,"["+actions.getTranslatedKeyMessage().getString()+"] 操作",rightX+3,rankY+2,rowW-3,MINT);
        }finally{g.pose().popMatrix();}
    }
    private static void fitRight(GuiGraphicsExtractor g,int edge,int top,float fit){
        if(fit<1)g.pose().translate(edge,top).scale(fit,fit).translate(-edge,-top);
    }
    private static void hudField(GuiGraphicsExtractor g,Field f,int x,int y,int width,int step){
        card(g,x,y,width,step-1,0xd5112032);
        boolean showIcon=step>=18&&!f.icon().isBlank();
        if(showIcon)icon(g,f.icon(),x+3,y+(step-17)/2);
        int pad=showIcon?23:6,space=width-pad-4;
        String data=value(f),text=f.label()+"  "+data;
        if(pixels(text)>space&&!data.isBlank())text=data;
        label(g,text,x+pad,y+(step-11)/2,space,TEXT);
    }

    private static final class Panel extends Screen {
        private final long opened=System.nanoTime();
        private int x,y,w,h,rows,offset,buttonPage,capacity,columns;
        Panel(){super(Component.literal(view().title()));}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose() {
            if(!hud() && visible) {
                request(Frames.CLOSED,"");
                visible=false; waiting=0;
            }
            super.onClose();
        }
        void update(boolean reset) {
            if(reset) {
                shown=System.nanoTime();
                direction=returning?-1:1;
                returning=false;
                clicked=0;offset=0;buttonPage=0;wheelAt=0;listScroll.reset();}
            rebuildWidgets();
        }
        private void button(String title,int bx,int by,int bw,Runnable action) {
            controls.add(new Control(bx,by,bw,20,title,action,-2,null));
        }
        private void choose(String action){
            if(waiting!=0||!visible)return;
            waiting=System.nanoTime();
            returning=action.equals("back")||action.equals("cancel");
            request(Frames.ACTION,action);
        }
        private boolean directory;
        private final List<Control> controls=new ArrayList<>();
        private int focus=-1;
        private long clicked,hoveredAt,shown=System.nanoTime();
        private int hitX,hitY,hoverIndex=-1,direction;
        private boolean returning;
        private record Tip(String text,int x,int y){}
        private static Tip pendingTip;
        private static void tooltip(String text,int x,int y){pendingTip=new Tip(text,x,y);}
        private void drawTip(GuiGraphicsExtractor g){
            var tip=pendingTip;
            if(tip==null)return;
            int width=canvasWidth(),height=canvasHeight();
            var lines=font.split(Component.literal(tip.text()),units(Math.min(182,width-20)));
            int tw=10;
            for(var line:lines)tw=Math.max(tw,10+font.width(line));
            int gap=font.lineHeight+2;
            int th=lines.size()*gap+7;
            int left=Math.clamp(tip.x()+tw+10<=width?tip.x()+8:tip.x()-tw-6,2,Math.max(2,width-tw-2));
            int top=Math.clamp(tip.y()-th-5,2,Math.max(2,height-th-2));
            g.nextStratum();
            card(g,left,top,tw,th,0xff47747d);
            card(g,left+1,top+1,tw-2,th-2,0xff0e1b29);
            for(int i=0;i<lines.size();i++)small(g,lines.get(i),left+5,top+3+i*gap,TEXT);
        }
        private record Control(int x,int y,int width,int height,String text,Runnable action,int index,Api.Button tile){
            boolean contains(double mx,double my){
                return mx>=x&&mx<x+width&&my>=y&&my<y+height;
            }
            void draw(GuiGraphicsExtractor g,int mx,int my,boolean focused){
                boolean hover=contains(mx,my)||focused;
                int w=width,h=height,cy=y+h/2;
                var font=Minecraft.getInstance().font;
                if(index==-3){
                    card(g,x,y,w,h,hover?0xff28695f:0xff1c344b);
                    int cx=x+w/2;
                    for(int i=0;i<24;i++){
                        double a=.3+i*.22;
                        int px=cx+(int)Math.round(4*Math.cos(a)),py=cy+(int)Math.round(4*Math.sin(a));
                        g.fill(px,py,px+1,py+1,MINT);
                    }
                    g.fill(cx+1,cy-4,cx+4,cy-3,MINT);
                    g.fill(cx+3,cy-6,cx+4,cy-3,MINT);
                    if(hover)tooltip("刷新当前页",mx,my);
                    return;
                }
                if(index==-2){
                    boolean primary=text.equals("进入大厅")||text.equals("准备")||text.startsWith("确认")||text.equals("继续");
                    boolean danger=!primary&&(text.contains("离开")||text.contains("退出")||text.equals("取消"));
                    int fill=primary?0xff216b60:danger?0xff512f40:0xff1c344b;
                    int accent=primary?MINT:danger?0xffffa69b:0xff9abbd2;
                    boolean back=text.equals("← 返回");
                    int border=back?blend(GOLD,MINT,ease(changed,650)):hover?accent:primary?0xff378e7d:danger?0xff794654:0xff304c63;
                    card(g,x,y,w,h,border);
                    card(g,x+1,y+1,w-2,h-2,hover?(primary?0xff277e6d:danger?0xff673547:0xff264862):fill);
                    centered(g,text,x,y,w,h,primary||hover?TEXT:danger?0xffffb2ac:0xffd5e6f1);
                    if(hover&&pixels(text)>w-6)tooltip(text,mx,my);
                    return;
                }
                boolean active=action!=null;
                var option=tile;
                card(g,x,y,w,h,hover&&active?0xff30556a:0xff1a3044);
                String tip;
                if(index<0){
                    icon(g,option.icon(),x+(w-16)/2,y+3);
                    String name=switch(option.action()){
                        case "profile"->"个人";case "points"->"积分";case "history"->"战绩";
                        case "social"->"社交";case "occupied"->"房间";default->"服务器";
                    };
                    if(pixels(name)>w-2)name="服务";
                    centered(g,name,x,y+19,w,h-19,hover?GOLD:TEXT);
                    tip=option.label();
                }else{
                    Field field=view().fields().get(index);
                    icon(g,field.icon(),x+5,cy-8);
                    int split=w/3;
                    label(g,field.label(),x+27,cy-4,split-29,active?MINT:TEXT);
                    label(g,field.value(),x+split,cy-4,w-split-17,active?TEXT:MUTED);
                    if(active)label(g,"›",x+w-12,cy-4,10,MINT);
                    tip=field.label()+"  "+field.value()+(active?" · "+option.label():"");
                }
                if(hover)tooltip(tip,mx,my);
            }
        }
        private int[] limits;
        private Api.Button cycle,pvp,profile;
        private int editing=-1;
        private String digits="";
        private final int[] input=new int[2];
        private String limitAction(int which,int n){
            return "limits "+(which==0?n:limits[0])+" "+(which==1?n:limits[1]);
        }
        private boolean allowed(String action){
            return Frames.permits(view(),action);
        }
        private void change(int which,int n){
            String action=limitAction(which,n);
            if(!allowed(action))return;
            editing=-1;
            if(n!=limits[which])choose(action);
        }
        private void stepper(int which,int left,int top,int width){
            for(int delta:new int[]{-1,1}){
                int n=limits[which]+delta;
                if(allowed(limitAction(which,n)))
                    controls.add(new Control(delta<0?left:left+width-18,top,18,17,delta<0?"−":"+",()->change(which,n),-2,null));
            }
            input[which]=controls.size();
            controls.add(new Control(left+20,top,width-40,17,""+limits[which],()->{
                editing=which;digits="";
            },-2,null));
        }
        private void settings(){
            limits=null;cycle=null;pvp=null;profile=null;editing=-1;
            if(!players)return;
            int left=x+40,width=infoW-34,top=listY+17;
            for(var b:view().buttons()){
                if(limits==null&&b.action().matches("limits [0-9]{1,3} [0-9]{1,3}")){
                    var parts=b.action().split(" ");
                    limits=new int[]{Integer.parseInt(parts[1]),Integer.parseInt(parts[2])};
                    stepper(0,left,top,width);
                    stepper(1,left,top+19,width);
                }
                if(b.action().startsWith("mode ")&&cycle==null)cycle=b;
                if(b.action().startsWith("pvp "))pvp=b;
                if(b.action().startsWith("species "))profile=b;
            }
            int modeY=top+(limits==null?17:39);
            if(cycle!=null){
                String current=view().fields().stream().filter(f->f.id().equals("mode")).findFirst().orElseThrow().value();
                controls.add(new Control(left,modeY,width,17,current.split("\n",2)[0],()->choose(cycle.action()),-2,null));
            }
            if(profile!=null){
                int y=modeY+(cycle==null?17:21)+(pvp==null?17:21);
                view().fields().stream().filter(f->f.id().equals("species")).findFirst().ifPresent(f->
                    controls.add(new Control(left,y,width,17,f.value(),()->choose(profile.action()),-2,null)));
            }
            if(pvp!=null){
                var state=view().fields().stream().filter(f->f.id().equals("pvp")).findFirst();
                state.ifPresent(f->controls.add(new Control(left,modeY+(cycle==null?17:21),width,17,
                        f.value(),()->choose(pvp.action()),-2,null)));
            }
        }
        @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent e){
            if(editing<0)return super.charTyped(e);
            if(e.codepoint()>='0'&&e.codepoint()<='9'&&digits.length()<3)digits+=e.codepointAsString();
            return true;
        }
        private void pageStamp(GuiGraphicsExtractor g){
            String page=switch(view().page()){
                case "room","detail","lobby"->roomTitle(view().title(),true);
                default->view().title();
            };
            label(g,"SmallGame v"+VERSION+" · "+page,x+9,y+h-15,w-(listing&&!players&&!directory?80:18),MUTED);
        }
        private void drawControls(GuiGraphicsExtractor g,int mx,int my){
            int hot=-1;
            for(int i=0;i<controls.size();i++){
                var control=controls.get(i);
                control.draw(g,mx,my,i==focus);
                if(control.contains(mx,my)||i==focus)hot=i;
            }
            if(hoverIndex!=hot){hoverIndex=hot;hoveredAt=System.nanoTime();}
            if(hot>=0){
                var target=controls.get(hot);
                card(g,target.x(),target.y(),target.width(),target.height(),blend(0x00aaffee,0x1daaffee,ease(hoveredAt,150)));
            }
            float pulse=ease(clicked,240);
            if(pulse<1){
                int radius=2+Math.round(8*pulse);
                int color=blend(0x66baffed,0x00baffed,pulse);
                for(int dy=-radius;dy<=radius;dy++){
                    int half=(int)Math.sqrt(radius*radius-dy*dy);
                    g.fill(hitX-half,hitY+dy,hitX+half+1,hitY+dy+1,color);
                }
            }
            if(editing>=0){
                var field=controls.get(input[editing]);
                boolean valid=!digits.isEmpty()&&allowed(limitAction(editing,Integer.parseInt(digits)));
                card(g,field.x(),field.y(),field.width(),field.height(),0xff102236);
                String text=digits+"_";
                centered(g,text,field.x(),field.y(),field.width(),field.height(),valid?MINT:GOLD);
                tooltip(valid?"回车确认 · Esc 取消":"输入有效人数 · Esc 取消",field.x(),field.y()+30);
            }
        }
        @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent e){
            if(editing>=0){
                switch(e.key()){
                    case org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE -> editing=-1;
                    case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE -> {if(!digits.isEmpty())digits=digits.substring(0,digits.length()-1);}
                    case org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER -> {if(!digits.isEmpty())change(editing,Integer.parseInt(digits));}
                }
                return true;
            }
            if(minecraft.options.keyInventory.matches(e)&&minecraft.player!=null){
                onClose();
                minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
                return true;
            }
            if(e.key()==org.lwjgl.glfw.GLFW.GLFW_KEY_TAB&&!controls.isEmpty()){
                int step=(e.modifiers()&org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT)!=0?-1:1;
                if(focus<0&&step<0)focus=0;
                for(int n=0;n<controls.size();n++){
                    focus=Math.floorMod(focus+step,controls.size());
                    if(controls.get(focus).action()!=null)break;
                }
                return true;
            }
            if(focus>=0&&(e.key()==org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER||e.key()==org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE)){
                var run=controls.get(focus).action();
                if(run!=null)run.run();
                return true;
            }
            return super.keyPressed(e);
        }
        private void directoryWidgets(){
            var v=view();
            int inner=w-16,top=y+32;
            var footer=new ArrayList<Api.Button>();
            for(var option:v.buttons()){
                int slot=Lobby.slot(option.action());
                if(slot>=0){
                    int left=inner*slot/9;
                    controls.add(new Control(x+8+left,top,inner*(slot+1)/9-left-2,34,
                        option.label(),()->choose(option.action()),-1,option));
                }else if(!option.action().startsWith("ui ")&&!option.action().startsWith("detail ")&&!option.action().startsWith("join "))footer.add(option);
            }
            if(v.page().equals("lobby"))top+=40;
            int bottom=y+h-42;
            listX=x+8;listW=inner;listY=top;listH=bottom-top-2;
            total=v.fields().size();rowHeight=Math.max(24,listH/4);
            listScroll.resize(listH,total*rowHeight);
            int cell=inner/(footer.size()+1);
            for(int i=0;i<footer.size();i++){
                var option=footer.get(i);
                button(option.label(),x+8+i*cell,bottom,cell-2,()->choose(option.action()));
            }
            button("关闭",x+8+footer.size()*cell,bottom,cell-2,this::onClose);
        }
        private void refreshIcon(int left,int top,int size){
            controls.add(new Control(left,top,size,size,"刷新",()->send(Frames.RESET),-3,null));
        }
        private void drawDirectory(GuiGraphicsExtractor g,int mx,int my){
            int right=listX+listW;
            g.enableScissor(listX,listY,right-9,listY+listH);
            for(int i=listScroll.position()/rowHeight;i<total;i++){
                int top=listY+i*rowHeight-listScroll.position();
                if(top>=listY+listH)break;
                var field=view().fields().get(i);
                var b=option(field);
                var row=new Control(listX,top,listW-11,rowHeight-2,field.label(),b==null?null:()->choose(b.action()),i,b);
                row.draw(g,mx,inside(mx,my)?my:-999,false);
            }
            g.disableScissor();
            track(g,right,listScroll,mx>=right-9&&mx<right);
        }
        private int contentRows(){return view().fields().size();}
        private final ListScroll listScroll=new ListScroll();
        private double wheelStart,wheelTarget;
        private long wheelAt;
        private void animateScroll(){
            if(wheelAt==0)return;
            float t=ease(wheelAt,145);
            listScroll.move(wheelStart+(wheelTarget-wheelStart)*t);
            if(t>=1)wheelAt=0;
        }
        private int listX,listY,listH,listW,infoW,first,rowHeight,windowStart,total;
        private boolean listing,players;
        private Api.Button hall;
        private List<Api.Button> footer=List.of();
        private static boolean back(Api.Button option){return option.action().equals("back");}
        private void setupLists(){
            var fields=view().fields();
            players=view().page().equals("room");
            boolean occupied=view().page().equals("occupied");
            listing=players||view().page().equals("detail")||occupied;
            first=0;windowStart=0;
            if(listing&&!occupied){
                while(first<fields.size()&&!(players?fields.get(first).id().matches("p[0-9]+"):fields.get(first).id().startsWith("seat_")))first++;
                if(first==fields.size())listing=false;
            }
            total=fields.size()-first;
            if(occupied&&!fields.isEmpty()&&fields.getFirst().id().equals("window")){
                first=1;
                windowStart=Integer.parseInt(fields.getFirst().label());
                total=Integer.parseInt(fields.getFirst().value());
            }
            hall=listing&&view().page().equals("detail")?view().buttons().stream()
                .filter(b->b.action().startsWith("hall ")).findFirst().orElse(null):null;
            footer=view().buttons().stream().filter(b->b!=hall&&!back(b)&&!(players&&(b.action().startsWith("limits ")||b.action().startsWith("mode ")||b.action().startsWith("pvp ")||b.action().startsWith("species ")))&&(!listing||
                (!b.action().startsWith("join ")&&!b.action().startsWith("occupied ")))).toList();
        }
        private void layoutLists(int bottom){
            listY=y+49;listH=Math.max(20,bottom-listY-5);
            infoW=view().page().equals("occupied")?0:(w-24)*(players?48:36)/100;
            if(hall!=null)button(hall.label(),x+8,listY+listH-20,infoW,()->choose(hall.action()));
            listX=x+8+(infoW==0?0:infoW+8);
            listW=x+w-8-listX;
            rowHeight=players?26:34;
            listScroll.resize(listH,total*rowHeight);
        }
        private boolean inside(double mx,double my){
            return my>=listY&&my<listY+listH&&mx>=x+8&&mx<listX+listW;
        }
        private void loadWindow(){
            if(!listing||!view().page().equals("occupied")||waiting!=0||total<=Lobby.WINDOW)return;
            int target=listScroll.window(total,rowHeight);
            if(windowStart!=target*Lobby.STEP)choose("occupied "+target);
        }
        private void track(GuiGraphicsExtractor g,int right,ListScroll scroll,boolean hover){
            card(g,right-7,listY,7,listH,0xff0a1623);
            if(scroll.max()>0)card(g,right-7,listY+scroll.top(),7,scroll.thumb(),hover?MINT:0xff59839b);
        }
        private void renderLists(GuiGraphicsExtractor g,int mx,int my){
            int right=listX+listW;
            if(infoW>0){
                int left=x+8;
                label(g,players?"房间设置":"玩法说明",left+2,listY-15,infoW,MINT);
                int top=listY;
                for(int i=0;i<first;i++){
                    var f=view().fields().get(i);
                    int start=top;
                    if(players&&limits!=null&&f.id().equals("capacity")){
                        label(g,"最低",left+2,top+4,32,MUTED);
                        label(g,"上限",left+2,top+23,32,MUTED);
                        top+=39;
                    }else if(players&&cycle!=null&&f.id().equals("mode")){
                        label(g,"模式",left+2,top+4,32,MUTED);
                        top+=21;
                    }else if(players&&profile!=null&&f.id().equals("species")){
                        label(g,"目标",left+2,top+4,32,MUTED);
                        top+=21;
                    }else if(players&&pvp!=null&&f.id().equals("pvp")){
                        label(g,"PvP",left+2,top+4,32,MUTED);
                        top+=21;
                    }else if(players&&listH<148&&(f.id().equals("rules")||f.id().equals("win"))){
                        int dx=pixels(f.label())+7;
                        label(g,f.label(),left+2,top+2,dx-4,MUTED);
                        label(g,value(f),left+dx,top+2,infoW-dx,TEXT);
                        top+=15;
                    }else if(players&&!f.id().equals("win")&&!f.id().equals("rules")){
                        int dx=pixels(f.label())+9;
                        label(g,f.label(),left+2,top+2,dx-4,MUTED);
                        label(g,value(f),left+dx,top+2,infoW-dx,TEXT);
                        top+=17;
                    }else{
                        label(g,f.label(),left+2,top,infoW-4,MUTED);
                        top+=11;
                        int bottom=listY+listH-(hall==null?0:24)-(i+1<first?25:0);
                        for(var line:font.split(Component.literal(value(f)),units(infoW-4))){
                            if(top+9>bottom)break;
                            small(g,line,left+2,top,TEXT);
                            top+=10;
                        }
                        top=Math.min(bottom,top+4);
                    }
                    if(f.id().equals("pvp")&&inside(mx,my)&&mx<left+infoW&&my>=start&&my<top){
                        tooltip("PvP · "+value(f)+(pvp==null?"":"\n原版攻击与击退，致死淘汰"),mx,my);
                    }else if(f.id().equals("mode")&&inside(mx,my)&&mx<left+infoW&&my>=start&&my<top){
                        String hint=f.value().replace("\n"," · ")+(cycle==null?"":"\n点击"+cycle.label());
                        tooltip(hint,mx,my);
                    }else if(inside(mx,my)&&mx<left+infoW&&my>=start&&my<top&&
                        !(players&&(f.id().equals("capacity")||f.id().equals("mode"))))
                        tooltip(f.label()+" · "+value(f),mx,my);
                }
            }
            label(g,players?"玩家列表 · "+total:"房间列表",listX+2,listY-15,listW-10,MINT);
            g.enableScissor(listX,listY,right-9,listY+listH);
            int start=listScroll.position()/rowHeight;
            for(int i=start;i<total;i++){
                int top=listY+i*rowHeight-listScroll.position();
                if(top>=listY+listH)break;
                int index=first+i-windowStart;
                if(index<first||index>=view().fields().size())continue;
                var f=view().fields().get(index);
                boolean hover=inside(mx,my)&&mx>=listX&&mx<right-10&&my>=top&&my<top+rowHeight-3;
                if(players)playerRow(g,f,top,hover);
                else roomRow(g,f,top,hover,mx,my);
                if(hover&&players){
                    var connection=Minecraft.getInstance().getConnection();
                    var info=connection==null?null:connection.getPlayerInfo(f.label());
                    String ping=info==null||info.getLatency()<0||f.value().equals("掉线")?"未知":info.getLatency()+" ms";
                    tooltip(f.label()+" · "+value(f)
                        +"\n等级  预留\n头衔 / 外号  预留\nPING  "+ping,mx,my);
                }else if(hover)tooltip(f.label()+" · "+value(f),mx,my);
            }
            g.disableScissor();
            track(g,right,listScroll,mx>=right-9&&mx<right);
        }
        private void playerRow(GuiGraphicsExtractor g,Field f,int top,boolean hover){
            int width=listW-11;
            boolean marked=f.icon().equals("minecraft:lime_dye");
            card(g,listX,top,width,23,marked?(hover?0xff34865c:0xff226746):(hover?0xff525d6b:0xff394350));
            var connection=Minecraft.getInstance().getConnection();
            var info=connection==null?null:connection.getPlayerInfo(f.label());
            var skin=info==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin():info.getSkin();
            net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,skin,listX+4,top+4,15);
            int status=pixels(f.value());
            label(g,f.label(),listX+24,top+7,width-status-34,TEXT);
            label(g,f.value(),listX+width-status-5,top+7,status,marked?0xffcaffdf:0xffced5df);
        }
        private Api.Button option(Field f){
            String action=Lobby.action(f);
            return view().buttons().stream().filter(b->b.action().equals(action)).findFirst().orElse(null);
        }
        private int actionWidth(){return Math.clamp(listW/4,44,64);}
        private boolean onAction(double mx,double my,int top){
            int end=listX+listW-16;
            return mx>=end-actionWidth()&&mx<end&&my>=top+1&&my<top+18;
        }
        private void roomRow(GuiGraphicsExtractor g,Field f,int top,boolean hover,int mx,int my){
            int width=listW-11,bw=actionWidth(),bx=listX+width-5-bw;
            card(g,listX,top,width,31,hover?0xff253f56:0xff1a3044);
            var action=option(f);
            boolean empty=f.id().equals("empty");
            int textW=width-14-(empty?0:bw+6);
            label(g,f.label(),listX+6,top+5,textW,TEXT);
            label(g,f.value(),listX+6,top+20,width-12,MUTED);
            if(empty)return;
            boolean hot=action!=null&&onAction(mx,my,top);
            card(g,bx,top+1,bw,17,action==null?0xff263643:hot?0xff55d8bf:0xff28695f);
            String name=action==null?"暂不可用":action.label();
            centered(g,name,bx,top+1,bw,17,action==null?MUTED:hot?0xff102236:TEXT);
        }
        @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
            double mx=e.x()/zoom(),my=e.y()/zoom();
            if(e.button()==0){
                clicked=System.nanoTime();hitX=(int)mx;hitY=(int)my;
                if(editing>=0&&!controls.get(input[editing]).contains(mx,my)){
                    if(!digits.isEmpty()&&allowed(limitAction(editing,Integer.parseInt(digits)))&&Integer.parseInt(digits)!=limits[editing]){
                        change(editing,Integer.parseInt(digits));return true;
                    }
                    editing=-1;
                }
                focus=-1;
                for(var control:controls)if(control.contains(mx,my)){
                    if(control.action()!=null)control.action().run();
                    return true;
                }
            }
            if((listing||directory)&&e.button()==0&&inside(mx,my)){
                int right=listX+listW;
                if(mx>=right-9){wheelAt=0;return listScroll.press(my-listY);}
                if(directory){
                    int i=(int)(my-listY+listScroll.position())/rowHeight;
                    if(i>=0&&i<total){var b=option(view().fields().get(i));if(b!=null)choose(b.action());}
                }else if(!players&&mx>=listX){
                    int i=(int)((my-listY+listScroll.position())/rowHeight);
                    int index=first+i-windowStart;
                    if(index>=first&&index<view().fields().size()&&onAction(mx,my,listY+i*rowHeight-listScroll.position())){
                        var option=option(view().fields().get(index));
                        if(option!=null)choose(option.action());
                    }
                }
                return true;
            }
            return super.mouseClicked(e,twice);
        }
        @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
            if((listing||directory)&&e.button()==0&&listScroll.drag((e.y()/zoom())-listY))return true;
            return super.mouseDragged(e,dx,dy);
        }
        @Override public boolean mouseReleased(MouseButtonEvent e){
            listScroll.release();
            return super.mouseReleased(e);
        }
        @Override protected void init() {
            if(base==null) return;
            controls.clear();focus=-1;editing=-1;
            int width=canvasWidth(),height=canvasHeight();
            w=Math.min(297,width-12); h=Math.min(237,height-12);
            if(view().page().equals("detail")&&!view().fields().isEmpty()){
                int lines=font.split(Component.literal(view().fields().getFirst().value()),units((w-24)*36/100-4)).size();
                h=Math.min(height-12,Math.max(h,167+lines*10));
            }
            x=(width-w)/2; y=(height-h)/2;
            if(view().buttons().stream().anyMatch(Panel::back)){
                boolean rooms=view().page().equals("detail")||view().page().equals("room");
                if(rooms)refreshIcon(x+6,y+5,19);
                button("← 返回",x+(rooms?28:6),y+5,38,()->choose("back"));
            }
            directory=view().page().equals("lobby")||Lobby.socialPage(view().page());
            listing=false;
            if(directory){players=false;directoryWidgets();return;}
            setupLists();
            columns=players?2:w>=285?3:2;
            int buttonCount=footer.size();
            int buttonRows=Math.min(3,Math.max(listing?0:1,(buttonCount+columns-1)/columns));
            capacity=Math.max(1,columns*buttonRows);
            int bw=(w-16)/columns,by=y+h-(listing?23:45)-buttonRows*22;
            if(listing){layoutLists(by);settings();}
            rows=Math.max(1,(by-y-38)/23);
            offset=Math.clamp(offset,0,Math.max(0,contentRows()-rows));
            buttonPage=Math.clamp(buttonPage,0,Math.max(0,(buttonCount-1)/capacity));
            for(int i=0;i<capacity && buttonPage*capacity+i<buttonCount;i++) {
                var option=footer.get(buttonPage*capacity+i);
                button(option.label(),x+8+i%columns*bw,by+i/columns*22,bw-2,()->choose(option.action()));
            }
            int bottom=y+h-(listing?23:43);
            if(!players)button(hud()?"继续":"关闭",x+w-64,bottom,56,this::onClose);
            if(!listing&&view().fields().size()>rows) {
                button("↑",x+8,bottom,22,()->{offset=Math.max(0,offset-rows);});
                button("↓",x+32,bottom,22,()->{offset=Math.min(contentRows()-rows,offset+rows);});
            }
            if(buttonCount>capacity) {
                button("‹",x+60,bottom,22,()->{buttonPage--;rebuildWidgets();});
                button("›",x+84,bottom,22,()->{buttonPage++;rebuildWidgets();});
            }
        }
        @Override public boolean mouseScrolled(double mouseX,double mouseY,double dx,double dy) {
            if(base==null) return false;
            if(listing||directory){
                mouseX/=zoom();mouseY/=zoom();
                if(!inside(mouseX,mouseY))return false;
                if(mouseX<listX)return false;
                animateScroll();
                wheelStart=listScroll.position();
                wheelTarget=Math.clamp((wheelAt==0?wheelStart:wheelTarget)-dy*rowHeight/2,0,listScroll.max());
                wheelAt=System.nanoTime();
                return true;
            }
            offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,contentRows()-rows));
            return true;
        }
        @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
            if(base==null) return;
            float factor=zoom();
            g.pose().pushMatrix();
            g.pose().scale(factor,factor);
            try{drawCanvas(g,(int)Math.floor(mx/factor),(int)Math.floor(my/factor));}
            finally{g.pose().popMatrix();}
        }
        private void drawCanvas(GuiGraphicsExtractor g,int mx,int my){
            animateScroll();
            if(exitingCard!=null){
                float exit=ease(exitingAt,215);
                if(exit>=1)exitingCard=null;
                else readyCard(g,exitingCard,exit);
            }
            pendingTip=null;
            float progress=ease(shown,155);
            float shift=PanelMetrics.snap(direction*9*(1-progress),guiScale());
            // Keep the frame stationary. Only the page content moves, at native text scale.
            card(g,x-2,y+2,w+4,h+2,0x30070e19);
            card(g,x-1,y-1,w+2,h+2,0xffbc9754);
            card(g,x,y,w,h,0xff101b2a);
            if(progress<1){
                g.enableScissor(x,y,x+w,y+h);
                g.pose().pushMatrix();
                g.pose().translate(shift,0);
            }
            try{drawPanel(g,mx,my);}finally{
                if(progress<1){
                    g.pose().popMatrix();
                    g.disableScissor();
                    card(g,x,y,w,h,fade(0xff101b2a,.78f*(1-progress)));
                }
            }
            WinterPanel.trim(g,x,y,w,h,(System.nanoTime()-opened)*1e-9);
            if(progress>=1)drawTip(g);
        }
        private void drawPanel(GuiGraphicsExtractor g,int mx,int my){
            header(g,x+5,y+5,w-10,true);
            if(directory){drawDirectory(g,mx,my);pageStamp(g);drawControls(g,mx,my);return;}
            if(listing)renderLists(g,mx,my);
            else for(int i=0;i<rows && offset+i<view().fields().size();i++) {
                var f=view().fields().get(offset+i);
                int top=y+32+i*23;
                boolean hover=mx>x+8 && mx<x+w-8 && my>=top && my<top+21;
                card(g,x+8,top,w-16,21,hover?0xff30485d:0xff1a3044);
                icon(g,f.icon(),x+11,top+2);
                int left=x+(f.icon().isBlank()?14:32);
                int lw=Math.min(w/3,pixels(f.label())+6);
                label(g,f.label(),left,top+6,lw,MINT);
                label(g,value(f),left+lw,top+6,x+w-14-left-lw,TEXT);
                if(hover) tooltip(f.label()+"  "+value(f),mx,my);
            }
            pageStamp(g);
            drawControls(g,mx,my);
        }
    }
}
