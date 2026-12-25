package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import io.github.jiaotianjian67.smallgame.UiLayout.Part;
import io.github.jiaotianjian67.smallgame.UiLayout.Box;
import io.github.jiaotianjian67.smallgame.UiLayout.Transform;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.WinterPanel.Style.*;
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
    private static final int TEXT=0xffedf6ff, MUTED=0xffbbcedb, MINT=0xff9de5ce, GOLD=0xfff4d69e;
    private static final Map<String,ItemStack> icons=new LinkedHashMap<>();
    private static Frames.State base;
    private static long opened,timerOpened,exitingAt;
    private static View exitingCard;
    private static long received, timerSpan, waiting, changed, retryAt;
    private static String pendingBrowse="";
    private static int serial, attempts, delay;
    private static boolean ready,visible,deferred;
    private static KeyMapping actions;

    private static boolean rosterChanged;
    private static boolean inventoryLocked;
    private static net.minecraft.client.multiplayer.ClientPacketListener remote;
    private static boolean connected(Minecraft mc){
        return remote!=null&&mc.getConnection()==remote;
    }

    public static boolean blockInventory(Screen screen) {
        if(!inventoryLocked)return false;
        // InventoryScreen.init redirects creative users before initializing its recipe book.
        // Reject the outer screen too, otherwise the next tick dereferences an uninitialized book.
        if(screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen){
            var player=Minecraft.getInstance().player;
            return player!=null&&player.hasInfiniteMaterials();
        }
        if(screen instanceof CreativeModeInventoryScreen){
            // The creative screen installs its menu during construction, before setScreen.
            var player=Minecraft.getInstance().player;
            if(player!=null)player.containerMenu=player.inventoryMenu;
            return true;
        }
        return false;
    }

    @Override public void onInitializeClient() {
        GiftHat.register();
        ClientPlayNetworking.registerGlobalReceiver(Wire.Hat.TYPE,(msg,ctx)->{
            if(!ready||!connected(ctx.client()))return;
            if(msg.style()==0)GiftHat.others.remove(msg.id());
            else if(msg.style()<=2)GiftHat.others.put(msg.id(),msg.style());
        });
        PanelPrefs.load(FabricLoader.getInstance().getConfigDir());
        PanelSkin.load(FabricLoader.getInstance().getConfigDir());
        CharmSet.load(FabricLoader.getInstance().getConfigDir());
        var group=KeyMapping.Category.register(Identifier.parse("smallgame:game"));

        ClientPlayNetworking.registerGlobalReceiver(MusicFiles.Data.TYPE,(msg,ctx)->{if(ready&&connected(ctx.client()))MusicCache.receive(msg);});
        ClientPlayNetworking.registerGlobalReceiver(Wire.Music.TYPE,(msg,ctx)->{if(ready&&connected(ctx.client()))MusicPlayer.enter(msg.scene());});

        actions=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.smallgame.actions",71,
            group));
        ClientPlayNetworking.registerGlobalReceiver(Wire.Roster.TYPE,(batch,ctx)->{
            if(!ready||!connected(ctx.client()))return;
            rosterChanged|=CharmSet.receive(batch.offset(),batch.more(),batch.names());
        });
        ClientPlayNetworking.registerGlobalReceiver(Wire.Gallery.TYPE,(data,ctx)->{if(ready&&connected(ctx.client()))VoteImages.catalog(data,ctx.client());});
        ClientPlayNetworking.registerGlobalReceiver(Wire.Preview.TYPE,(image,ctx)->{if(ready&&connected(ctx.client()))VoteImages.receive(image,ctx.client());});
        ClientPlayNetworking.registerGlobalReceiver(Wire.Down.TYPE,(data,ctx)->receive(ctx.client(),data.data()));
        ClientPlayNetworking.registerGlobalReceiver(InventoryLock.State.TYPE,(state,ctx)->{
            if(!connected(ctx.client())||!ClientPlayNetworking.canSend(Wire.Up.TYPE))return;
            inventoryLocked=state.locked();
            if(blockInventory(ctx.client().screen))ctx.client().setScreen(null);
        });
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            reset(mc);
            var server=mc.getCurrentServer();
            if(!mc.hasSingleplayerServer()&&!mc.isLocalServer()&&(server==null||!server.isLan()))remote=handler;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->mc.execute(()->{
            // A delayed disconnect must not release a new session's textures.
            if(remote==handler)reset(mc);
        }));
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(!connected(mc)||!ClientPlayNetworking.canSend(Wire.Up.TYPE)){
                if(ready||inventoryLocked||attempts!=0){
                    var current=remote;
                    reset(mc);
                    if(current==mc.getConnection())remote=current;
                }
                while(actions.consumeClick()){}
                return;
            }
            if(ready)MusicPlayer.tick(mc);
            if(deferred && visible && mc.screen==null && !hud()) {
                deferred=false;
                mc.setScreen(new Panel());
            }
            if(!ready){
                if(delay==0){
                    send(Frames.OFFER);
                    delay=Frames.retryDelay(++attempts);
                }
                delay--;
            }
            if(waiting!=0&&System.nanoTime()-waiting>3_000_000_000L) {
                pendingBrowse="";
                if(retryAt==0){retryAt=System.nanoTime();send(Frames.RESET);}
            }
            if(rosterChanged){
                if(mc.screen instanceof Panel open&&open.charmEditor&&open.charmTab==0){
                    if(open.dragSlot<0&&open.dragPreset<0){open.refreshRoster();rosterChanged=false;}
                }else rosterChanged=false;
            }
            if(visible&&mc.screen instanceof Panel panel)panel.loadWindow();
            while(actions.consumeClick()) {
                if(ready&&mc.screen==null){
                    if(hud()&&!mc.options.keyShift.isDown()&&view().fields().stream().anyMatch(Standings::header)){
                        rankFrom=rankProgress();
                        rankChange=System.nanoTime();
                        rankOpen=!rankOpen;
                    }else mc.getConnection().sendCommand("sg");
                }
            }
        });
        HudElementRegistry.addLast(Identifier.parse("smallgame:overlay"),(g,partial)->{
            if(hud() && !(Minecraft.getInstance().screen instanceof Panel)) drawHud(g);
        });
    }

    private static void reset(Minecraft mc) {
        remote=null;
        MusicCache.clear();CharmSet.disconnect();rosterChanged=false;
        VoteImages.clear(mc);
        inventoryLocked=false;
        GameAudio.enter("");MusicPlayer.enter("");
        glyphs.clear();rankSource=null;rankRows=List.of();rankText.clear();
        GiftHat.wearing=false;GiftHat.others.clear();
        ready=false; serial=attempts=delay=0;
        clear(mc);
    }
    private static void clear(Minecraft mc) {
        auditOffset=auditMax=0;visible=false; deferred=false; waiting=0;retryAt=0;pendingBrowse=""; base=null;exitingCard=null; icons.clear();
        if(mc.screen instanceof Panel) mc.setScreen(null);
    }
    private static void send(byte[] bytes) {
        if(connected(Minecraft.getInstance())&&ClientPlayNetworking.canSend(Wire.Up.TYPE)) ClientPlayNetworking.send(new Wire.Up(bytes));
    }
    private static void request(int kind,String action) {
        if(base==null) return;
        try {
            send(Frames.request(kind,++serial,view().key(),action));
        } catch(IOException ex) {send(Frames.RESET);}
    }
    private static void receive(Minecraft mc,byte[] bytes) {
        if(!connected(mc)||attempts==0)return;
        if(Arrays.equals(bytes,Frames.ACCEPT)) {
            if(!ready&&!mc.hasSingleplayerServer()&&mc.getConnection()!=null){
                String conflict=FairPlay.conflict(FabricLoader.getInstance()::isModLoaded);
                if(!conflict.isEmpty()){
                    if(ClientPlayNetworking.canSend(Wire.Notice.TYPE))
                        ClientPlayNetworking.send(new Wire.Notice(FairPlay.mask(FabricLoader.getInstance()::isModLoaded)));
                    else mc.gui.getChat().addClientSystemMessage(Component.literal(FairPlay.warning(conflict)));
                }
            }
            if(!ready)org.slf4j.LoggerFactory.getLogger("smallgame").info("SmallGame handshake accepted");
            ready=true;return;
        }
        if(!ready) return;
        if(bytes.length>0&&bytes.length<=25&&bytes[0]==Frames.AUDIO_CONTEXT){
            String id=new String(bytes,1,bytes.length-1,java.nio.charset.StandardCharsets.US_ASCII);
            if(id.isEmpty()||id.matches("[a-z][a-z0-9_]{0,23}"))GameAudio.enter(id);
            return;
        }
        if(Arrays.equals(bytes,Frames.ERASE)) {clear(mc);return;}
        try {
            var next=Frames.decode(base,bytes);
            var v=next.view();
            boolean wasHud=hud();
            boolean actionAnswered=waiting!=0&&(base==null||!view().key().equals(v.key()));
            boolean navigation=base==null||!view().page().equals(v.page())||!view().title().equals(v.title());
            if(!wasHud||!"hud".equals(v.page())){auditOffset=auditMax=0;auditWheel=0;}
            if(navigation){rankOpen=false;rankFrom=0;rankChange=0;}
            boolean pageChange=navigation||!view().key().equals(v.key());
            boolean statsPage=switch(v.page()){case "profile","history","points","playtime"->true;default->false;};
            boolean statsChange=statsPage&&base!=null&&!view().fields().equals(v.fields());
            boolean rebuild=navigation || statsChange || (v.page().equals("lobby")&&!view().fields().equals(v.fields())) || (v.page().equals("occupied")&&!view().fields().equals(v.fields())) || !view().buttons().equals(v.buttons()) || view().fields().size()!=v.fields().size();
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
            if(rebuild&&base!=null&&mc.screen instanceof Panel current)current.transition(view(),v);
            base=next; visible=true;
            if(actionAnswered){
                waiting=0;retryAt=0;
                String queued=pendingBrowse;pendingBrowse="";
                if(!hud()&&!queued.isEmpty()&&Frames.permits(v,queued)&&mc.screen instanceof Panel panel)
                    panel.choose(queued);
            }
            deferred=false;
            if(hud()) {
                if((!wasHud || actionAnswered) && mc.screen instanceof Panel) mc.setScreen(null);
                else if(rebuild && mc.screen instanceof Panel p) p.update(navigation);
            } else if(mc.screen instanceof Panel p) {
                if(rebuild) p.update(navigation||statsChange&&!p.integrated);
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
    private static final class Glyphs {
        final net.minecraft.util.FormattedCharSequence line;
        final int width;
        int wrapWidth=-1,fitWidth=-1;
        String fit;
        List<net.minecraft.util.FormattedCharSequence> lines;
        Glyphs(String text){
            line=Component.literal(text).getVisualOrderText();
            width=Minecraft.getInstance().font.width(line);
        }
    }
    // Client thread only. Keep changing scores bounded and discard text on language reload.
    private static final Map<String,Glyphs> glyphs=new LinkedHashMap<>(256,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Glyphs> entry){return size()>384;}
    };
    private static net.minecraft.locale.Language language;
    private static void checkFont(){
        var current=net.minecraft.locale.Language.getInstance();
        if(current!=language){language=current;glyphs.clear();}
    }
    private static Glyphs glyph(String s){return glyphs.computeIfAbsent(s,Glyphs::new);}
    private static int pixels(String s){return glyph(s).width;}
    private static String fit(String text,int width){
        var g=glyph(text);
        if(g.width<=width)return text;
        if(g.fitWidth!=width||g.fit==null){
            g.fitWidth=width;
            g.fit=Minecraft.getInstance().font.plainSubstrByWidth(text,Math.max(0,width-pixels("…")))+"…";
        }
        return g.fit;
    }
    private static List<net.minecraft.util.FormattedCharSequence> wrapped(String text,int width){
        var g=glyph(text);
        if(g.wrapWidth!=width){
            g.wrapWidth=width;
            g.lines=Minecraft.getInstance().font.split(Component.literal(text),units(width));
        }
        return g.lines;
    }
    private static int units(int pixels){return Math.max(1,pixels);}
    private static void small(GuiGraphicsExtractor g,String s,int x,int y,int color){
        small(g,glyph(s).line,x,y,color);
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
        String fit=fit(text,room);
        float left=PanelMetrics.center(x,w,pixels(fit),guiScale());
        float top=PanelMetrics.center(y,h,font.lineHeight-1,guiScale());
        textAt(g,glyph(fit).line,left,top,color);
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
    // Shared stepped corners for the panel and its controls.
    static void card(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        // Steps are whole GUI pixels so they scale with the item sprites.
        int size=Math.min(w,h);
        if(size<4){g.fill(x,y,x+w,y+h,color);return;}
        int cut=size>=32?3:1;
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
        String fit=fit(text,width);
        small(g,fit,x,y,color);
    }
    private static long elapsedSecond=-1;
    private static String elapsedLabel="";
    private static void header(GuiGraphicsExtractor g,int x,int y,int w,boolean winter) {
        var v=view();
        int edge=blend(GOLD,MINT,ease(changed,650));
        WinterPanel.strip(g,x,y,w,22,HEADER,winter?-1:UiLayout.tint(Part.TOP,-1),winter?PanelPrefs.Part.TOP:PanelPrefs.Part.HUD);
        int inset=0;
        for(var b:v.buttons())if(b.action().equals("back")){inset=64;break;}
        String heading=switch(v.page()){
            case "room","detail"->roomTitle(v.title(),false);
            default->v.title();
        };
        boolean timed=v.deadline()>0||v.started()>0;
        int padding=Math.max(inset+6,timed?48:6);
        if(winter&&PanelPrefs.Part.TOP.skin()!=PanelSkin.CLASSIC){
            padding=Math.max(padding,timed?70:27);
            WinterPanel.ornaments(g,x,y,w,inset==0,timed);
        }
        if(!winter&&PanelPrefs.Part.HUD.newYear()){
            Festival.lantern(g,x+4,y+3);
            Festival.knot(g,x+w-(timed?62:16),y+6);
            padding=Math.max(padding,timed?64:21);
        }
        if(!winter&&PanelPrefs.Part.HUD.winter()){
            WinterPanel.badge(g,x+4,y+4,-1);
            WinterPanel.twig(g,x+w-(timed?62:19),y+6,-1);
            padding=Math.max(padding,timed?64:21);
        }
        int space=w-2*padding;
        centered(g,heading,x+(w-space)/2,y,space,20,TEXT);
        if(v.deadline()>0) {
            long left=Math.max(0,v.deadline()-now());
            label(g,((left+19)/20)+" 秒",x+w-45,y+6,42,left<=60?GOLD:MINT);
            timerLine(g,x+2,y+20,w-4,2,left,edge);
        }else if(v.started()>0){
            long seconds=Math.max(0,now()-v.started())/20;
            if(elapsedSecond!=seconds){
                elapsedSecond=seconds;
                elapsedLabel=String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
            }
            small(g,elapsedLabel,x+w-6-pixels(elapsedLabel),y+6,MINT);
        }
    }
    /** Decorate only the preparing room's vanilla bar, without replacing its deadline or label. */
    public static void winterCountdown(GuiGraphicsExtractor g,int x,int y,net.minecraft.world.BossEvent event){
        if(PanelPrefs.Part.TIMER.skin()==PanelSkin.CLASSIC||!hud()||view().fields().isEmpty()||!"sg_ready".equals(view().fields().getFirst().id()))return;
        String title=event.getName().getString();
        if(!title.equals("正在确认场地")&&!title.startsWith("开局倒计时  ")&&!title.startsWith("地图投票  "))return;
        WinterPanel.ribbon(g,x,y,182,5,Math.round(event.getProgress()*182));
        if(PanelPrefs.Part.TIMER.newYear()){Festival.knot(g,x-12,y-2);Festival.knot(g,x+185,y-2);return;}
        WinterPanel.twig(g,x-15,y-1,-1);
        WinterPanel.twig(g,x+183,y-1,-1);
    }
    private static void timerLine(GuiGraphicsExtractor g,int x,int y,int width,int height,long left,int color){
        float opening=ease(timerOpened,260);
        int length=PanelMetrics.progress(width,left,timerSpan,opening);
        int track=Math.round(width*opening);
        if(track>0)WinterPanel.ribbon(g,x,y,track,height,length);
        if(length>1)g.fill(x+length-1,y,x+length,y+height,color);
    }
    private static boolean readyView(View v){
        if(v.fields().isEmpty())return false;
        String id=v.fields().getFirst().id();
        return id.equals("sg_ready")||id.equals("sg_hall")||id.equals("sg_hub");
    }
    private static int fade(int color,float alpha){
        return (color&0xffffff)|(Math.round((color>>>24)*alpha)<<24);
    }
    private static String roomTitle(String title,boolean footer){
        int split=title.lastIndexOf(" · ");
        if(split<0)return footer?"":title;
        return footer?title.substring(split+3):title.substring(0,split);
    }
    private static void layoutHud(GuiGraphicsExtractor g,Part part,int x,int y,int w,int h){
        if(UiLayout.get(part).equals(UiLayout.DEFAULT))return;
        UiLayout.fit(part,new Box(x,y,w,Math.max(1,h)),new Box(0,0,canvasWidth(),canvasHeight()-36)).apply(g);
    }
    private static void readyCard(GuiGraphicsExtractor g,View snapshot,float exit){
        var fields=snapshot.fields();
        if(!fields.isEmpty()&&fields.getFirst().id().equals("sg_ready")){
            for(var setting:fields)if(setting.id().equals("sg:config")){
                int breadth=Math.min(176,canvasWidth()/2-6);
                var lines=wrapped(setting.value(),breadth-10);
                card(g,4,22,breadth,19+11*lines.size(),0xde112536);
                label(g,setting.label(),9,26,breadth-10,GOLD);
                int yLine=38;
                for(var line:lines){small(g,line,9,yLine,TEXT);yLine+=11;}
            }
            fields=fields.stream().filter(q->!q.id().equals("sg:config")).toList();
        }
        float opacity=1-exit;
        if(opacity<.03f)return;
        var font=Minecraft.getInstance().font;
        int width=snapshot==recap?Math.min(158,canvasWidth()/2-8):PanelMetrics.sidebarWidth(canvasWidth());
        int height=26;
        for(var f:fields){

            boolean below=PanelMetrics.wrapValue(pixels(f.label()),pixels(f.value()),width);
            height+=13+(below?11*wrapped(f.value(),width-14).size():0);
        }
        int x=canvasWidth()-width-5+Math.round((width+6)*exit);
        int y=Math.max(20,(canvasHeight()-height)/2);
        g.pose().pushMatrix();
        try{
            layoutHud(g,Part.CARD,canvasWidth()-width-5,y,width,height);
            fitRight(g,x+width,y,Math.min(1f,(canvasHeight()-y-24)/(float)height));
            readyFields(g,snapshot,opacity,x,y,width,height);
            if(exit==0)WinterPanel.snow(g,x,y,width,height,(System.nanoTime()-opened)*1e-9,true);
        }finally{g.pose().popMatrix();}
    }
    private static void readyFields(GuiGraphicsExtractor g,View snapshot,float opacity,int x,int y,int width,int height){
        var fields=snapshot.fields();
        if(!fields.isEmpty()&&fields.getFirst().id().equals("sg_ready"))fields=fields.stream().filter(q->!q.id().equals("sg:config")).toList();
        var font=Minecraft.getInstance().font;
        card(g,x,y,width,height,UiLayout.tint(Part.CARD,fade(PanelPrefs.Part.HUD.newYear()?0xf6101932:PanelPrefs.Part.HUD.winter()?0xf60d2029:0xf6101d2c,opacity)));
        WinterPanel.backgroundTint(g,x+1,y+1,width-2,height-2,fade(0xadffffff,opacity),PanelPrefs.Part.HUD);
        WinterPanel.strip(g,x+2,y+2,width-4,18,HEADER,UiLayout.tint(Part.CARD,fade(0xffffffff,opacity)),PanelPrefs.Part.HUD);
        WinterPanel.frost(g,x+1,y,width-2,fade(0xffffffff,opacity));
        if(PanelPrefs.Part.HUD.newYear())Festival.lantern(g,x+5,y+3);
        if(PanelPrefs.Part.HUD.winter())WinterPanel.badge(g,x+5,y+5,fade(0xffffffff,opacity));
        g.fill(x+6,y+20,x+width-6,y+21,fade(0xffc99d52,opacity));
        String heading=snapshot.title();
        int inset=PanelPrefs.Part.HUD.skin()!=PanelSkin.CLASSIC?21:7;
        label(g,heading,x+inset,y+7,width-inset-4,fade(GOLD,opacity));
        int top=y+24;
        for(var f:fields){

            label(g,f.label(),x+7,top,width-14,fade(0xff92dbbd,opacity));
            int color=fade(f.id().equals("sg_ready")?MINT:TEXT,opacity);
            if(PanelMetrics.wrapValue(pixels(f.label()),pixels(f.value()),width)){
                for(var line:wrapped(f.value(),width-14))
                    small(g,line,x+7,top+=11,color);
            }else small(g,f.value(),x+width-7-pixels(f.value()),top,color);
            top+=13;
        }
    }
    private static void drawHud(GuiGraphicsExtractor g) {
        checkFont();
        g.pose().pushMatrix();
        g.pose().scale(zoom(),zoom());
        float slide=1-ease(opened,230);
        g.pose().translate(0,PanelMetrics.snap(-slide*6,guiScale()));
        try{drawHudContent(g);}finally{g.pose().popMatrix();}
    }
    private record RankText(String number,String name,UUID id,int row,int from){}
    private static View rankSource;
    private static boolean rankOpen;
    private static long rankChange;
    private static float rankFrom;
    private static float rankProgress(){
        float t=Math.clamp((System.nanoTime()-rankChange)/260_000_000f,0f,1f);
        return rankFrom+((rankOpen?1f:0f)-rankFrom)*t*t*(3-2*t);
    }
    private static int rankSlots;
    private static long rankAt;
    private static List<Field> rankRows=List.of();
    private static final Map<Field,RankText> rankText=new IdentityHashMap<>();
    private static List<Field> ranked(int slots){
        if(rankSource==view()&&slots==rankSlots)return rankRows;
        var old=new HashMap<UUID,Integer>();
        for(var row:rankText.values())if(row.id!=null)old.put(row.id,row.row);
        rankText.clear();
        rankSource=view();rankSlots=slots;rankAt=System.nanoTime();
        rankRows=Standings.visible(view().fields(),slots);
        for(int i=0;i<rankRows.size();i++){
            var f=rankRows.get(i);int cut=f.label().indexOf(' ');
            if(Standings.header(f)||cut<0)continue;
            var id=Standings.player(f);
            rankText.put(f,new RankText(f.label().substring(0,cut),f.label().substring(cut+1),id,i,old.getOrDefault(id,i)));
        }
        return rankRows;
    }
    private static void rankRow(GuiGraphicsExtractor g,Field f,int x,int y,int width){
        var movement=rankText.get(f);
        if(movement!=null&&movement.from!=movement.row)
            y+=Math.round(15*(movement.from-movement.row)*(1-Panel.motion(rankAt,170)));
        boolean header=Standings.header(f);
        int color=header?GOLD:Standings.self(f)?MINT:TEXT;
        int podium=f.label().startsWith("#1 ")?0xee805412:f.label().startsWith("#2 ")?0xee465e75:f.label().startsWith("#3 ")?0xee75412e:0;
        WinterPanel.strip(g,x,y,width,14,header?HEADER:Standings.self(f)?PRIMARY:RANK,UiLayout.tint(Part.RIGHT,0xedffffff),PanelPrefs.Part.HUD);
        if(podium!=0)card(g,x+1,y+1,width-2,12,UiLayout.tint(Part.RIGHT,podium));
        if(header&&PanelPrefs.Part.HUD.newYear())Festival.knot(g,x+3,y+3);
        if(header&&PanelPrefs.Part.HUD.winter())WinterPanel.twig(g,x+3,y+3,-1);
        int scoreWidth=Math.min(width/2,pixels(f.value()));
        int edge=x+width-5-scoreWidth;
        label(g,f.value(),edge,y+3,scoreWidth,color);
        var cached=rankText.get(f);
        if(header||cached==null){
            int pad=header?20:5;
            label(g,f.label(),x+pad,y+3,edge-x-pad-3,color);
            return;
        }
        String name=cached.name;
        label(g,cached.number,x+4,y+3,22,color);
        var connection=Minecraft.getInstance().getConnection();
        var id=cached.id;
        var info=connection==null||id==null?null:connection.getPlayerInfo(id);
        var skin=info==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin():info.getSkin();
        if(id!=null)net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,skin,x+27,y+2,10);
        int available=edge-x-44;
        if(available<=0)return;
        var font=Minecraft.getInstance().font;
        var line=glyph(name).line;
        float normal=1f;
        float size=PanelMetrics.nameScale(normal,font.width(line),available);
        textAt(g,line,x+41,y+4+(normal-size)*font.lineHeight/2,color,size);
    }
    private static View recapSource,recap;
    private static View compactRecap(View v){
        if(recapSource==v)return recap;
        recapSource=v;recap=null;
        var fields=v.fields();
        if(fields.size()!=4||!fields.get(0).id().equals("rank")||!fields.get(1).id().equals("score")
            ||!fields.get(2).id().equals("next")||!fields.get(3).id().equals("bar"))return null;
        var next=fields.get(2);
        int cut=next.value().indexOf(" · ");
        var timer=new Field("next",next.label(),cut<0?next.value():next.value().substring(0,cut),"");
        return recap=new View(v.key(),v.page(),v.title(),List.of(fields.get(0),fields.get(1),timer),List.of(),v.now(),0,0);
    }
    private static void drawHudContent(GuiGraphicsExtractor g) {
        var result=compactRecap(view());
        if(result!=null||readyView(view())){
            readyCard(g,result==null?view():result,1-ease(opened,210));
            long left=view().deadline()-now();
            if(left>0){
                String label=result==null?"开局倒计时":"返回准备区";
                for(var field:view().fields()){
                    if(field.id().equals("buffer"))label="续局等候";
                    if(field.id().equals("sg:voteclock"))label="地图投票";
                }
                int x=(canvasWidth()-182)/2;
                g.pose().pushMatrix();
                try{
                    layoutHud(g,Part.CLOCK,x,0,182,19);
                    WinterPanel.strip(g,x,0,182,15,HEADER,UiLayout.tint(Part.CLOCK,-1),PanelPrefs.Part.TIMER);
                    centered(g,label+"  "+((left+19)/20)+" 秒",x,2,182,10,left<=60?GOLD:TEXT);
                    timerLine(g,x,14,182,5,left,left<=60?GOLD:MINT);
                    if(PanelPrefs.Part.TIMER.newYear()){Festival.lantern(g,x+2,0);Festival.lantern(g,x+167,0);}
                    else if(PanelPrefs.Part.TIMER.winter()){
                        WinterPanel.twig(g,x+3,3,1);WinterPanel.twig(g,x+178,3,-1);
                    }
                }finally{g.pose().popMatrix();}
            }
            return;
        }
        int w=Math.min(220,canvasWidth()-16);
        int center=(canvasWidth()-w)/2;
        g.pose().pushMatrix();layoutHud(g,Part.TOP,center,5,w,55);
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
            WinterPanel.strip(g,center,28,w,wrap?31:17,INFO,UiLayout.tint(Part.TOP,-1),PanelPrefs.Part.TIMER);
            label(g,countdown,center+8,32,w-16,MINT);
            if(wrap)label(g,notice,center+8,46,w-16,GOLD);
            else if(!notice.isEmpty())label(g,notice,center+offset,32,w-offset-6,GOLD);
            top=wrap?63:49;
        }
        g.pose().popMatrix();
        int rowW=Math.min(165,canvasWidth()/2-25);
        if(rowW<32) return;
        int leftY=top;
        int bottom=canvasHeight()-48;
        int rightCount=0;
        for(var f:view().fields()){
            if(Standings.contains(f)||"left".equals(f.region()))continue;
            if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
            rightCount++;
        }
        boolean hint=!view().buttons().isEmpty();
        var ranks=ranked(33);
        int baseRows=Math.min(ranks.size(),1+Standings.DEFAULT_ROWS);
        float extra=ranks.isEmpty()?0:rankProgress()*(ranks.size()-baseRows+1);
        int visibleRows=baseRows+(int)Math.ceil(extra);
        var rail=PanelMetrics.rail(canvasHeight(),top,bottom,rightCount,hint,visibleRows);
        g.pose().pushMatrix();
        if(!UiLayout.get(Part.LEFT).equals(UiLayout.DEFAULT)){
            int lines=0;
            for(var item:view().fields())if("left".equals(item.region()))lines++;
            layoutHud(g,Part.LEFT,5,leftY,rowW,Math.min(bottom-leftY,lines*21));
        }
        leftY=drawAudit(g,leftY,bottom,rowW);
        for(var f:view().fields()){
            if(!"left".equals(f.region())||Standings.contains(f)||f.id().startsWith("sg:audit"))continue;
            if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
            if(leftY+21>bottom)break;
            hudField(g,f,5,leftY,rowW,21);
            leftY+=21;
        }
        g.pose().popMatrix();
        g.pose().pushMatrix();
        try{
            boolean live=!ranks.isEmpty()&&!view().fields().isEmpty()&&view().fields().getFirst().id().equals("alive");
            int rightY=rail.y();
            if(live){
                int used=rightCount*rail.step()+visibleRows*15+(hint?14:0);
                rightY=Math.clamp((canvasHeight()-used)/2,top,Math.max(top,bottom-used));
            }
            int rightW=ranks.isEmpty()?rowW:PanelMetrics.rankWidth(rowW);
            int rightX=canvasWidth()-rightW-5;
            layoutHud(g,Part.RIGHT,rightX,rightY,rightW,Math.round((rightCount*rail.step()+visibleRows*15+20)*rail.fit()));
            fitRight(g,rightX+rightW,rightY,rail.fit());
            for(var f:view().fields()){
                if(Standings.contains(f)||"left".equals(f.region()))continue;
                if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
                hudField(g,f,rightX,rightY,rightW,rail.step());
                rightY+=rail.step();
            }
            if(hint&&!live)label(g,"["+actions.getTranslatedKeyMessage().getString()+(ranks.isEmpty()?"] 操作":"] 排名 · Shift+同键 操作"),rightX+3,rightY+2,rightW-3,MINT);
            int rankY=live?rightY:rail.ranking();
            for(int i=0;i<visibleRows;i++){
                float part=Math.min(1f,baseRows+extra-i);
                if(part<1){
                    g.pose().pushMatrix();
                    g.pose().translate(0,rankY).scale(1,part).translate(0,-rankY);
                }
                if(i<ranks.size()){
                    int index=i,slide=0;
                    if(i>=4&&extra==0&&ranks.size()>baseRows){
                        long ms=System.nanoTime()/1_000_000;
                        index=4+(int)((i-4+(ms/3500)*(baseRows-4))%(ranks.size()-4));
                        slide=(int)(20*Math.pow(Math.max(0,1-(ms%3500)/270.0),2));
                    }
                    rankRow(g,ranks.get(index),rightX+slide,rankY,rightW);
                }
                else label(g,"共 "+(ranks.size()-1)+" 项 · 再按收起",rightX+4,rankY+2,rightW-5,MINT);
                if(part<1)g.pose().popMatrix();
                rankY+=15;
            }
            if(hint&&live)label(g,"["+actions.getTranslatedKeyMessage().getString()+(ranks.isEmpty()?"] 操作":"] 排名 · Shift+同键 操作"),rightX+3,rankY+2,rightW-3,MINT);
        }finally{g.pose().popMatrix();}
    }
    private static void fitRight(GuiGraphicsExtractor g,int edge,int top,float fit){
        if(fit<1)g.pose().translate(edge,top).scale(fit,fit).translate(-edge,-top);
    }
    private static int auditOffset,auditMax;
    private static double auditWheel;
    public static boolean scrollAudit(double dy){
        var mc=Minecraft.getInstance();
        if(dy==0||!hud()||mc.screen!=null||mc.options.hideGui||auditMax==0)return false;
        if(!com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc.getWindow(),org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT))return false;
        auditWheel-=dy;
        int step=(int)auditWheel;
        auditWheel-=step;
        auditOffset=Math.clamp(auditOffset+step,0,auditMax);
        return true;
    }
    private static int auditHeight(Field f,int space){
        if(pixels(f.label())+pixels(f.value())+6<=space)return 15;
        return 4+11*(wrapped(f.label(),space).size()+wrapped(f.value(),space).size());
    }
    private static int drawAudit(GuiGraphicsExtractor g,int top,int bottom,int width){
        int total=0,reserve=0;
        for(var f:view().fields()){
            if(f.id().startsWith("sg:audit:"))total++;
            else if("left".equals(f.region())&&!f.id().equals("sg:audit"))reserve+=21;
        }
        if(total==0){auditOffset=auditMax=0;auditWheel=0;return top;}
        int available=bottom-top-Math.min(reserve,Math.max(0,bottom-top-60));
        if(available<42){auditMax=0;return top;}
        int cap=Math.min(available-16,168),space=width-12;
        int index=0,used=0,shown=0;
        auditOffset=Math.clamp(auditOffset,0,total-1);
        int tail=0,lastStart=total;
        for(var f:view().fields().reversed()){
            if(!f.id().startsWith("sg:audit:"))continue;
            int h=auditHeight(f,space);
            if(tail>0&&tail+h>cap)break;
            lastStart--;tail+=h;
        }
        auditMax=lastStart;
        auditOffset=Math.min(auditOffset,auditMax);
        for(var f:view().fields()){
            if(!f.id().startsWith("sg:audit:")||index++<auditOffset)continue;
            int height=auditHeight(f,space);
            if(shown>0&&used+height>cap)break;
            var names=wrapped(f.label(),space);
            var notes=wrapped(f.value(),space);
            boolean single=height==15;
            int y=top+16+used;
            WinterPanel.strip(g,5,y,width,height-1,INFO,UiLayout.tint(Part.LEFT,0xeaffffff),PanelPrefs.Part.HUD);
            int color=f.value().startsWith("待核实")||f.value().startsWith("模组")?GOLD:MINT;
            if(single){
                small(g,f.label(),10,y+2,TEXT);
                small(g,f.value(),width-pixels(f.value()),y+2,color);
            }else{
                int line=y+1;
                for(var name:names){small(g,name,10,line,TEXT);line+=11;}
                for(var note:notes){small(g,note,10,line,color);line+=11;}
            }
            used+=height;shown++;
        }
        WinterPanel.strip(g,5,top,width,15,SELECTED,UiLayout.tint(Part.LEFT,-1),PanelPrefs.Part.HUD);
        String title="公平监测 · 仅供核实 "+(auditOffset+1)+"–"+(auditOffset+shown)+"/"+total+(auditMax>0?" 左Alt+滚轮":"");
        textAt(g,glyph(title).line,9,top+3,MINT,Math.min(1f,(width-8f)/Math.max(1,pixels(title))));
        if(auditMax>0){
            int x=width+2;
            g.fill(x,top+16+used*auditOffset/total,x+2,top+16+used*(auditOffset+shown)/total,MINT);
        }
        return top+16+used;
    }
    private static void hudField(GuiGraphicsExtractor g,Field f,int x,int y,int width,int step){
        WinterPanel.strip(g,x,y,width,step-1,f.id().equals("alive")?SELECTED:INFO,UiLayout.tint("left".equals(f.region())?Part.LEFT:Part.RIGHT,0xeaffffff),PanelPrefs.Part.HUD);
        g.fill(x+2,y+3,x+3,y+step-4,f.id().equals("alive")?GOLD:MINT);
        boolean showIcon=step>=18&&!f.icon().isBlank();
        if(showIcon)icon(g,f.icon(),x+3,y+(step-17)/2);
        int pad=showIcon?23:6,space=width-pad-4;
        String data=value(f),text=f.label()+"  "+data;
        if(pixels(text)>space&&!data.isBlank())text=data;
        label(g,text,x+pad,y+(step-11)/2,space,TEXT);
    }

    private static final class Panel extends Screen {
        private final long opened=System.nanoTime();
        private final WinterCharms ornaments=new WinterCharms();
        private int x,y,w,h,rows,offset,buttonPage,capacity,columns;
        Panel(){super(Component.literal(view().title()));}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose() {
            if(moving){moving=false;if(dirty)saveLayout();}
            ornaments.release();
            if(!hud() && visible) {
                request(Frames.CLOSED,"");
                visible=false; waiting=0;retryAt=0;pendingBrowse="";
            }
            super.onClose();
        }
        void update(boolean reset) {
            if(reset) {
                shown=System.nanoTime();
                Arrays.fill(heat,0);
                clicked=0;offset=0;buttonPage=0;wheelAt=0;listScroll.reset();}
            rebuildWidgets();
        }
        private void button(String title,int bx,int by,int bw,Runnable action) {
            controls.add(new Control(bx,by,bw,20,title,action,-2,null));
        }
        private void choose(String action){
            if(!visible)return;
            if(waiting!=0){
                if(action.equals("back")||action.startsWith("occupied "))pendingBrowse=action;
                if(retryAt!=0){retryAt=System.nanoTime();send(Frames.RESET);}
                return;
            }
            waiting=System.nanoTime();retryAt=0;pendingBrowse="";
            request(Frames.ACTION,action);
        }
        private boolean directory;
        private int voteFirst;
        private long voteDeadline;
        private boolean voteBack(){return view().deadline()==0&&Frames.permits(view(),"room");}
        private int voteHeight(){return h-36-(voteBack()?24:0);}
        private int voteRows(){return Math.max(1,Math.min(3,voteHeight()/55));}
        private int voteStep(){return voteHeight()/voteRows();}
        private int voteAt(double sx,double sy){
            if(sx<x+11||sx>=x+w-17||sy<y+29)return -1;
            int n=(int)(sy-y-29)/voteStep();
            return n<voteRows()&&voteFirst+n<view().fields().size()&&(sy-y-29)%voteStep()<voteStep()-4?voteFirst+n:-1;
        }
        private boolean allowedVote(String id){
            return view().buttons().stream().anyMatch(b->b.action().equals("vote "+id));
        }
        private void drawVote(GuiGraphicsExtractor g,int mx,int my){
            if(voteBack()){
                int top=y+h-28;
                card(g,x+11,top,w-28,20,mx>=x+11&&mx<x+w-17&&my>=top&&my<top+20?0xff27536a:0xdb132b40);
                centered(g,tr("返回准备房间 · 第 3 格地图可改选","Back to room · Slot 3 to change map"),x+11,top,w-28,20,MINT);
            }
            int step=voteStep(),count=view().fields().size(),hover=voteAt(mx,my);
            for(int n=0;n<voteRows()&&voteFirst+n<count;n++){
                int index=voteFirst+n,top=y+29+n*step;
                var f=view().fields().get(index);
                String id=f.id().substring(4);
                boolean enabled=allowedVote(id),selected=f.value().startsWith("已选择");
                int height=step-4,ih=7*Math.max(1,(height-6)/7),iw=ih*10/7;
                card(g,x+11,top,w-28,height,selected?0xff175348:hover==index&&enabled?0xff27536a:0xdb132b40);
                card(g,x+14,top+4,2,height-8,selected?MINT:enabled?GOLD:0xff687381);
                if(!VoteImages.draw(g,id,x+21,top+(height-ih)/2,iw,ih))icon(g,"minecraft:map",x+13+iw/2,top+height/2-8);
                int left=x+27+iw,span=w-50-iw;
                centered(g,f.label(),left,top+height/2-18,span,17,enabled?TEXT:0xffacb4c0);
                centered(g,f.value(),left,top+height/2+2,span,15,!enabled?0xffff9898:selected?MINT:GOLD);
                if(hover==index)tooltip(f.label()+" · "+f.value(),mx,my);
            }
            if(count>voteRows()){
                int track=step*voteRows()-4,thumb=track*voteRows()/count;
                card(g,x+w-12,y+29,4,track,0x88496071);
                card(g,x+w-12,y+29+(track-thumb)*voteFirst/(count-voteRows()),4,thumb,MINT);
            }
        }
        private final List<Control> controls=new ArrayList<>();
        private int focus=-1;
        private long clicked,lastPaint,shown=System.nanoTime();
        private int hitX,hitY;
        private float[] heat=new float[24];
        private record Tip(String text,int x,int y){}
        private static Tip pendingTip;
        private static void tooltip(String text,int x,int y){pendingTip=new Tip(text,x,y);}
        private void drawTip(GuiGraphicsExtractor g){
            var tip=pendingTip;
            if(tip==null)return;
            int width=canvasWidth(),height=canvasHeight();
            var lines=wrapped(tip.text(),Math.min(182,width-20));
            int tw=10;
            for(var line:lines)tw=Math.max(tw,10+font.width(line));
            int gap=font.lineHeight+2;
            int th=lines.size()*gap+7;
            int left=Math.clamp(tip.x()+tw+10<=width?tip.x()+8:tip.x()-tw-6,2,Math.max(2,width-tw-2));
            int top=Math.clamp(tip.y()-th-5,2,Math.max(2,height-th-2));
            g.nextStratum();
            card(g,left,top,tw,th,0xffc39850);
            WinterPanel.strip(g,left+1,top+1,tw-2,th-2,TOOLTIP,-1,PanelPrefs.Part.TIPS);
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
                if(index==-5){
                    WinterPanel.strip(g,x,y,w,h,hover?HOVER:ROW);
                    if(PlayerPresets.pending(text)){
                        centered(g,"?",x,y+4,w,22,GOLD);
                        centered(g,text,x,y+30,w,14,MUTED);
                        if(hover)tooltip(text+" · 正版 ID 待核对",mx,my);
                        return;
                    }
                    mini(g,CharmSet.choice(text),x+w/2,y+16,.8f);
                    centered(g,text,x,y+30,w,14,hover?GOLD:TEXT);
                    if(hover)tooltip("添加 "+text,mx,my);
                    return;
                }
                if(index==-6){
                    if(!(Minecraft.getInstance().screen instanceof Panel panel))return;
                    WinterPanel.strip(g,x,y,w,h,panel.typing?SELECTED:ROW);
                    String value=panel.playerId;
                    if(panel.typing&&System.nanoTime()/500000000L%2==0)value+="|";
                    label(g,value.isEmpty()?panel.tr("输入正版 ID","Java ID"):value,x+5,cy-4,w-10,panel.typing?MINT:MUTED);
                    return;
                }
                if(index==-4){
                    WinterPanel.strip(g,x,y,w,h,tile.action().equals("fast")?PRIMARY:BUTTON,UiLayout.tint(tile.action().equals("fast")?Part.FAST:Part.NAV,-1),PanelPrefs.Part.NAV);
                    var self=Minecraft.getInstance().player;
                    if(tile.action().equals("profile")&&self!=null)
                        net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,self.getSkin(),x+6,cy-6,12);
                    else icon(g,tile.icon(),x+4,cy-8);
                    centered(g,text,x+20,y,w-20,h,hover?GOLD:TEXT);
                    if(hover&&pixels(text)>w-27)tooltip(text,mx,my);
                    return;
                }
                if(index==-3){
                    WinterPanel.strip(g,x,y,w,h,hover?HOVER:BUTTON);
                    int cx=x+w/2;
                    g.fill(cx-2,cy-4,cx+3,cy-3,MINT);
                    g.fill(cx-2,cy+4,cx+3,cy+5,MINT);
                    g.fill(cx-4,cy-2,cx-3,cy+3,MINT);
                    g.fill(cx+4,cy,cx+5,cy+3,MINT);
                    g.fill(cx-3,cy-3,cx-2,cy-2,MINT);
                    g.fill(cx-3,cy+3,cx-2,cy+4,MINT);
                    g.fill(cx+3,cy+3,cx+4,cy+4,MINT);
                    g.fill(cx+1,cy-4,cx+4,cy-3,MINT);
                    g.fill(cx+3,cy-6,cx+4,cy-3,MINT);
                    if(hover)tooltip("刷新当前页",mx,my);
                    return;
                }
                if(index==-8){
                    WinterPanel.strip(g,x,y,w,h,hover?HOVER:BUTTON,-1,PanelPrefs.Part.FILTER);
                    for(int k=0;k<3;k++){
                        int yy=cy-5+k*4;
                        if(PanelPrefs.compact){
                            for(int j=0;j<3;j++)g.fill(x+4+j*4,yy,x+7+j*4,yy+3,hover?GOLD:TEXT);
                        }else{
                            g.fill(x+4,yy,x+6,yy+2,MINT);g.fill(x+8,yy,x+16,yy+2,hover?GOLD:TEXT);
                        }
                    }
                    if(hover)tooltip("切换到"+text+"视图",mx,my);
                    return;
                }
                if(index<=-10){
                    boolean active=Minecraft.getInstance().screen instanceof Panel current&&current.genre==-10-index;
                    centered(g,text,x,y,w,h,active?GOLD:hover?TEXT:MUTED);
                    if(active)g.fill(x+w/2-8,y+h-2,x+w/2+8,y+h-1,GOLD);
                    return;
                }
                if(index==-2){
                    boolean primary=text.startsWith("◆")||text.equals("一键快配")||text.equals("快速开始")||text.equals("进入大厅")||text.equals("准备")||text.startsWith("确认")||text.equals("继续");
                    boolean danger=!primary&&(text.contains("离开")||text.contains("退出")||text.equals("取消"));
                    WinterPanel.strip(g,x,y,w,h,danger?DANGER:primary?PRIMARY:BUTTON,text.startsWith("←")||text.startsWith("‹ ")?UiLayout.tint(Part.BACK,-1):-1,tile==null?PanelPrefs.Part.BUTTON:tile.action().startsWith("filter ")?PanelPrefs.Part.FILTER:
                        tile.action().equals("lobby")?PanelPrefs.Part.HOME:PanelPrefs.Part.DECISION);
                    centered(g,text,x,y,w,h,primary||hover?TEXT:danger?0xffffb2ac:0xffd5e6f1);
                    if(hover&&pixels(text)>w-6)tooltip(text,mx,my);
                    return;
                }
                boolean active=action!=null;
                var option=tile;
                WinterPanel.strip(g,x,y,w,h,hover&&active?HOVER:ROW);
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
        private final int[] input=new int[3];
        private String limitAction(int which,int n){
            if(which==2)return "host interval "+n;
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
                    limits=new int[]{Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),0};
                    int half=infoW/2;
                    stepper(0,x+22,top,half-16);
                    stepper(1,x+22+half,top,half-16);
                }
                if(b.action().startsWith("mode ")&&cycle==null)cycle=b;
                if(b.action().startsWith("pvp "))pvp=b;
                if(b.action().startsWith("species "))profile=b;
            }
            if(limits!=null&&view().buttons().stream().anyMatch(b->b.action().startsWith("host interval "))){
                limits[2]=view().fields().stream().filter(q->q.id().equals("interval")).mapToInt(q->Integer.parseInt(q.value())).findFirst().orElse(5);
                stepper(2,left,top+63,width);
            }
            int modeY=top+21;
            if(cycle!=null){
                String current=view().fields().stream().filter(f->f.id().equals("mode")).findFirst().orElseThrow().value();
                controls.add(new Control(left,modeY,width,17,current.split("\n",2)[0],()->choose(cycle.action()),-2,null));
            }
            if(profile!=null){
                int y=modeY+42;
                view().fields().stream().filter(f->f.id().equals("species")).findFirst().ifPresent(f->
                    controls.add(new Control(left,y,width,17,f.value(),()->choose(profile.action()),-2,null)));
            }
            if(pvp!=null){
                var state=view().fields().stream().filter(f->f.id().equals("pvp")).findFirst();
                state.ifPresent(f->controls.add(new Control(left,modeY+21,width,17,
                        f.value(),()->choose(pvp.action()),-2,null)));
            }
        }
        @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent e){
            if(charmEditor&&typing){
                var next=playerId+e.codepointAsString();
                if(CharmSet.valid(next))playerId=next;
                return true;
            }
            if(editing<0)return super.charTyped(e);
            if(e.codepoint()>='0'&&e.codepoint()<='9'&&digits.length()<3)digits+=e.codepointAsString();
            return true;
        }
        private void pageStamp(GuiGraphicsExtractor g){
            if(waiting!=0)return;
            String page=switch(view().page()){
                case "room","detail","lobby"->roomTitle(view().title(),true);
                default->view().title();
            };
            label(g,"SmallGame v"+VERSION+" · "+page,x+22,y+h-15,w-44,MUTED);
        }
        private Control position(Control c,float travel){
            int dx=0,dy=0,dw=0;
            if(travel<1){
                var old=fromControls.get(controlKey(c));
                if(old!=null){
                    dx=Math.round((old.x-c.x)*(1-travel));dy=Math.round((old.y-c.y)*(1-travel));
                    dw=Math.round((old.width-c.width)*(1-travel));
                }
            }
            if(c.index==-4)dx-=Math.round(65*(1-motion(navAt,210)));
            if(view().page().equals("settings")&&c.x>=contentX()&&!charmEditor)
                dx+=Math.round(12*(1-motion(tabAt,160)));
            if(dx==0&&dy==0&&dw==0)return c;
            return new Control(c.x+dx,c.y+dy,c.width+dw,c.height,c.text,c.action,c.index,c.tile);
        }
        private void drawControls(GuiGraphicsExtractor g,int mx,int my){
            float travel=motion(rearranged,210);
            long now=System.nanoTime();
            float dt=Math.clamp((now-lastPaint)/1_000_000f,0f,48f);
            lastPaint=now;
            if(heat.length<controls.size())heat=Arrays.copyOf(heat,controls.size()+8);
            float pulse=clicked==0?1:Math.clamp((now-clicked)/155_000_000f,0f,1f);
            for(int i=0;i<controls.size();i++){
                var c=position(controls.get(i),travel);
                var shift=controlTransform(c);
                int localX=(int)Math.floor(shift.localX(mx)),localY=(int)Math.floor(shift.localY(my));
                g.pose().pushMatrix();shift.apply(g);
                boolean hot=c.contains(localX,localY)||i==focus;
                heat[i]=Math.clamp(heat[i]+(hot?dt/120:-dt/160),0f,1f);
                float glow=PanelMetrics.smooth(heat[i]);
                boolean pressed=pulse<1&&c.contains(shift.localX(hitX),shift.localY(hitY));
                float press=pressed?4*pulse*(1-pulse):0;
                if(pressed){g.pose().pushMatrix();g.pose().translate(0,PanelMetrics.snap(press,guiScale()));}
                c.draw(g,localX,localY,i==focus);
                if(glow>0||pressed){
                    int cy=c.y()+c.height()-2;
                    int half=Math.round((c.width()-6)*glow/2);
                    int cx=c.x()+c.width()/2;
                    g.fill(c.x()+1,c.y()+1,c.x()+c.width()-1,cy,fade(0x2794eed7,glow*.6f+press*.4f));
                    if(half>0)g.fill(cx-half,cy,cx+half,cy+1,fade(GOLD,glow));
                }
                if(pressed)g.pose().popMatrix();
                g.pose().popMatrix();
            }
            if(editing>=0){
                var field=controls.get(input[editing]);
                boolean valid=!digits.isEmpty()&&allowed(limitAction(editing,Integer.parseInt(digits)));
                WinterPanel.strip(g,field.x(),field.y(),field.width(),field.height(),ICE);
                String text=digits+"_";
                centered(g,text,field.x(),field.y(),field.width(),field.height(),valid?MINT:GOLD);
                tooltip(valid?"回车确认 · Esc 取消":"输入有效人数 · Esc 取消",field.x(),field.y()+30);
            }
        }
        @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent e){
            if(editor()&&(e.modifiers()&2)!=0&&(e.key()==90||e.key()==89)){
                history(e.key()==90);return true;
            }
            if(charmEditor&&typing){
                switch(e.key()){
                    case 256->typing=false;
                    case 259->{if(!playerId.isEmpty())playerId=playerId.substring(0,playerId.length()-1);}
                    case 257,335->addPlayer();
                    case 86->{if((e.modifiers()&2)!=0){
                        String clip=minecraft.keyboardHandler.getClipboard().trim();
                        if(CharmSet.valid(clip))playerId=clip;
                        else notice="请粘贴有效的正版 ID";
                    }}
                }
                return true;
            }
            if(charmEditor&&e.key()==256){openCategory(0);return true;}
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
        private boolean charmEditor,typing,fetching;
        private String playerId="",notice="",pendingSkin="";
        private int charmTab;
        private final int[] charmRows=new int[2];
        private List<CharmSet.Entry> presets(){return charmTab==0?CharmSet.players:CharmSet.mobs;}
        private static final String LETTERS="#ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        private int initialX(){return shelf()+3*tileWidth();}
        private int jumpIndex(double mx,double my){
            int dx=(int)Math.floor(mx-initialX()),dy=(int)Math.floor(my-y-52);
            if(dx<0||dx>=20||dy<0||dy>=140)return -1;
            return dx/10*14+dy/10;
        }
        private int firstPreset(){return charmRows[charmTab]*3;}
        private int lastRow(){return Math.max(0,Math.ceilDiv(presets().size(),3)-3);}
        private void refreshRoster(){
            charmRows[0]=Math.min(charmRows[0],lastRow());
            rebuildWidgets();
        }
        private void selectCharms(int tab){
            if(charmTab==tab)return;
            charmTab=tab;typing=false;rebuildWidgets();
        }
        private static final int PICKS=9;
        private Part chosen=Part.PANEL;
        private boolean moving;
        private float grabX,grabY;
        private int resizing;
        private Box dragStart;
        private UiLayout.Setting initial;
        private boolean dirty;
        private final ArrayDeque<String> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
        private final EnumSet<Part> group=EnumSet.noneOf(Part.class);
        private final EnumMap<Part,UiLayout.Setting> beforeDrag=new EnumMap<>(Part.class);
        private final EnumMap<Part,Box> beforeBox=new EnumMap<>(Part.class);
        private String lastLayout=UiLayout.encode(),layoutNote="";
        private boolean layoutTools;
        private int preset;
        private void history(boolean back){
            if(moving)return;
            var source=back?undo:redo;
            if(source.isEmpty())return;
            (back?redo:undo).push(lastLayout);
            lastLayout=source.pop();UiLayout.decode(lastLayout);
            group.clear();PanelPrefs.save();dirty=PanelPrefs.temporary;
        }
        private void saveLayout(){
            String next=UiLayout.encode();
            if(!lastLayout.equals(next)){
                if(undo.size()>=32)undo.removeLast();
                undo.push(lastLayout);redo.clear();lastLayout=next;
            }
            PanelPrefs.save();dirty=PanelPrefs.temporary;
        }
        private int anchorAt(double mx,double my){
            int ax=contentX()+4,ay=y+h-57;
            if(mx<ax||mx>=ax+36||my<ay||my>=ay+36)return -1;
            return (int)((my-ay)/12)*3+(int)((mx-ax)/12);
        }
        private boolean editor(){return view().page().equals("settings")&&category==5;}
        private Box screenArea(){return new Box(0,0,canvasWidth(),canvasHeight());}
        private Box panelArea(){return new Box(x+3,y+28,w-6,h-46);}
        private Box area(Part p){if(p==Part.BACK)return new Box(x+3,y+3,w-6,h-21);return p.hud()?new Box(0,0,canvasWidth(),canvasHeight()-36):p==Part.PANEL?screenArea():panelArea();}
        private Box original(Part p){
            int cw=canvasWidth(),ch=canvasHeight(),side=PanelMetrics.sidebarWidth(cw);
            return switch(p){
                case PANEL->new Box(x-2,y-6,w+54,h+10);
                case NAV->new Box(x+7,y+32,62,112);
                case HOME->new Box(x+w-65,y+h-42,57,20);
                case BACK->new Box(x+6,y+5,60,20);
                case DECISION->new Box(x+8,y+h-67,w-16,20);
                case FAST->new Box(x+7,y+h-42,62,20);
                case FILTER->new Box(x+74,y+31,w-82,20);
                case GRID->new Box(x+74,y+57,w-82-PanelFlow.PREVIEW,h-105);
                case PREVIEW->new Box(x+w-96,y+57,88,h-105);
                case TOP->new Box((cw-220)/2,5,220,55);
                case LEFT->new Box(5,32,165,105);
                case RIGHT->new Box(cw-170,(ch-140)/2,165,140);
                case CARD->new Box(cw-side-5,(ch-140)/2,side,140);
                case CLOCK->new Box((cw-182)/2,0,182,17);
            };
        }
        private Transform home(Part p){
            if(p==null||UiLayout.get(p).equals(UiLayout.DEFAULT))return UiLayout.NONE;
            if(p!=Part.PANEL&&!view().page().equals("lobby"))return UiLayout.NONE;
            return UiLayout.fit(p,original(p),area(p));
        }
        private Transform controlTransform(Control c){
            if(c.tile!=null&&c.tile.action().equals("lobby"))return UiLayout.fit(Part.HOME,original(Part.HOME),area(Part.HOME));
            if(c.tile!=null&&(c.tile.action().equals("confirm")||c.tile.action().equals("cancel")))
                return UiLayout.fit(Part.DECISION,original(Part.DECISION),area(Part.DECISION));
            if(c.text.equals("← 返回")||c.text.equals("‹ 返回")||c.text.equals("‹ Back"))
                return UiLayout.fit(Part.BACK,original(Part.BACK),area(Part.BACK));
            if(c.index==-8)return home(Part.FILTER);
            if(c.index<=-10)return home(Part.GRID);
            if(c.tile==null)return UiLayout.NONE;
            if(c.index==-4)return home(c.tile.action().equals("fast")?Part.FAST:Part.NAV);
            if(c.tile.action().startsWith("filter "))return home(Part.FILTER);
            return UiLayout.NONE;
        }
        private Box previewBox(){
            Box a=area(chosen);
            float factor=Math.min((w-100f)/a.w(),(h-158f)/a.h());
            int pw=Math.round(a.w()*factor),ph=Math.round(a.h()*factor);
            return new Box(contentX()+(w-90-pw)/2,y+66+(h-158-ph)/2,pw,ph);
        }
        private Box miniature(Part p){
            Box a=area(chosen),z=previewBox();
            var b=UiLayout.fit(p,original(p),area(p)).bounds(original(p));
            return new Box(z.x()+Math.round((b.x()-a.x())*z.w()/(float)a.w()),z.y()+Math.round((b.y()-a.y())*z.h()/(float)a.h()),
                Math.max(3,b.w()*z.w()/a.w()),Math.max(3,b.h()*z.h()/a.h()));
        }
        private boolean sameScene(Part p){
            if(p==chosen)return true;
            if(p==Part.PANEL||chosen==Part.PANEL)return false;
            if(p==Part.DECISION||chosen==Part.DECISION)return false;
            if(p.hud()!=chosen.hud())return false;
            return (p==Part.CARD||p==Part.CLOCK)==(chosen==Part.CARD||chosen==Part.CLOCK);
        }
        private void cyclePart(int direction){
            var parts=Part.values();
            chosen=parts[Math.floorMod(chosen.ordinal()+direction,parts.length)];moving=false;group.clear();layoutNote="";
        }
        private void resizePart(int delta){
            var v=UiLayout.get(chosen);
            if(!moving&&!UiLayout.locked.contains(chosen)){UiLayout.values.put(chosen,v.zoom(delta));saveLayout();}
        }
        private void layoutWidgets(){
            int l=contentX(),r=x+w-10,by=y+h-82;
            button("‹",l,y+36,26,()->cyclePart(-1));
            button("›",r-26,y+36,26,()->cyclePart(1));
            button(layoutTools?"编辑":"更多",l+159,by,48,()->{layoutTools=!layoutTools;layoutNote="";rebuildWidgets();});
            if(layoutTools){
                button("锁定",l,by,46,()->{if(!UiLayout.locked.remove(chosen))UiLayout.locked.add(chosen);saveLayout();});
                button("透明度",l+49,by,53,()->{
                    if(UiLayout.locked.contains(chosen))return;
                    int v=UiLayout.opacity.getOrDefault(chosen,100);
                    UiLayout.opacity.put(chosen,v<=30?100:v-10);saveLayout();
                });
                button("预设"+(preset+1),l+105,by,51,()->{preset=(preset+1)%3;layoutNote="";rebuildWidgets();});
                int step=(r-l-210)/4;
                button("存",l+210,by,step-2,()->{UiLayout.presets[preset]=UiLayout.encode();saveLayout();layoutNote="已保存预设 "+(preset+1);});
                button("读",l+210+step,by,step-2,()->applyLayout(UiLayout.presets[preset]));
                button("导出",l+210+step*2,by,step-2,()->{minecraft.keyboardHandler.setClipboard(UiLayout.encode());layoutNote="布局已复制";});
                button("导入",l+210+step*3,by,step-2,()->applyLayout(minecraft.keyboardHandler.getClipboard().trim()));
                return;
            }
            button("−",l,by,26,()->resizePart(-5));
            button("＋",l+31,by,26,()->resizePart(5));
            button("撤销",l+64,by,44,()->history(true));
            button("重做",l+111,by,44,()->history(false));
            button("重置此项",r-138,by,66,()->{if(!UiLayout.locked.contains(chosen)){UiLayout.values.remove(chosen);UiLayout.opacity.remove(chosen);saveLayout();}});
            button("全部还原",r-68,by,68,()->{UiLayout.values.keySet().removeIf(id->!UiLayout.locked.contains(id));UiLayout.opacity.keySet().removeIf(id->!UiLayout.locked.contains(id));saveLayout();});
        }
        private void applyLayout(String raw){
            if(!UiLayout.decode(raw)){layoutNote="预设为空或格式无效";return;}
            group.clear();saveLayout();layoutNote="已应用 · 可撤销";
        }
        private void layoutPreview(GuiGraphicsExtractor g,int mx,int my){
            var z=previewBox();
            int l=contentX(),a=w-90;
            var v=UiLayout.get(chosen);
            centered(g,chosen.title+"  "+v.size()+"% × "+v.height()+"%",l+27,y+35,a-116,21,GOLD);
            boolean failed=PanelPrefs.temporary&&!moving;
            int tint=failed?0xffff827d:dirty?GOLD:MINT;
            card(g,l+a-87,y+38,58,16,0xff162e3b);
            g.fill(l+a-83,y+44,l+a-79,y+48,tint);
            centered(g,failed?"保存失败":dirty?"待保存":"已保存",l+a-78,y+38,49,16,tint);
            card(g,l,y+61,a,h-148,0xff091421);
            card(g,z.x(),z.y(),z.w(),z.h(),0xff233a50);
            if(moving){
                g.fill(z.x()+z.w()/2,z.y(),z.x()+z.w()/2+1,z.y()+z.h(),0x98ffd57d);
                g.fill(z.x(),z.y()+z.h()/2,z.x()+z.w(),z.y()+z.h()/2+1,0x98ffd57d);
            }
            for(var part:Part.values())if(sameScene(part)&&part!=chosen)sample(g,part);
            sample(g,chosen);
            var b=miniature(chosen);
            int hot=moving?resizing:UiLayout.edge(b,mx,my);
            int right=b.x()+b.w(),bottom=b.y()+b.h();
            if((hot&1)!=0)g.fill(b.x()-1,b.y(),b.x()+1,bottom,GOLD);
            if((hot&2)!=0)g.fill(right-1,b.y(),right+1,bottom,GOLD);
            if((hot&4)!=0)g.fill(b.x(),b.y()-1,right,b.y()+1,GOLD);
            if((hot&8)!=0)g.fill(b.x(),bottom-1,right,bottom+1,GOLD);
            for(int i=0;i<9;i++){
                int xx=l+4+i%3*12,yy=y+h-57+i/3*12;
                card(g,xx,yy,11,11,v.anchor()==i?0xff32695f:0xff1e3849);
                g.fill(xx+4,yy+4,xx+7,yy+7,anchorAt(mx,my)==i?GOLD:v.anchor()==i?MINT:MUTED);
                if(i!=4){
                    int hx=b.x()+i%3*b.w()/2,hy=b.y()+i/3*b.h()/2;
                    g.fill(hx-1,hy-1,hx+2,hy+2,i==v.anchor()?GOLD:MINT);
                }
            }
            centered(g,!layoutNote.isEmpty()?layoutNote:(UiLayout.locked.contains(chosen)?"已锁定":"Shift 多选")+"  ·  背景 "+UiLayout.opacity.getOrDefault(chosen,100)+"%",l+42,y+h-58,a-42,15,MUTED);
            centered(g,failed?"配置写入失败，本次生效":hot==0?"拖边调宽高  ·  拖角调两轴  ·  滚轮缩放":
                (hot&3)==0?"调整高度":(hot&12)==0?"调整宽度":"调整宽度和高度",l+42,y+h-39,a-104,15,failed?GOLD:MINT);
            drawControls(g,mx,my);
        }
        private void sample(GuiGraphicsExtractor g,Part p){
            var b=miniature(p);int l=b.x(),t=b.y(),a=b.w(),height=b.h();
            boolean focus=p==chosen||group.contains(p);
            card(g,l,t,a,height,focus?0xff66dfbd:0xff496078);
            if(a>10&&height>8)card(g,l+1,t+1,a-2,height-2,focus?0xff184844:0xff1b3042);
            if(p==Part.PANEL&&a>=43&&height>=32){
                card(g,l+4,t+4,a-8,6,0xff5aa494);
                card(g,l+4,t+13,a/6,height-17,0xff356572);
                card(g,l+3*a/4,t+13,a/4-4,height-17,0xff356572);
            }
            if(a>20&&height>=12)centered(g,p.title,l,t,a,height,focus?TEXT:MUTED);
        }
        private boolean layoutPress(double mx,double my,boolean multi){
            int anchor=anchorAt(mx,my);
            if(anchor>=0){
                if(UiLayout.locked.contains(chosen))return true;
                var v=UiLayout.get(chosen);
                UiLayout.values.put(chosen,new UiLayout.Setting(0,0,v.size(),v.height(),anchor));saveLayout();return true;
            }
            resizing=UiLayout.edge(miniature(chosen),mx,my);
            var z=previewBox();
            if(resizing==0&&(mx<z.x()||mx>=z.x()+z.w()||my<z.y()||my>=z.y()+z.h()))return false;
            Part hit=null;
            for(var p:Part.values())if(sameScene(p)){
                Box b=miniature(p);
                if(mx>=b.x()&&mx<b.x()+b.w()&&my>=b.y()&&my<b.y()+b.h()){hit=p;if(p==chosen)break;}
            }
            if(resizing!=0)hit=chosen;
            if(hit!=null&&multi){
                if(hit!=chosen&&!UiLayout.locked.contains(hit)&&!group.remove(hit))group.add(hit);
                return true;
            }
            if(hit!=null&&chosen!=hit){
                if(group.remove(hit))group.add(chosen);else group.clear();
                chosen=hit;
            }
            if(UiLayout.locked.contains(chosen))return true;
            beforeDrag.clear();beforeBox.clear();
            for(Part member:group)if(!UiLayout.locked.contains(member)){
                beforeDrag.put(member,UiLayout.get(member));var b=original(member);
                beforeBox.put(member,UiLayout.fit(member,b,area(member)).bounds(b));
            }
            var box=original(chosen);var a=area(chosen);var current=UiLayout.fit(chosen,box,a).bounds(box);
            moving=true;grabX=(float)mx;grabY=(float)my;
            initial=UiLayout.get(chosen);dragStart=current;
            if(hit==null){
                var b=miniature(chosen);grabX=b.x()+b.w()/2f;grabY=b.y()+b.h()/2f;
                layoutDrag(mx,my);
            }
            return true;
        }
        private void layoutDrag(double mx,double my){
            var z=previewBox();
            var a=area(chosen);
            double dx=(mx-grabX)*a.w()/z.w(),dy=(my-grabY)*a.h()/z.h();
            if(resizing==0){
                double cx=a.x()+.5*(a.w()-dragStart.w())-dragStart.x();
                double cy=a.y()+.5*(a.h()-dragStart.h())-dragStart.y();
                if(Math.abs(dx-cx)<3)dx=cx;
                if(Math.abs(dy-cy)<3)dy=cy;
            }
            var next=UiLayout.adjust(initial,original(chosen),a,dragStart,resizing,dx,dy);
            if(resizing==0)for(var p:beforeDrag.keySet())
                UiLayout.values.put(p,UiLayout.adjust(beforeDrag.get(p),original(p),area(p),beforeBox.get(p),0,dx,dy));
            dirty=PanelPrefs.temporary||!next.equals(initial);
            UiLayout.values.put(chosen,next);
        }
        private int category,audioPage;
        private PanelPrefs.Channel channel;
        private List<Field> audioGames=List.of();
        private String audioName(PanelPrefs.Channel c){return c==PanelPrefs.Channel.MUSIC?tr("全局音乐","Music master"):tr("游戏音效","Game effects");}
        private String state(boolean on){return on?tr("开启","ON"):tr("关闭","OFF");}
        private void audioChannel(int index,PanelPrefs.Channel c){
            int left=contentX(),top=y+65+34*index,full=w-90;
            button(audioName(c)+"  ·  "+state(PanelPrefs.enabled(c)),left,top,full-94,()->{
                PanelPrefs.toggle(c);GameAudio.apply();MusicPlayer.reload();rebuildWidgets();
            });
            if(c==PanelPrefs.Channel.MUSIC||!audioGames.isEmpty())button(c==PanelPrefs.Channel.MUSIC?"音乐设置 ›":tr("分游戏设置 ›","By game ›"),left+full-90,top,90,()->{
                channel=c;audioPage=0;musicGroup=playlist="";tabAt=System.nanoTime();rebuildWidgets();
            });
        }
        private int scenePage;
        private String musicGroup="",playlist="",sceneLabel="";
        private static final String[] GROUPS={"hall","play","ready","event"};
        private static final String[] GROUP_NAMES={"大厅","游戏","准备","特殊活动"};
        private static final String[] EVENTS={"christmas","newyear","awards"};
        private static final String[] EVENT_NAMES={"圣诞节","元旦","颁奖"};
        private int mixPages(){
            if(!playlist.isEmpty())return Math.ceilDiv(MusicPlayer.slots(playlist),5);
            return musicGroup.isEmpty()||musicGroup.equals("event")?1:
                Math.max(1,Math.ceilDiv(audioGames.size()+(musicGroup.equals("hall")?1:0),5));
        }
        private String musicHeader(){
            if(musicGroup.isEmpty())return "音乐 · 分区设置";
            if(!playlist.isEmpty())return sceneLabel+" · "+(audioPage+1)+" / "+mixPages();
            return GROUP_NAMES[java.util.Arrays.asList(GROUPS).indexOf(musicGroup)]+" · "+(audioPage+1)+" / "+mixPages();
        }
        private void refreshMix(){
            PanelPrefs.save();MusicPlayer.reload();rebuildWidgets();
        }
        private void mixButton(String key,String title,int left,int top,int span){
            button(title+"  ·  "+state(PanelPrefs.mix.on(key,0)),left,top,span-87,()->{
                PanelPrefs.mix.toggle(key,0);refreshMix();
            });
            button(musicGroup.isEmpty()?"场景 ›":"曲目 ›",left+span-83,top,83,()->{
                if(musicGroup.isEmpty()){musicGroup=key;audioPage=0;}
                else {scenePage=audioPage;audioPage=0;playlist=key;sceneLabel=title;}
                rebuildWidgets();
            });
        }
        private void musicSettings(){
            int left=contentX(),span=w-90;
            if(musicGroup.isEmpty()){
                for(int i=0;i<4;i++)mixButton(GROUPS[i],GROUP_NAMES[i],left,y+58+26*i,span);
            }else if(playlist.isEmpty()){
                boolean event=musicGroup.equals("event"),hall=musicGroup.equals("hall");
                int n=event?3:audioGames.size()+(hall?1:0);
                audioPage=Math.clamp(audioPage,0,mixPages()-1);
                for(int i=audioPage*5;i<Math.min(n,audioPage*5+5);i++){
                    var f=event||hall&&i==0?null:audioGames.get(i-(hall?1:0));
                    String id=event?EVENTS[i]:f==null?"hub":f.id().substring(6);
                    mixButton(musicGroup+"."+id,event?EVENT_NAMES[i]:f==null?"主城":f.label(),left,y+57+i%5*23,span);
                }
            }else{
                int n=MusicPlayer.slots(playlist);
                audioPage=Math.clamp(audioPage,0,Math.ceilDiv(n,5)-1);
                for(int i=audioPage*5+1;i<=Math.min(n,audioPage*5+5);i++){
                    int slot=i,top=y+57+(i-1)%5*23;
                    var event=MusicPlayer.id(playlist,i);
                    boolean fixed=PanelPrefs.mix.pinned(playlist)==i;
                    String label=MusicPlayer.title(event,i);
                    button(label+" · "+state(PanelPrefs.mix.on(playlist,i)),left,top,span-87,()->{
                        PanelPrefs.mix.toggle(playlist,slot);refreshMix();
                    });
                    if(event!=null)button(fixed?"取消指定":"指定播放",left+span-83,top,83,()->{
                        PanelPrefs.mix.pin(playlist,slot);refreshMix();
                    });
                }
            }
            if(audioPage>0)button("‹",left+span-62,y+175,28,()->{audioPage--;rebuildWidgets();});
            if(audioPage+1<mixPages())button("›",left+span-30,y+175,28,()->{audioPage++;rebuildWidgets();});
            button("‹ 返回",left,y+175,70,()->{
                if(!playlist.isEmpty()){playlist="";audioPage=scenePage;}
                else if(!musicGroup.isEmpty()){musicGroup="";audioPage=0;}
                else channel=null;
                rebuildWidgets();
            });
        }
        private void gameSounds(){
            int left=contentX(),span=w-90,per=8,pages=Math.ceilDiv(audioGames.size(),per);
            audioPage=Math.clamp(audioPage,0,pages-1);
            int cell=span/2;
            for(int j=0;j<per&&j+per*audioPage<audioGames.size();j++){
                var item=audioGames.get(j+per*audioPage);
                String id=item.id().substring(6);
                String value=(PanelPrefs.custom(channel,id)?"":tr("默认","Auto "))+state(PanelPrefs.enabled(channel,id));
                button(item.label()+" · "+value,left+j%2*cell,y+61+j/2*27,cell-3,()->{
                    PanelPrefs.cycle(channel,id);GameAudio.apply();rebuildWidgets();
                });
            }
            button(tr("‹ 全部音效","‹ Audio"),left,y+172,81,()->{channel=null;rebuildWidgets();});
            if(audioPage>0)button("‹",left+span-107,y+172,25,()->{audioPage--;rebuildWidgets();});
            if(audioPage+1<pages)button("›",left+span-28,y+172,25,()->{audioPage++;rebuildWidgets();});
        }
        private long tabAt,greeting;
        private boolean gift(){
            return PanelPrefs.Part.TOP.skin()!=PanelSkin.CLASSIC&&!view().page().equals("settings")&&view().buttons().stream().noneMatch(Panel::back);
        }
        private int dragSlot=-1,dragPreset=-1;
        private double downX,downY,dragX,dragY;
        private boolean dragging;
        private String tr(String zh,String en){return PanelPrefs.english?en:zh;}
        private int contentX(){return x+80;}
        private int shelf(){return contentX()+Math.clamp((w-90)*43/100,132,182);}
        private int tileWidth(){return (x+w-shelf()-32)/3;}
        private void openCategory(int index){
            category=index;channel=null;pendingSkin="";typing=false;dragSlot=dragPreset=-1;dragging=false;notice="";
            tabAt=System.nanoTime();rebuildWidgets();
        }
        private void settingsWidgets(){
            directory=listing=players=false;
            int left=contentX(),full=x+w-10-left;
            charmEditor=category==3;
            String[] names=PanelPrefs.english?new String[]{"Sound","Language","Theme","Charms","Mod","Layout"}:
                new String[]{"音效","语言","皮肤","挂件","模组参数","布局"};
            button(tr("‹ 返回","‹ Back"),x+9,y+6,61,()->choose("back"));
            for(int i=0;i<names.length;i++){
                int tab=i;
                button((category==i?"◆ ":"")+names[i],x+8,y+35+i*27,63,()->openCategory(tab));
            }
            homeButton();
            switch(category){
                case 0->{
                    audioGames=view().fields().stream().filter(f->f.id().startsWith("audio_")).toList();
                    if(channel==PanelPrefs.Channel.MUSIC){musicSettings();break;}
                    if(channel!=null&&!audioGames.isEmpty()){gameSounds();break;}
                    prefButton(tr("面板点击音效","Panel clicks"),PanelPrefs.enabled(PanelPrefs.Channel.CLICK),0,()->PanelPrefs.toggle(PanelPrefs.Channel.CLICK));
                    var audio=view().fields().stream().filter(f->f.id().equals("audio")).findFirst();
                    if(allowed("sound"))prefButton(tr("提示音","Notifications"),audio.map(f->f.value().equals("已开启")).orElse(true),1,()->choose("sound"));
                    audioChannel(2,PanelPrefs.Channel.MUSIC);
                    audioChannel(3,PanelPrefs.Channel.GAME);
                }
                case 1->{
                    button((!PanelPrefs.english?"◆ ":"")+"简体中文",left,y+64,full,()->{PanelPrefs.english=false;PanelPrefs.save();rebuildWidgets();});
                    button((PanelPrefs.english?"◆ ":"")+"English",left,y+96,full,()->{PanelPrefs.english=true;PanelPrefs.save();rebuildWidgets();});
                }
                case 2->{
                    themeLayout();
                    for(var skin:PanelSkin.values()){
                        int col=skin.ordinal(),half=full/4;
                        button((PanelSkin.active==skin?"◆ ":"")+themeName(skin),left+col*half,y+59,half-3,()->{
                            PanelSkin.select(skin);PanelPrefs.skins.clear();PanelPrefs.save();rebuildWidgets();
                        });
                    }

                }
                case 3->charmWidgets();
                case 5->layoutWidgets();
                case 4->{
                    button(tr("减少动态效果","Reduce motion")+"    "+(PanelPrefs.reduce?tr("开启","ON"):tr("关闭","OFF")),left,y+h-61,full/2-2,()->{
                        PanelPrefs.reduce=!PanelPrefs.reduce;PanelPrefs.save();rebuildWidgets();
                    });
                    if(allowed("intro"))button(tr("开场镜头","Intro camera")+"   "+view().fields().stream()
                        .filter(f->f.id().equals("intro")).map(Field::value).findFirst().orElse(""),left+full/2+2,y+h-61,full/2-2,()->choose("intro"));

                }
            }
        }
        private String themeName(PanelSkin skin){return PanelPrefs.english?(switch(skin){case CLASSIC->"Classic";case CHRISTMAS->"Winter";case NEW_YEAR->"New Year";case AUTO->"Auto";}):skin.label;}
        private void prefButton(String text,boolean on,int i,Runnable run){
            button(text+"    "+(on?tr("开启","ON"):tr("关闭","OFF")),contentX(),y+65+34*i,w-90,()->{
                run.run();PanelPrefs.save();rebuildWidgets();
            });
        }
        private void settingsPanel(GuiGraphicsExtractor g,int mx,int my){
            centered(g,tr("设置","Settings"),x+78,y+6,w-156,20,GOLD);
            if(view().fields().stream().anyMatch(f->f.id().equals("super_mode")))
                label(g,"超级管理 · /sg gm",x+w/2+24,y+11,105,GOLD);
            int left=contentX();
            WinterPanel.strip(g,x+74,y+34,1,h-55,HEADER);
            if(charmEditor){charmPanel(g,mx,my);return;}
            if(editor()){layoutPreview(g,mx,my);return;}
            String[] names=PanelPrefs.english?new String[]{"Audio channels","Interface language","Global theme and overrides","","Client preferences"}:
                new String[]{"声音通道","界面语言","点击预览中的区域切换皮肤","","服务器与客户端"};
            label(g,channel==null?names[category]:channel==PanelPrefs.Channel.MUSIC?musicHeader():audioName(channel)+"  ·  "+(audioPage+1)+" / "+Math.ceilDiv(audioGames.size(),8),left+3,y+39,w-96,MINT);
            if(category==2)previewTheme(g,mx,my);
            if(category==4)about(g,mx,my);
            String hint=switch(category){
                case 0->channel==PanelPrefs.Channel.MUSIC?"全局和分区开关优先 · 未指定时按专辑顺序循环":channel!=null?tr("点击切换开启、关闭或跟随默认。","Click for on, off or default."):
                    audioGames.isEmpty()?tr("更新服务端后可按游戏设置。","Update the server for per-game audio."):
                    tr("音乐可按场景选择，游戏音效可单独设置。","Game overrides take priority.");
                case 1->tr("适用于本地菜单，玩法文本沿用服务器语言。","Local menus only. Server text stays unchanged.");
                case 2->tr("点击上方主题可统一全部区域。挂件在独立页管理。","Changing theme resets overrides.");
                default->"✦  SmallGame   ·   Developed by jiao_tianjian";
            };
            label(g,PanelPrefs.temporary||PanelSkin.temporary?tr("本次设置未写入磁盘","Session only"):hint,left,y+h-38,w-152,MUTED);
            drawControls(g,mx,my);
        }
        private record Region(PanelPrefs.Part part,String label,int x,int y,int w,int h){}
        private final List<Region> regions=new ArrayList<>();
        private void themeLayout(){
            regions.clear();
            int l=contentX(),a=w-90,t=y+84,b=h-132;
            int base=l+15,inner=a-30,side=inner/4,col=base+side,mid=inner-2*side;
            int r=base+inner-side,dy=(b-24)/3;
            regions.add(new Region(PanelPrefs.Part.SNOW,"✦",l,t,14,b));
            regions.add(new Region(PanelPrefs.Part.TOP,"标题与礼物",base,t,inner/2-2,22));
            regions.add(new Region(PanelPrefs.Part.DECISION,"确认",base+inner/2,t,side-2,22));
            regions.add(new Region(PanelPrefs.Part.HOME,"回主城",r,t,side,22));
            regions.add(new Region(PanelPrefs.Part.NAV,"导航",base,t+24,side-2,dy*2-2));
            regions.add(new Region(PanelPrefs.Part.FILTER,"全部  最近  热门",col,t+24,mid-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.CARDS,"游戏",col,t+24+dy,mid/2-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.BACK,"背景",col+mid/2,t+24+dy,mid-mid/2-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.PREVIEW,"预览",r,t+24,side,dy-2));
            regions.add(new Region(PanelPrefs.Part.HUD,"局内提示",r,t+24+dy,side,dy-2));
            regions.add(new Region(PanelPrefs.Part.SCROLL,"",r+side+1,t+24,13,2*dy-2));
            regions.add(new Region(PanelPrefs.Part.FOOT,"装饰",base,t+24+2*dy,side-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.BUTTON,"按钮",col,t+24+2*dy,mid/2-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.TIMER,"倒计时",col+mid/2,t+24+2*dy,mid-mid/2-2,dy-2));
            regions.add(new Region(PanelPrefs.Part.TIPS,"悬浮提示",r,t+24+2*dy,side,dy-2));
        }
        private PanelPrefs.Part themeAt(double mx,double my){
            for(var z:regions)if(mx>=z.x&&mx<z.x+z.w&&my>=z.y&&my<z.y+z.h)return z.part;
            return null;
        }
        private void previewTheme(GuiGraphicsExtractor g,int mx,int my){
            var hot=themeAt(mx,my);
            card(g,contentX(),y+84,w-90,h-132,0xff091420);
            for(var z:regions){
                int l=z.x,t=z.y,a=z.w,b=z.h;
                var part=z.part;
                var style=switch(part){
                    case FILTER->SELECTED;case NAV->PRIMARY;case TOP->HEADER;
                    case BUTTON->BUTTON;case TIPS->TOOLTIP;default->ROW;
                };
                if(part==PanelPrefs.Part.BACK||part==PanelPrefs.Part.PREVIEW)WinterPanel.background(g,l,t,a,b,part);
                else WinterPanel.strip(g,l,t,a,b,style,-1,part);
                if(part==PanelPrefs.Part.TIMER)WinterPanel.ribbon(g,l+4,t+b-6,a-8,3,(a-8)*2/3);
                if(part==PanelPrefs.Part.SCROLL)WinterPanel.scroll(g,l+3,t+5,b/2,hot==part);
                if(part.newYear()&&part==PanelPrefs.Part.TOP)Festival.lantern(g,l+4,t+1);
                if(part.winter())switch(part){
                    case TOP->WinterPanel.ornaments(g,l,t,a,true,false);
                    case SNOW->{for(int j=0;j<8;j++){
                        int py=t+2+(int)((j*19+System.nanoTime()/80000000L)%(b-4));
                        g.fill(l+2+j%4*3,py,l+3+j%4*3,py+1,0xffffffff);
                    }}
                    case FOOT->WinterPanel.twig(g,l+1,t+2,-1);
                    default->{}
                }
                centered(g,z.label,l,t,a,b,hot==part?GOLD:part.winter()?MINT:TEXT);
                if(hot==part)g.fill(l+2,t+b-2,l+a-2,t+b-1,GOLD);
            }
            if(hot!=null)tooltip(hot.title+" · "+themeName(hot.skin())+" → "+themeName(hot.skin().next()),mx,my);
        }
        private void about(GuiGraphicsExtractor g,int mx,int my){
            int l=contentX(),a=w-90,cell=(a-4)/2;
            int height=(h-122)/4;
            int j=0;
            for(var f:view().fields())if(switch(f.id()){case "online","games","occupied","version"->true;default->false;}){
                infoCell(g,l,y+54+j++*height,cell,height,f.label(),f.value(),mx,my);
            }
            int r=l+cell+4;
            var mc=Minecraft.getInstance();
            infoCell(g,r,y+54,cell,height,"客户端",VERSION,mx,my);
            infoCell(g,r,y+54+height,cell,height,"Minecraft",net.minecraft.SharedConstants.getCurrentVersion().name(),mx,my);
            infoCell(g,r,y+54+2*height,cell,height,"画面",mc.getFps()+" FPS",mx,my);
            infoCell(g,r,y+54+3*height,cell,height,"挂件",CharmSet.items().size()+" / 5  ✦",mx,my);
            if(my>=y+h-41&&my<y+h-21&&mx>=l&&mx<l+a)tooltip("愿你的每一局都有好队友！",mx,my);
        }
        private void infoCell(GuiGraphicsExtractor g,int l,int t,int a,int b,String name,String value,int mx,int my){
            WinterPanel.strip(g,l,t,a,b-2,ROW);
            label(g,name,l+5,t+3,a-10,MUTED);
            label(g,value,l+5,t+b-15,a-10,MINT);
            if(mx>=l&&mx<l+a&&my>=t&&my<t+b)tooltip(name+" · "+value,mx,my);
        }
        private void trash(GuiGraphicsExtractor g,int l,int a,boolean hot){
            int cx=l+a/2,cy=y+118,dy=hot?6:0;
            card(g,l,y+34,a,178,hot?0xfa572732:0xf817293b);
            int ink=hot?0xffffaaaa:MUTED;
            g.fill(cx-10,cy-7,cx+11,cy+13,ink);
            for(int i=-1;i<=1;i++)g.fill(cx+5*i-1,cy-4,cx+5*i+1,cy+9,0xff462b37);
            g.fill(cx-13,cy-12-dy,cx+14,cy-9-dy,ink);
            g.fill(cx-4,cy-15-dy,cx+5,cy-12-dy,ink);
            centered(g,hot?"松开移除":"拖到这里移除",l,cy+20,a,20,ink);
        }
        private void changeCharm(int slot,int to){
            CharmSet.change(slot,to);notice="";rebuildWidgets();
        }
        private void addCharm(CharmSet.Entry item){
            if(PlayerPresets.pending(item.name())){notice="正版 ID 待核对";return;}
            if(CharmSet.items().size()>=CharmSet.LIMIT){notice="已挂满，请先移除一个";return;}
            CharmSet.add(item);notice="已添加 "+item.name();rebuildWidgets();
        }
        private void addPlayer(){
            if(fetching)return;
            if(!pendingSkin.isEmpty()){pendingSkin="";notice="";rebuildWidgets();return;}
            if(!CharmSet.valid(playerId)){notice="请输入 1–16 位英文、数字或下划线";return;}
            String name=playerId;
            typing=false;fetching=true;notice="正在获取 "+name+" 的皮肤…";
            CharmSkins.resolve(name).whenCompleteAsync((skin,error)->{
                fetching=false;
                if(minecraft.screen!=this||!charmEditor||!name.equals(playerId))return;
                if(error!=null){
                    Throwable cause=error;
                    while(cause.getCause()!=null)cause=cause.getCause();
                    notice=cause instanceof NoSuchElementException?"未查到正版 ID 或皮肤，检查后点添加重试":"皮肤服务连接失败，点添加重试";
                    return;
                }
                if(CharmSet.items().size()>=CharmSet.LIMIT){
                    pendingSkin=name;notice="已挂满，选择左侧要替换的位置";rebuildWidgets();
                }else{addCharm(new CharmSet.Entry(name,false));playerId="";}
            },minecraft);
        }
        private void charmWidgets(){
            int sx=shelf(),tw=tileWidth(),left=contentX();
            button(tr("恢复默认","Reset"),x+w-66,y+6,57,() -> {CharmSet.reset();notice=playerId=pendingSkin="";rebuildWidgets();});
            var items=CharmSet.items();
            for(int i=0;i<items.size();i++){
                int slot=i,by=y+57+i*38;
                button(items.get(i).body()?tr("小人","Body"):tr("头像","Head"),left+34,by,40,()->changeCharm(slot,slot));
                if(pendingSkin.isEmpty())button(tr("移除","Drop"),left+76,by,37,()->changeCharm(slot,-1));
                else button(tr("替换","Swap"),left+76,by,37,()->{
                    CharmSet.replace(slot,pendingSkin);notice="已换成 "+pendingSkin;playerId=pendingSkin="";rebuildWidgets();
                });
            }
            int half=tw*3/2;
            button((charmTab==0?"◆ ":"")+tr("玩家","Players")+" "+CharmSet.players.size(),sx,y+29,half-2,()->selectCharms(0));
            button((charmTab==1?"◆ ":"")+tr("生物","Mobs")+" "+CharmSet.mobs.size(),sx+half,y+29,half-2,()->selectCharms(1));
            for(int i=0;i<PICKS&&firstPreset()+i<presets().size();i++){
                var e=presets().get(firstPreset()+i);
                controls.add(new Control(sx+i%3*tw,y+52+i/3*48,tw-3,45,e.name(),()->addCharm(e),-5,null));
            }
            controls.add(new Control(sx,y+218,tw*3-46,20,"正版 ID",()->{if(pendingSkin.isEmpty()&&!fetching){typing=true;notice="";}},-6,null));
            button(pendingSkin.isEmpty()?tr("添加","Add"):tr("取消","Cancel"),sx+tw*3-43,y+218,40,this::addPlayer);
        }
        private int slotAt(double mx,double my){
            if(mx<contentX()||mx>=shelf()-4||my<y+43||my>=y+233)return -1;
            return (int)((my-y-43)/38);
        }
        private boolean overShelf(double mx,double my){return mx>=shelf()&&mx<x+w-6&&my>=y+34&&my<y+212;}
        private boolean startDrag(double mx,double my){
            int jump=jumpIndex(mx,my);
            if(jump>=0&&jump<LETTERS.length()){
                char letter=LETTERS.charAt(jump);
                var list=presets();
                for(int i=0;i<list.size();i++)if(CharmSet.initial(list.get(i))==letter){
                    charmRows[charmTab]=Math.min(lastRow(),i/3);
                    rebuildWidgets();break;
                }
                return true;
            }
            int slot=slotAt(mx,my);
            if(slot>=0&&slot<CharmSet.items().size())dragSlot=slot;
            else if(overShelf(mx,my)&&my>=y+52&&my<y+196){
                int col=(int)((mx-shelf())/tileWidth());
                int index=firstPreset()+(int)((my-y-52)/48)*3+col;
                if(col<3&&(mx-shelf())%tileWidth()<tileWidth()-3&&(my-y-52)%48<45&&index<presets().size()){
                    if(PlayerPresets.pending(presets().get(index).name())){notice="正版 ID 待核对";return true;}
                    dragPreset=index;
                }
            }
            if(dragSlot<0&&dragPreset<0)return false;
            dragX=downX=mx;dragY=downY=my;return true;
        }
        private void updateDrag(double mx,double my){
            dragX=mx;dragY=my;
            if(Math.abs(mx-downX)+Math.abs(my-downY)>4)dragging=true;
        }
        private void dropCharm(double mx,double my){
            updateDrag(mx,my);
            int slot=slotAt(mx,my),n=CharmSet.items().size(),from=dragSlot,index=dragPreset;
            boolean moved=dragging;
            dragging=false;dragSlot=dragPreset=-1;notice="";
            if(index>=0){
                if(!moved||slot>=0){
                    if(n==CharmSet.LIMIT)notice=tr("已挂满，请先移除一个","Remove a charm first");
                    else CharmSet.insert(moved?slot:n,presets().get(index));
                }
            }else if(moved&&from<n){
                if(overShelf(mx,my))CharmSet.change(from,-1);
                else if(slot>=0)CharmSet.move(from,Math.min(slot,n-1));
            }
            rebuildWidgets();
        }
        private static void mini(GuiGraphicsExtractor g,CharmSet.Entry e,int cx,int cy,float scale){
            var pose=g.pose();pose.pushMatrix();
            try{
                pose.translate((float)cx,(float)cy);pose.scale(scale,scale);
                WinterCharms.sprite(g,e);
            }finally{pose.popMatrix();}
        }
        private void charmPanel(GuiGraphicsExtractor g,int mx,int my){
            var items=CharmSet.items();
            int sx=shelf(),tw=tileWidth(),left=contentX();
            label(g,tr("当前挂件","Chain")+"  "+items.size()+" / 5",left+4,y+31,112,MINT);
            for(int i=0;i<5;i++){
                int top=y+43+i*38;
                WinterPanel.strip(g,left,top,sx-left-6,36,dragging&&slotAt(mx,my)==i?SELECTED:i<items.size()?ROW:INFO);
                if(i>=items.size()){label(g,"＋  "+(i+1),left+13,top+13,90,MUTED);continue;}
                var e=items.get(i);
                if(!dragging||i!=dragSlot)mini(g,e,left+16,top+17,.8f);
                label(g,(i+1)+"  "+e.name(),left+34,top+2,sx-left-43,TEXT);
            }
            int hotLetter=jumpIndex(mx,my);
            char active=presets().isEmpty()?0:CharmSet.initial(presets().get(firstPreset()));
            for(int j=0;j<LETTERS.length();j++){
                int lx=initialX()+j/14*10,ly=y+52+j%14*10;
                char letter=LETTERS.charAt(j);
                if(j==hotLetter||letter==active)card(g,lx,ly,10,10,0xff324d60);
                centered(g,LETTERS.substring(j,j+1),lx,ly,10,10,j==hotLetter?GOLD:letter==active?MINT:MUTED);
            }
            int limit=lastRow();
            if(limit>0){
                int thumb=Math.max(14,141*3/(limit+3));
                WinterPanel.scroll(g,sx+tw*3+21,y+52+(141-thumb)*charmRows[charmTab]/limit,thumb,overShelf(mx,my));
            }
            centered(g,(firstPreset()+1)+"–"+Math.min(firstPreset()+PICKS,presets().size())+" / "+presets().size()
                +(charmTab==0?tr("  ·  服务器自动同步","  ·  Server roster"):tr("  ·  滚轮浏览","  ·  Scroll")),sx,y+195,tw*3,19,MUTED);
            drawControls(g,mx,my);
            if(dragging){
                if(dragSlot>=0)trash(g,sx,tw*3,overShelf(dragX,dragY));
                var item=dragSlot>=0?items.get(dragSlot):presets().get(dragPreset);
                mini(g,item,(int)dragX,(int)dragY,1);
                pendingTip=null;
            }
            String hint=CharmSet.temporary?tr("保存失败，本次会话有效","Session only"):notice.isEmpty()?tr("拖入添加 · 拖动排序 · 拖回预设移除","Drag to add, sort or return to presets"):notice;
            centered(g,hint,left,y+h-38,w-152,20,MINT);
        }
        private int gridCols,cellWidth,genre;
        private static final String[] genres={"全部分类","竞技","休闲","建筑","推理","派对","生存"};

        private List<Field> gridFields=List.of();
        private final Map<Field,String> counts=new HashMap<>();
        private static int genre(Field f){
            return switch(f.icon()){
                case "minecraft:bricks","minecraft:book"->3;
                case "minecraft:iron_sword","minecraft:spruce_planks"->4;
                case "minecraft:snowball","minecraft:wooden_hoe"->1;
                case "minecraft:baked_potato","minecraft:blue_wool"->5;
                case "minecraft:anvil","minecraft:gold_block","minecraft:tnt"->6;
                default->2;
            };
        }
        private List<Field> filtered(View v){
            return genre==0||!filter(v).equals("filter all")?v.fields():v.fields().stream().filter(f->f.id().startsWith("game_")&&genre(f)==genre).toList();
        }
        private void resetGrid(){
            listScroll.reset();wheelAt=0;rearranged=filterAt=0;fromGrid.clear();selectedGame="";
            previewField=priorPreview=null;rebuildWidgets();
        }
        private int picture;
        private long pictureAt,fetchAfter,crossAt;
        private String pictureGame="",shownImage="",fadingImage="";
        private void requestPicture(String id,long time){
            if(VoteImages.ready(id)||time<fetchAfter||!ClientPlayNetworking.canSend(Wire.Browse.TYPE))return;
            ClientPlayNetworking.send(new Wire.Browse(id));
            fetchAfter=time+620_000_000L;
        }
        private void gallery(GuiGraphicsExtractor g,int right){
            var images=VoteImages.galleries.get(pictureGame);
            if(images==null||images.isEmpty())return;
            long time=System.nanoTime();
            if(images.size()>1&&!PanelPrefs.reduce&&VoteImages.ready(images.get(Math.floorMod(picture,images.size())))&&time-pictureAt>=4_000_000_000L){picture++;pictureAt=time;}
            picture=Math.floorMod(picture,images.size());
            String id=images.get(picture);
            if(!VoteImages.ready(id))requestPicture(id,time);
            else{
                if(!id.equals(shownImage)){fadingImage=shownImage;shownImage=id;crossAt=time;}
                if(images.size()>1&&!PanelPrefs.reduce&&time-pictureAt>1_400_000_000L)
                    requestPicture(images.get((picture+1)%images.size()),time);
            }
            float fade=motion(crossAt,230);
            int l=right+8,top=listY+listH-74;
            if(fade<1&&!fadingImage.isEmpty())VoteImages.draw(g,fadingImage,l,top,80,56,1);
            if(!shownImage.isEmpty())VoteImages.draw(g,shownImage,l,top,80,56,fade);
            if(images.size()>1)centered(g,"‹  "+(picture+1)+" / "+images.size()+"  ›",right+5,listY+listH-18,86,16,GOLD);
        }
        private void gameWidgets(){
            int nav=0,foot=0;

            int filters=(int)view().buttons().stream().filter(it->it.action().startsWith("filter ")).count();
            int cursor=x+74;
            int side=PanelFlow.PREVIEW;
            listX=x+74;listW=w-82-side;listY=y+57;listH=h-105;
            gridFields=filtered(view());
            counts.clear();
            for(var field:gridFields){
                var parts=field.value().split(" · ",3);
                counts.put(field,parts.length<2?"":parts[1]);
            }
            total=gridFields.size();rowHeight=PanelPrefs.compact?26:48;
            gridCols=PanelPrefs.compact?1:PanelFlow.COLUMNS;
            controls.add(new Control(x+w-29,y+31,20,20,PanelPrefs.compact?"卡片":"列表",()->{
                PanelPrefs.compact=!PanelPrefs.compact;PanelPrefs.save();resetGrid();
            },-8,null));
            if(filter(view()).equals("filter all")){
                int span=(listW-9)/genres.length;
                for(int k=0;k<genres.length;k++){
                    int which=k;
                    controls.add(new Control(listX+k*span,listY-2,span,17,k==0?"不限":genres[k],()->{
                        if(genre!=which){genre=which;resetGrid();}
                    },-10-k,null));
                }
                listY+=18;listH-=18;
            }
            cellWidth=(listW-9)/gridCols;
            listScroll.resize(listH,Math.ceilDiv(total,gridCols)*rowHeight);
            for(var b:view().buttons()){
                String a=b.action();
                if(a.startsWith("detail ")||a.startsWith("ui ")||a.equals("lobby"))continue;
                Runnable select=()->choose(a);
                if(Lobby.slot(a)>=0||a.equals("fast"))
                    controls.add(new Control(x+7,a.equals("fast")?y+h-42:y+32+nav++*23,62,20,MatchCard.nav(b.label()),select,-4,b));
                else if(a.startsWith("filter ")){
                    boolean chosen=b.label().startsWith("◆ ");
                    int size=(w-82-24-24)/filters+(chosen?24:0);
                    controls.add(new Control(cursor,y+31,size-3,20,b.label(),select,-2,b));
                    cursor+=size;
                }else button(b.label(),listX+foot++*61,y+h-42,58,select);
            }
            homeButton();
        }
        private Field previewField;
        private String[] previewLines;
        private String[] preview(Field field){
            if(previewField!=field){previewField=field;previewLines=field.value().split(" · ");}
            return previewLines;
        }
        private static boolean pinned(Field f){return f.label().startsWith("★ ");}
        private static String gameName(Field f){return pinned(f)?f.label().substring(2):f.label();}
        private final Map<String,Integer> fromGrid=new HashMap<>();
        private final Map<String,Control> fromControls=new HashMap<>();
        private List<Control> departing=List.of();
        private long rearranged,departAt,navAt,filterAt;
        private List<Field> fadingGrid=List.of();
        private static String filter(View v){return v.buttons().stream().filter(b->b.action().startsWith("filter ")&&b.label().startsWith("◆")).map(Api.Button::action).findFirst().orElse("");}
        private int previousScroll;
        private Field priorPreview;
        private String[] oldLines;
        private long previewAt;
        private String selectedGame="";
        private static float motion(long at,int ms){return PanelPrefs.reduce||at==0?1:ease(at,ms);}
        private static String controlKey(Control c){
            if(c.tile!=null)return c.tile.action();
            return c.text.startsWith("◆ ")?c.text.substring(2):c.text;
        }
        private void transition(View old,View next){
            fromGrid.clear();fromControls.clear();rearranged=filterAt=0;fadingGrid=List.of();
            if(!old.page().equals("lobby")&&next.page().equals("lobby"))navAt=System.nanoTime();
            boolean home=old.page().equals("lobby");
            if(PanelPrefs.reduce)return;
            if(home&&!next.page().equals("lobby")){
                departing=controls.stream().filter(c->c.index==-4).toList();
                departAt=System.nanoTime();
            }else if(next.page().equals("lobby"))departing=List.of();
            if(!old.page().equals(next.page()))return;
            if(home)for(var c:controls)if(c.tile!=null&&c.tile.action().startsWith("filter "))fromControls.put(controlKey(c),c);
            if(home){
                previousScroll=listScroll.position();
                if(!filter(old).equals(filter(next))){
                    fadingGrid=filtered(old);filterAt=System.nanoTime();listScroll.reset();wheelAt=0;
                }
                var priorGrid=filtered(old);
                for(int i=0;i<priorGrid.size();i++)fromGrid.put(priorGrid.get(i).id(),i);
                if(old.fields().size()!=next.fields().size()||!old.fields().isEmpty()&&!next.fields().isEmpty()
                    &&!old.fields().getFirst().id().equals(next.fields().getFirst().id())){
                    listScroll.reset();wheelAt=0;
                }
            }
            rearranged=System.nanoTime();
        }
        private float cardMotion(){
            return filterAt!=0||rearranged==0?1:ease(rearranged,270);
        }
        private float rowAlpha(long elapsed,int row){
            return PanelMetrics.smooth((elapsed-125-48*Math.max(0,row))/180f);
        }
        private int gridLeft(int index,float t){
            int left=listX+index%gridCols*cellWidth;
            if(t>=1)return left;
            var from=fromGrid.get(gridFields.get(index).id());
            return left+Math.round((1-t)*(from==null?14:(from%gridCols-index%gridCols)*cellWidth));
        }
        private int gridTop(int index,float t){
            int top=listY+index/gridCols*rowHeight-listScroll.position();
            if(t>=1)return top;
            var from=fromGrid.get(gridFields.get(index).id());
            return top+Math.round((1-t)*(from==null?8:(from/gridCols-index/gridCols)*rowHeight+listScroll.position()-previousScroll));
        }
        private void previewText(GuiGraphicsExtractor g,int right,Field field,String[] lines,float alpha,int dy){
            if(field==null||alpha<.04)return;
            centered(g,gameName(field),right+5,listY+6+dy,86,18,fade(GOLD,alpha));
            int top=listY+31+dy;
            for(String part:lines){label(g,part,right+10,top,76,fade(TEXT,alpha));top+=15;}
        }
        private void drawGames(GuiGraphicsExtractor g,int mx,int my){
            var grid=home(Part.GRID);
            g.pose().pushMatrix();grid.apply(g);
            mx=(int)Math.floor(grid.localX(mx));my=(int)Math.floor(grid.localY(my));
            int right=listX+listW,selected=-1;
            float t=cardMotion();
            g.enableScissor(listX,listY,right-9,listY+listH);
            long elapsed=filterAt==0?1000:(System.nanoTime()-filterAt)/1_000_000;
            boolean old=elapsed<125;
            var data=old?fadingGrid:gridFields;
            int scroll=old?previousScroll:listScroll.position();
            for(int i=t<1?0:scroll/rowHeight*gridCols;i<data.size();i++){
                int top=old?listY+i/gridCols*rowHeight-scroll:gridTop(i,t);
                if(top>=listY+listH){if(t==1)break;continue;}
                if(top+rowHeight<=listY)continue;
                int left=gridLeft(i,t),cw=cellWidth-3;
                var f=data.get(i);
                float opacity=old?1-PanelMetrics.smooth(elapsed/125f):rowAlpha(elapsed,i/gridCols-scroll/rowHeight);
                if(filterAt==0)opacity=1;
                if(opacity<=0)continue;
                boolean hot=!old&&opacity>.65&&inside(mx,my)&&mx>=left&&mx<left+cw&&my>=top&&my<top+rowHeight-3;
                WinterPanel.strip(g,left,top,cw,rowHeight-3,hot?HOVER:ROW,-1,PanelPrefs.Part.CARDS);
                if(hot)g.fill(left+6,top+rowHeight-5,left+cw-6,top+rowHeight-4,GOLD);
                int ix=PanelPrefs.compact?left+5:left+cw/2-8,iy=top+(PanelPrefs.compact?3:5);
                if(f.icon().equals("minecraft:baked_potato"))g.enableScissor(ix+1,iy,ix+16,iy+16);
                icon(g,f.icon(),ix,iy);
                if(f.icon().equals("minecraft:baked_potato"))g.disableScissor();
                var name=gameName(f);
                boolean game=f.id().startsWith("game_");
                boolean star=game&&hot&&mx>=left+cw-17&&my<top+17;
                if(game)Festival.star(g,left+cw-15,top+2,pinned(f),star);
                if(PanelPrefs.compact){
                    label(g,name,left+26,top+6,cw-118,hot?GOLD:TEXT);
                    centered(g,counts.getOrDefault(f,""),left+cw-93,top,70,22,MINT);
                }else{
                    centered(g,name,left,top+23,cw,18,hot?GOLD:TEXT);
                    label(g,counts.getOrDefault(f,""),left+4,top+4,cw/2-12,MINT);
                }
                if(opacity<1)g.fill(left,top,left+cw,top+rowHeight-3,fade(PanelPrefs.Part.BACK.winter()?0xff0e1e2a:0xff101b2a,1-opacity));
                if(!old&&selected<0&&f.id().equals(selectedGame))selected=i;
                if(hot&&t>=.94){
                    selected=i;
                    if(star)tooltip(pinned(f)?"取消收藏":"收藏并置顶",mx,my);
                    else if(pixels(name)>cw-4)tooltip(name,mx,my);
                }
            }
            g.disableScissor();
            track(g,right,listScroll,mx>=right-9&&mx<right);
            g.pose().popMatrix();
            if(total>0){
                g.pose().pushMatrix();home(Part.PREVIEW).apply(g);
                var f=gridFields.get(selected<0?Math.min(total-1,listScroll.position()/rowHeight*gridCols):selected);
                if(!f.equals(previewField)){
                    if(previewField==null||!previewField.id().equals(f.id())){
                        long time=System.nanoTime();
                        if(priorPreview==null||time-previewAt>=80_000_000L){
                            priorPreview=previewField;oldLines=previewLines;
                        }
                        previewAt=priorPreview==null?0:time;
                    }
                    if(!f.id().equals("game_"+pictureGame)){
                        picture=0;pictureAt=System.nanoTime();shownImage=fadingImage="";pictureGame=f.id().startsWith("game_")?f.id().substring(5):"";
                    }
                    selectedGame=f.id();preview(f);
                }
                WinterPanel.background(g,right+4,listY,88,listH,PanelPrefs.Part.PREVIEW);
                WinterPanel.frost(g,right+6,listY,84,0xffffffff);
                float progress=motion(previewAt,160);
                if(progress<1)previewText(g,right,priorPreview,oldLines,1-progress,0);
                else{priorPreview=null;oldLines=null;}
                previewText(g,right,previewField,previewLines,progress,0);
                gallery(g,right);
                g.pose().popMatrix();
            }
        }
        private UUID[] contacts=new UUID[0];
        private void directoryWidgets(){
            contacts=view().fields().stream().map(f->SocialPanel.contactId(f.id())).toArray(UUID[]::new);
            if(view().page().equals("lobby")){gameWidgets();return;}
            listX=x+9;listW=w-18;listY=y+37;listH=h-83;
            total=view().fields().size();rowHeight=36;
            listScroll.resize(listH,Math.ceilDiv(total,2)*rowHeight);
            int cursor=x+8;
            for(var b:view().buttons())if(!back(b)&&!b.action().equals("lobby")&&!b.action().startsWith("ui ")){
                button(b.label(),cursor,y+h-42,65,()->choose(b.action()));cursor+=68;
            }
            homeButton();

        }
        private void refreshIcon(int left,int top,int size){
            controls.add(new Control(left,top,size,size,"刷新",()->send(Frames.RESET),-3,null));
        }
        private void drawDirectory(GuiGraphicsExtractor g,int mx,int my){
            if(view().page().equals("lobby")){drawGames(g,mx,my);return;}
            int right=listX+listW;
            g.enableScissor(listX,listY,right-9,listY+listH);
            int cell=(listW-10)/2;
            if(total==0)centered(g,"暂无记录",listX,listY+25,listW,20,MUTED);
            for(int i=listScroll.position()/rowHeight*2;i<total;i++){
                int top=listY+i/2*rowHeight-listScroll.position();
                if(top>=listY+listH)break;
                int l=listX+i%2*cell;
                var field=view().fields().get(i);
                boolean hot=inside(mx,my)&&mx>=l&&mx<l+cell-4&&my>=top&&my<top+rowHeight-3;
                boolean danger=field.id().endsWith("party disband")||field.id().endsWith("party leave");
                WinterPanel.strip(g,l,top,cell-4,rowHeight-3,hot?HOVER:ROW);
                var connection=Minecraft.getInstance().getConnection();
                var info=i<contacts.length&&contacts[i]!=null&&connection!=null?connection.getPlayerInfo(contacts[i]):null;
                if(info==null)icon(g,field.icon(),l+6,top+8);
                else net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,info.getSkin(),l+6,top+8,16);
                label(g,field.label(),l+28,top+4,cell-45,danger?0xffff9797:hot?GOLD:TEXT);
                label(g,field.value(),l+28,top+18,cell-36,field.value().contains("新邀请")?GOLD:info==null?MUTED:0xff80dbc4);
                if(hot)tooltip(field.label()+" · "+field.value(),mx,my);
            }
            g.disableScissor();
            track(g,right,listScroll,mx>=right-9&&mx<right);
        }
        private int contentRows(){return chart==null?view().fields().size():chart.entries().size();}
        private final ListScroll listScroll=new ListScroll();
        private double wheelStart,wheelTarget,wheelVelocity;
        private long wheelAt;
        private void animateScroll(){
            if(wheelAt==0)return;
            long time=System.nanoTime();
            double dt=Math.max(0,(time-wheelAt)*1e-9);
            double error=wheelStart-wheelTarget,carry=wheelVelocity+32*error;
            double decay=Math.exp(-32*dt);
            wheelStart=wheelTarget+(error+carry*dt)*decay;
            wheelVelocity=(wheelVelocity-32*carry*dt)*decay;
            wheelAt=time;
            if(Math.abs(wheelStart-wheelTarget)<.08&&Math.abs(wheelVelocity)<3){
                wheelAt=0;wheelStart=wheelTarget;wheelVelocity=0;
            }
            listScroll.move(wheelStart);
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
            footer=view().buttons().stream().filter(b->b!=hall&&!b.action().equals("lobby")&&!back(b)&&!(players&&(b.action().startsWith("host interval ")||b.action().startsWith("limits ")||b.action().startsWith("mode ")||b.action().startsWith("pvp ")||b.action().startsWith("species ")))&&(!listing||
                (!b.action().startsWith("join ")&&!b.action().startsWith("occupied ")))).toList();
        }
        private void layoutLists(int bottom){
            listY=y+49;listH=Math.max(20,bottom-listY-5);
            infoW=view().page().equals("occupied")?0:(w-24)*(players?48:36)/100;
            if(hall!=null)button(hall.label(),x+8,listY+listH-20,infoW,()->choose(hall.action()));
            listX=x+8+(infoW==0?0:infoW+8);
            listW=x+w-8-listX;
            if(players)listH-=48;
            rosterColumns=players&&total>6?2:1;
            rowHeight=players?Math.clamp(listH/Math.max(1,Math.ceilDiv(total,rosterColumns)),18,26):34;
            listScroll.resize(listH,Math.ceilDiv(total,rosterColumns)*rowHeight);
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
            if(scroll.max()==0)return;
            card(g,right-7,listY,7,listH,0x990a1623);
            WinterPanel.scroll(g,right-7,listY+scroll.top(),scroll.thumb(),hover);
        }
        private int rosterColumns;
        private void drawRoom(GuiGraphicsExtractor g,int mx,int my){
            int left=x+8,right=listX+listW-10;
            int online=0,readyCount=0;
            var fields=view().fields();
            for(int i=first;i<fields.size();i++){
                var f=fields.get(i);
                if(!f.value().equals("掉线"))online++;
                if(f.icon().equals("minecraft:lime_dye"))readyCount++;
            }
            WinterPanel.strip(g,left,listY-19,infoW,16,HEADER);
            label(g,tr("房间设置","Room"),left+5,listY-15,64,GOLD);
            centered(g,limits==null?tr("成员","Member"):tr("房主","Host"),left+infoW-48,listY-19,46,16,MINT);
            WinterPanel.strip(g,listX,listY-19,right-listX,16,HEADER);
            label(g,tr("在线 ","Online ")+online+" / "+total,listX+5,listY-15,80,TEXT);
            centered(g,tr("准备 ","Ready ")+readyCount+" / "+total,right-84,listY-19,80,16,MINT);
            g.fill(listX,listY-3,listX+(right-listX)*readyCount/Math.max(1,total),listY-1,MINT);
            int line=listY;
            for(int i=0;i<first;i++){
                var f=fields.get(i);
                if(f.id().equals("rules")||f.id().equals("win")){
                    int cw=(w-20)/2,dx=left+(f.id().equals("win")?cw+4:0),py=listY+listH+4;
                    WinterPanel.strip(g,dx,py,cw,44,INFO);
                    label(g,f.label(),dx+5,py+3,cw-10,GOLD);
                    int j=0;
                    for(var text:wrapped(f.value(),cw-10)){
                        if(j==2)break;
                        small(g,text,dx+5,py+16+11*j++,TEXT);
                    }
                    if(mx>=dx&&mx<dx+cw&&my>=py&&my<py+44)tooltip(f.value(),mx,my);
                    continue;
                }
                boolean interactive=switch(f.id()){
                    case "mode"->cycle!=null;case "species"->profile!=null;
                    case "interval"->limits!=null&&limits[2]>0;case "pvp"->pvp!=null;case "capacity"->limits!=null;default->false;
                };
                int height=f.id().equals("sg_ready")?17:21;
                if(f.id().equals("capacity")&&limits!=null){
                    int half=infoW/2;
                    label(g,tr("低","−"),left+1,line+4,13,MUTED);
                    label(g,tr("高","+"),left+half+1,line+4,13,MUTED);
                }else{
                    int cut=f.id().equals("sg_ready")?56:34;
                    label(g,f.label(),left+3,line+4,cut-4,MUTED);
                    if(!interactive)label(g,value(f).split("\n",2)[0],left+cut,line+4,infoW-cut-2,TEXT);
                }
                if(mx>=left&&mx<left+infoW&&my>=line&&my<line+height)tooltip(f.label()+" · "+f.value(),mx,my);
                line+=height;
            }
            String status=fields.getFirst().value();int split=status.indexOf('\n');
            if(split>=0){
                String probability=status.substring(split+1);
                for(var text:wrapped(probability,infoW-5)){
                    if(line+10>listY+listH)break;
                    small(g,text,left+3,line,GOLD);line+=11;
                }
            }
            g.enableScissor(listX,listY,right,listY+listH);
            int cell=(right-listX)/rosterColumns;
            for(int i=listScroll.position()/rowHeight*rosterColumns;i<total;i++){
                int top=listY+i/rosterColumns*rowHeight-listScroll.position();
                if(top>=listY+listH)break;
                int col=listX+i%rosterColumns*cell;
                Field f=fields.get(first+i);
                boolean hot=mx>=col&&mx<col+cell&&my>=top&&my<top+rowHeight&&inside(mx,my);
                boolean marked=f.icon().equals("minecraft:lime_dye");
                WinterPanel.strip(g,col,top,cell-2,rowHeight-2,hot?HOVER:marked?PRIMARY:ROW);
                var connection=Minecraft.getInstance().getConnection();
                var info=connection==null?null:connection.getPlayerInfo(f.label());
                var skin=info==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin():info.getSkin();
                int cy=top+rowHeight/2-1,sz=Math.min(16,rowHeight-6);
                net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,skin,col+4,cy-sz/2,sz);
                String state=rosterColumns==1?f.value():marked?"✓":f.value().equals("掉线")?"×":"…";
                int statusWidth=pixels(state);
                label(g,f.label(),col+sz+8,cy-4,cell-sz-statusWidth-18,TEXT);
                label(g,state,col+cell-statusWidth-6,cy-4,statusWidth,marked?MINT:MUTED);
                if(hot)tooltip(f.label()+" · "+f.value()+(info!=null&&info.getLatency()>=0?" · "+info.getLatency()+" ms":""),mx,my);
            }
            g.disableScissor();track(g,listX+listW,listScroll,mx>=right);
        }
        private void renderLists(GuiGraphicsExtractor g,int mx,int my){
            int right=listX+listW;
            if(infoW>0){
                int left=x+8;
                WinterPanel.strip(g,left-1,listY-18,infoW,15,HEADER);
                WinterPanel.backgroundTint(g,left-1,listY,infoW,listH,0x88ffffff);
                label(g,players?"房间设置":"玩法说明",left+5,listY-15,infoW-7,GOLD);
                int top=listY;
                int infoBottom=listY+listH-(hall==null?0:24);
                g.enableScissor(left-1,listY,left+infoW,infoBottom);
                for(int i=0;i<first&&top<infoBottom;i++){
                    var f=view().fields().get(i);
                    int start=top;
                    {
                        label(g,f.label(),left+2,top,infoW-4,MUTED);
                        top+=11;
                        int bottom=infoBottom-(i+1<first?25:0);
                        for(var line:wrapped(value(f),infoW-4)){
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
                g.disableScissor();
            }
            WinterPanel.strip(g,listX,listY-18,listW-9,15,HEADER);
            label(g,players?"玩家列表 · "+total:"房间列表",listX+5,listY-15,listW-16,GOLD);
            g.enableScissor(listX,listY,right-9,listY+listH);
            int start=listScroll.position()/rowHeight;
            for(int i=start;i<total;i++){
                int top=listY+i*rowHeight-listScroll.position();
                if(top>=listY+listH)break;
                int index=first+i-windowStart;
                if(index<first||index>=view().fields().size())continue;
                var f=view().fields().get(index);
                boolean hover=inside(mx,my)&&mx>=listX&&mx<right-10&&my>=top&&my<top+rowHeight-3;
                roomRow(g,f,top,hover,mx,my);
                if(hover)tooltip(f.label()+" · "+value(f),mx,my);
            }
            g.disableScissor();
            track(g,right,listScroll,mx>=right-9&&mx<right);
        }
        private Api.Button option(Field f){
            String action=Lobby.action(f);
            for(var b:view().buttons())if(b.action().equals(action))return b;
            return null;
        }
        private int actionWidth(){return Math.clamp(listW/4,44,64);}
        private boolean onAction(double mx,double my,int top){
            int end=listX+listW-16;
            return mx>=end-actionWidth()&&mx<end&&my>=top+1&&my<top+18;
        }
        private void roomRow(GuiGraphicsExtractor g,Field f,int top,boolean hover,int mx,int my){
            int width=listW-11,bw=actionWidth(),bx=listX+width-5-bw;
            WinterPanel.strip(g,listX,top,width,31,hover?ICE:ROW);
            var action=option(f);
            boolean empty=f.id().equals("empty");
            int textW=width-14-(empty?0:bw+6);
            label(g,f.label(),listX+6,top+5,textW,TEXT);
            label(g,f.value(),listX+6,top+20,width-12,MUTED);
            if(empty)return;
            boolean hot=action!=null&&onAction(mx,my,top);
            WinterPanel.strip(g,bx,top+1,bw,17,action==null?DISABLED:hot?HOVER:PRIMARY);
            String name=action==null?"暂不可用":action.label();
            centered(g,name,bx,top+1,bw,17,action==null?MUTED:hot?GOLD:TEXT);
        }
        @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
            var panel=home(Part.PANEL);
            double sx=panel.localX(e.x()/zoom()),sy=panel.localY(e.y()/zoom());
            if(e.button()==0&&view().page().equals("settings")&&Math.abs(sx-x-w/2)<=28&&sy>=y+6&&sy<y+26
                &&view().buttons().stream().anyMatch(b->b.action().equals("settings"))){
                choose("settings");return true;
            }
            if(view().page().equals("vote")){
                if(e.button()==0&&voteBack()&&sx>=x+11&&sx<x+w-17&&sy>=y+h-28&&sy<y+h-8){
                    choose("room");return true;
                }
                int i=voteAt(sx,sy);
                if(e.button()==0&&i>=0&&(view().deadline()==0||now()<view().deadline())){
                    String id=view().fields().get(i).id().substring(4);
                    if(allowedVote(id))choose("vote "+id);
                }
                return true;
            }
            if(view().page().equals("lobby")&&e.button()==0){
                var preview=home(Part.PREVIEW);
                double px=preview.localX(sx)-listX-listW,py=preview.localY(sy)-listY;
                if(total>0&&px>=4&&px<92&&py>=listH-74&&py<listH){
                    picture+=px<48?-1:1;pictureAt=System.nanoTime();return true;
                }
            }
            if(editor()&&e.button()==0&&layoutPress(sx,sy,(e.modifiers()&1)!=0))return true;
            if(e.button()==0&&sx>=x+8&&sx<x+29&&sy>=y+6&&sy<y+26&&gift()){
                GiftHat.newYear=PanelPrefs.Part.TOP.newYear();GiftHat.wearing=!GiftHat.wearing;
                if(ClientPlayNetworking.canSend(Wire.Hat.TYPE)&&Minecraft.getInstance().player!=null)
                    ClientPlayNetworking.send(new Wire.Hat(Minecraft.getInstance().player.getUUID(),GiftHat.wearing?(GiftHat.newYear?2:1):0));
                greeting=System.nanoTime();PanelPrefs.click();
                return true;
            }
            if(e.button()==0&&view().page().equals("settings")&&category==2){
                var part=themeAt(sx,sy);
                if(part!=null){part.toggle();PanelPrefs.click();return true;}
            }
            if(charmEditor)typing=false;
            if((!CharmSet.items().isEmpty()||charmEditor)&&e.button()==0&&ornaments.press(sx,sy))return true;
            double mx=sx,my=sy;
            if(e.button()==0){
                clicked=System.nanoTime();hitX=(int)mx;hitY=(int)my;
                if(editing>=0&&!controls.get(input[editing]).contains(mx,my)){
                    if(!digits.isEmpty()&&allowed(limitAction(editing,Integer.parseInt(digits)))&&Integer.parseInt(digits)!=limits[editing]){
                        change(editing,Integer.parseInt(digits));return true;
                    }
                    editing=-1;
                }
                focus=-1;
                for(var control:controls)if(position(control,motion(rearranged,210)).contains(controlTransform(control).localX(mx),controlTransform(control).localY(my))){
                    if(charmEditor&&control.index()==-5&&(!pendingSkin.isEmpty()||startDrag(mx,my)))return true;
                    if(control.action()!=null){
                        if(control.index()!=-6)PanelPrefs.click();
                        control.action().run();
                    }
                    return true;
                }
            }
            if(charmEditor&&pendingSkin.isEmpty()&&e.button()==0&&startDrag(mx,my))return true;
            var grid=home(Part.GRID);
            mx=grid.localX(mx);my=grid.localY(my);
            if(integrated&&e.button()==0&&inside(mx,my)){reportClick(mx,my);return true;}
            if((listing||directory)&&e.button()==0&&inside(mx,my)){
                int right=listX+listW;
                if(mx>=right-9){wheelAt=0;return listScroll.press(my-listY);}
                if(directory){
                    int dy=(int)(my-listY+listScroll.position());
                    if(filterAt!=0&&rowAlpha((System.nanoTime()-filterAt)/1_000_000,dy/rowHeight-listScroll.position()/rowHeight)<.65f)return true;
                    int i=dy/rowHeight;
                    if(Lobby.tiles(view().page())){
                        int cell=(listW-10)/2,dx=(int)(mx-listX);
                        if(dx<0||dx>=cell*2||dx%cell>=cell-4||dy%rowHeight>=rowHeight-3)return true;
                        i=i*2+dx/cell;
                    }
                    if(view().page().equals("lobby")){
                        float t=cardMotion();
                        if(t<1){
                            for(int k=total-1;k>=0;k--){
                                double px=mx-gridLeft(k,t),py=my-gridTop(k,t);
                                if(px<0||px>=cellWidth-3||py<0||py>=rowHeight-3)continue;
                                String key=gridFields.get(k).id();
                                if(key.startsWith("game_")){PanelPrefs.click();choose((px>=cellWidth-20&&py<17?"star ":"detail ")+key.substring(5));}
                                break;
                            }
                            return true;
                        }
                        int dx=(int)(mx-listX);
                        if(mx<listX||dx>=cellWidth*gridCols||dx%cellWidth>=cellWidth-3||dy%rowHeight>=rowHeight-3)return true;
                        i=i*gridCols+dx/cellWidth;
                        if(i<total&&dx%cellWidth>=cellWidth-20&&dy%rowHeight<17){
                            var id=gridFields.get(i).id();
                            if(id.startsWith("game_")){PanelPrefs.click();choose("star "+id.substring(5));}
                            return true;
                        }
                    }
                    if(i>=0&&i<total){var b=option((view().page().equals("lobby")?gridFields:view().fields()).get(i));if(b!=null){PanelPrefs.click();choose(b.action());}}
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
            if(e.button()==0&&moving&&editor()){layoutDrag(e.x()/zoom(),e.y()/zoom());return true;}
            var outer=home(Part.PANEL);
            double px=outer.localX(e.x()/zoom()),py=outer.localY(e.y()/zoom());
            if(e.button()==0&&(dragSlot>=0||dragPreset>=0)){updateDrag(e.x()/zoom(),e.y()/zoom());return true;}
            if(e.button()==0&&ornaments.drag(px,py))return true;
            if((listing||directory||integrated)&&e.button()==0&&listScroll.drag(home(Part.GRID).localY(py)-listY))return true;
            return super.mouseDragged(e,dx,dy);
        }
        @Override public boolean mouseReleased(MouseButtonEvent e){
            if(moving&&e.button()==0){moving=false;if(dirty)saveLayout();return true;}
            if(e.button()==0&&(dragSlot>=0||dragPreset>=0)){dropCharm(e.x()/zoom(),e.y()/zoom());return true;}
            if(e.button()==0&&ornaments.release())return true;
            listScroll.release();
            return super.mouseReleased(e);
        }
        @Override protected void init() {
            if(base==null) return;
            controls.clear();focus=-1;editing=-1;
            int width=canvasWidth(),height=canvasHeight();
            var frame=PanelFlow.fit(width,height);
            x=frame.x();y=frame.y();w=frame.w();h=frame.h();
            boolean history=view().page().equals("history");
            chart=CareerChart.read(view());
            ring=chart!=null&&view().page().equals("profile")?CareerRing.of(Long.parseLong(chart.values()[0]),Long.parseLong(chart.values()[1])):null;
            dragging=false;dragSlot=dragPreset=-1;
            if(!view().page().equals("settings")){charmEditor=typing=false;category=0;channel=null;tabAt=0;}
            if(!CharmSet.items().isEmpty()||charmEditor)ornaments.layout(x+w,y,h,width,height);
            integrated=false;
            if(view().page().equals("vote")){
                listing=players=directory=false;rows=capacity=1;buttonPage=offset=0;
                if(voteDeadline!=view().deadline())voteFirst=0;
                voteDeadline=view().deadline();
                voteFirst=Math.clamp(voteFirst,0,Math.max(0,view().fields().size()-voteRows()));
                return;
            }
            if(view().page().equals("contest")){
                listing=players=directory=false;rows=capacity=1;buttonPage=offset=0;
                int count=view().buttons().size()-1;
                int cols=count<=5?1:5;
                int step=cols==1?Math.min(32,(h-96)/5):Math.min(24,(h-96)/Math.max(1,(count+4)/5));
                int cell=(w-24)/cols;
                for(int i=0;i<count;i++){
                    var b=view().buttons().get(i);
                    int left=x+12+i%cols*cell,top=y+55+i/cols*step;
                    controls.add(new Control(left+19,top,cell-22,step-2,b.label(),()->choose(b.action()),-2,null));
                }
                button("关闭",x+w/2-34,y+h-31,68,()->choose("dismiss"));
                return;
            }
            if(view().page().equals("settings")){settingsWidgets();return;}
            if(view().buttons().stream().anyMatch(Panel::back)){
                boolean rooms=view().page().equals("detail")||view().page().equals("room");
                if(rooms)refreshIcon(x+6,y+5,19);
                button("← 返回",x+(rooms?28:6),y+5,38,()->choose("back"));
            }
            integrated=ring!=null&&view().fields().stream().anyMatch(f->f.id().equals("section_points"));
            if(integrated){prepareReport();return;}
            directory=view().page().equals("lobby")||Lobby.tiles(view().page());
            listing=false;
            if(directory){players=false;directoryWidgets();return;}
            setupLists();
            if(players)footer=footer.stream().sorted(Comparator.comparingInt(b->{
                String a=b.action();
                if(a.equals("ready")||a.equals("unready"))return 0;
                if(a.startsWith("host practice "))return 1;
                return a.equals("leave")?3:2;
            })).toList();
            columns=view().page().equals("confirm")?2:players?PanelFlow.roomColumns(footer.size()):chart!=null?Math.max(1,footer.size()):w>=285?3:2;
            int buttonCount=footer.size();
            int buttonRows=Math.min(3,Math.max(listing?0:1,(buttonCount+columns-1)/columns));
            capacity=Math.max(1,columns*buttonRows);
            // Preserve a dedicated line for the room actions, and a separate stamp below every footer.
            int bw=(w-16)/columns,by=y+h-45-buttonRows*22;
            if(listing){layoutLists(by);settings();}
            matches=null;
            if(history)prepareHistory();
            rows=Math.max(1,chart!=null?(by-y-(ring==null?93:129))/(ring==null?12:14):matches!=null?(by-y-64)/36:(by-y-38)/23);
            offset=Math.clamp(offset,0,Math.max(0,contentRows()-rows));
            buttonPage=Math.clamp(buttonPage,0,Math.max(0,(buttonCount-1)/capacity));
            for(int i=0;i<capacity && buttonPage*capacity+i<buttonCount;i++) {
                var option=footer.get(buttonPage*capacity+i);
                int bx=x+8+i%columns*bw;
                int size=bw-2;
                if(players){
                    int gap=4;
                    int usable=w-16-(columns-1)*gap;
                    int col=i%columns;
                    bx=x+8+usable*col/columns+gap*col;
                    size=usable*(col+1)/columns-usable*col/columns;
                }
                if(option.action().equals("confirm")||option.action().equals("cancel"))
                    controls.add(new Control(bx,by+i/columns*22,size,20,option.label(),()->choose(option.action()),-2,option));
                else button(option.label(),bx,by+i/columns*22,size,()->choose(option.action()));
            }
            int bottom=y+h-43;
            if(hud())button("继续",x+w-64,bottom,56,this::onClose);else homeButton();
            if(!listing&&contentRows()>rows) {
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
            if(view().page().equals("vote")){
                voteFirst=Math.clamp(voteFirst-(int)Math.signum(dy),0,Math.max(0,view().fields().size()-voteRows()));
                return true;
            }
            if(editor()){resizePart((int)Math.signum(dy)*5);return true;}
            if(channel==PanelPrefs.Channel.MUSIC){
                if(mixPages()>1){audioPage=Math.clamp(audioPage-(int)Math.signum(dy),0,mixPages()-1);rebuildWidgets();}
                return true;
            }
            if(channel!=null&&!audioGames.isEmpty()){
                audioPage=Math.clamp(audioPage-(int)Math.signum(dy),0,(audioGames.size()-1)/8);rebuildWidgets();return true;
            }
            if(charmEditor){
                if(dragSlot<0&&dragPreset<0&&overShelf(mouseX/zoom(),mouseY/zoom())){
                    int next=Math.clamp(charmRows[charmTab]-(int)Math.signum(dy),0,lastRow());
                    if(next!=charmRows[charmTab]){charmRows[charmTab]=next;rebuildWidgets();}
                }
                return true;
            }
            if(listing||directory||integrated){
                var panel=home(Part.PANEL);var grid=home(Part.GRID);
                mouseX=grid.localX(panel.localX(mouseX/zoom()));mouseY=grid.localY(panel.localY(mouseY/zoom()));
                if(!inside(mouseX,mouseY))return false;
                if(mouseX<listX)return false;
                animateScroll();
                if(wheelAt==0){wheelStart=listScroll.position();wheelVelocity=0;}
                wheelTarget=Math.clamp((wheelAt==0?wheelStart:wheelTarget)-dy*rowHeight/2,0,listScroll.max());
                if((wheelTarget-wheelStart)*wheelVelocity<0)wheelVelocity=0;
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
            checkFont();
            animateScroll();
            if(exitingCard!=null){
                float exit=ease(exitingAt,215);
                if(exit>=1)exitingCard=null;
                else readyCard(g,exitingCard,exit);
            }
            var panel=home(Part.PANEL);
            panel.apply(g);
            mx=(int)Math.floor(panel.localX(mx));my=(int)Math.floor(panel.localY(my));
            pendingTip=null;
            int left=x,top=y,width=w,height=h;
            float progress=motion(shown,165);
            card(g,left-2,top+2,width+4,height+2,0x30070e19);
            card(g,left-1,top-1,width+2,height+2,PanelPrefs.Part.BACK.winter()?0xff77684a:0xffbc9754);
            WinterPanel.background(g,left,top,width,height);
            g.enableScissor(left+2,top+1,left+width-2,top+height-1);
            g.pose().pushMatrix();
            try{

                float opening=departing.isEmpty()?1:motion(departAt,280);
                if(opening<1)g.enableScissor(left,top,left+Math.max(1,Math.round(width*opening)),top+height);
                drawPanel(g,mx,my);
                if(opening<1){
                    card(g,left,top,width,height,fade(0xff101b2a,.62f*(1-opening)));
                    g.disableScissor();
                }
                if(!departing.isEmpty()){
                    float out=motion(departAt,180);
                    if(opening>=1)departing=List.of();
                    else{
                        g.pose().translate(-85*out,0);
                        for(var old:departing)old.draw(g,-999,-999,false);
                    }
                }
            }finally{
                g.pose().popMatrix();
                g.disableScissor();
            }
            if(progress<1)card(g,left,top,width,height,fade(0xff101b2a,.54f*(1-progress)));
            WinterPanel.trim(g,left,top,width,height,(System.nanoTime()-opened)*1e-9);
            if(!CharmSet.items().isEmpty()||charmEditor){
                ornaments.layout(left+width,top,height,canvasWidth(),canvasHeight());
                String charm=ornaments.draw(g,mx,my);
                if(charm!=null)tooltip(charm,mx,my);
            }
            if(waiting!=0){
                String status=retryAt!=0?"等待超时 · 点击刷新或 Esc 关闭":
                    !pendingBrowse.isEmpty()?"处理中 · 已记录导航":"处理中…";
                int sw=Math.min(width-48,pixels(status)+42);
                int sx=left+(width-sw)/2;
                WinterPanel.strip(g,sx,top+height-16,sw,14,HEADER);
                if(PanelPrefs.Part.TOP.winter()){WinterPanel.twig(g,sx+2,top+height-12,-1);WinterPanel.twig(g,sx+sw-16,top+height-12,-1);}
                centered(g,status,sx,top+height-16,sw,14,retryAt==0?MINT:GOLD);
            }else if(progress>=1)drawTip(g);
            if(greeting!=0&&System.nanoTime()-greeting<3000000000L)unwrap(g);
        }
        private void unwrap(GuiGraphicsExtractor g){
            g.nextStratum();
            float t=PanelPrefs.reduce?1:PanelMetrics.smooth((System.nanoTime()-greeting-160000000L)/420000000f);
            int mid=x+w/2,cy=y+h/2-8;
            float alpha=motion(greeting,150)*(1-PanelMetrics.smooth((System.nanoTime()-greeting-2650000000L)/350000000f));
            if(PanelPrefs.reduce)alpha=1;
            card(g,mid-93,cy-55,186,120,fade(0xfa0b1926,alpha));
            if(alpha<.15)return;
            int red=fade(0xffca384c,alpha),gold=fade(GOLD,alpha),white=fade(0xfffffaf0,alpha);
            if(!GiftHat.wearing)t=1-t;
            if(t>.06){
                int py=cy+6-Math.round(t*28);
                g.fill(mid-10,py-7,mid+11,py+3,red);
                g.fill(mid-7,py-11,mid+13,py-6,red);
                g.fill(mid+8,py-8,mid+15,py-3,red);
                g.fill(mid+12,py-5,mid+18,py+1,white);
                g.fill(mid-12,py+1,mid+12,py+6,white);
                for(int i=0;i<8;i++){
                    double a=i*Math.PI/4;
                    int px=mid+(int)((20+40*t)*Math.cos(a)),sy=cy-12+(int)((8+23*t)*Math.sin(a));
                    g.fill(px-2,sy,px+3,sy+1,gold);g.fill(px,sy-2,px+1,sy+3,gold);
                }
            }
            g.fill(mid-18,cy,mid+18,cy+23,red);g.fill(mid-4,cy,mid+4,cy+23,gold);
            g.pose().pushMatrix();
            g.pose().translate(mid-35*t,cy-4-23*t);g.pose().rotate(-.68f*t);
            g.fill(-21,-5,21,4,red);g.fill(-4,-6,4,4,gold);
            g.fill(-10,-10,-4,-5,gold);g.fill(4,-10,10,-5,gold);
            g.pose().popMatrix();
            if(GiftHat.wearing?t>.45:t<.55){
                centered(g,GiftHat.newYear?(GiftHat.wearing?"元旦快乐！":"已摘下元旦帽"):(GiftHat.wearing?"圣诞快乐！":"已摘下圣诞帽"),mid-90,cy+27,180,15,gold);
                centered(g,GiftHat.newYear?(GiftHat.wearing?"这顶元旦帽送给你！":"再点灯笼就能戴上"):(GiftHat.wearing?"这顶圣诞帽送给你！":"再点礼盒就能戴上"),mid-90,cy+43,180,15,white);
            }
        }
        private CareerChart chart;
        private CareerRing ring;
        private boolean integrated;
        private record Line(int top,int height,String name,String value,String detail,float share,String part){}
        private final List<Line> report=new ArrayList<>();
        private int reportHeight;
        private final Map<Integer,MatchCard> matchRows=new HashMap<>();
        private final Map<Integer,Long> revealAt=new HashMap<>();
        private String pointRules;
        private record Slice(int x,int y,int end,int color){}
        private final List<Slice> clockRing=new ArrayList<>();
        private final List<Line> durations=new ArrayList<>();
        private static final int[] tones={0xff75dfc2,0xff79bffc,0xffffc878,0xffe499b5,0xffac9dfa,0xffa4d67f,0xff7ad9f2,0xffe3a86c,0xffbf8bde,0xffb1bdef};
        private void buildClock(){
            clockRing.clear();
            for(int py=-25;py<=25;py++){
                int last=0,start=-25;
                for(int px=-25;px<=26;px++){
                    int d=px*px+py*py,color=0;
                    if(d<=625&&d>=256){
                        double angle=(Math.atan2(px,-py)/(2*Math.PI)+1)%1;
                        color=0xff485a73;
                        for(int j=0;j<durations.size();j++){
                            angle-=durations.get(j).share;
                            if(angle<0){color=tones[j%tones.length];break;}
                        }
                    }
                    if(color!=last){
                        if(last!=0)clockRing.add(new Slice(start,py,px,last));
                        start=px;last=color;
                    }
                }
            }
        }
        private void clockChart(GuiGraphicsExtractor g,int py,int width,int mx,int my){
            int cx=listX+36,cy=py+31;
            for(var s:clockRing)g.fill(cx+s.x,cy+s.y,cx+s.end,cy+s.y+1,s.color);
            centered(g,"时长",cx-16,cy-7,32,14,TEXT);
            int a=(width-70)/2;
            for(int j=0;j<durations.size();j++){
                var row=durations.get(j);
                int l=listX+68+j%2*a,t=py+3+j/2*12;
                g.fill(l,t+2,l+5,t+7,tones[j%tones.length]);
                label(g,row.name,l+8,t,a-50,TEXT);
                label(g,Math.round(row.share*1000)/10f+"%",l+a-43,t,42,MUTED);
                if(mx>=l&&mx<l+a&&my>=t&&my<t+12)tooltip(row.detail,mx,my);
            }
            if(durations.isEmpty())label(g,"暂无对局时长",listX+69,cy-4,width-82,MUTED);
            if(Math.abs(mx-cx)<27&&Math.abs(my-cy)<27)tooltip("本组游戏占累计在线参赛时长的比例，灰色为其他游戏",mx,my);
        }
        private void historyLine(GuiGraphicsExtractor g,MatchCard m,int py,int width,boolean hot,int mx,int my){
            boolean title=m==null;
            String[] fields=title?null:m.context().split(" · ",3);
            int cut=title?-1:m.detail().lastIndexOf(" · 获胜条件：");
            String condition=cut<0?"未记录":m.detail().substring(cut+" · 获胜条件：".length());
            int a=width*28/100,b=width*20/100,c=width*12/100,e=width*14/100;
            int lx=listX+5;
            int ink=title?MUTED:m.color();
            label(g,title?"游戏 / 模式":m.game(),lx,py+4,a-8,title?MUTED:TEXT);
            if(!title)label(g,fields[0],lx,py+17,a-8,MUTED);
            label(g,title?"时间":m.date().length()==16?m.date().substring(5):m.date(),lx+a,py+4,b-6,title?MUTED:TEXT);
            if(!title)label(g,fields[2],lx+a,py+17,b-6,MUTED);
            label(g,title?"胜负":m.result(),lx+a+b,py+4,c-4,ink);
            int available=width-a-b-c-e-6;
            String first=title?"条件":font.plainSubstrByWidth(condition,available);
            label(g,first,lx+a+b+c,py+4,available,title?MUTED:TEXT);
            if(!title&&first.length()<condition.length())label(g,condition.substring(first.length()),lx+a+b+c,py+17,available,MUTED);
            label(g,title?"房间":fields[1],listX+width-e,py+4,e-3,title?MUTED:TEXT);
            if(!title){
                g.fill(listX,py+3,listX+2,py+27,ink);
                if(hot)tooltip(m.game()+" · "+m.context()+" · "+m.date()+" · "+m.result()+" · "+m.detail(),mx,my);
            }
        }
        private void line(int height,String name,String value,String detail,float share,String part){
            report.add(new Line(reportHeight,height,name,value,detail,share,part));reportHeight+=height;
        }
        private record Winner(String place,String name,String points,int rank){}
        private final List<Winner> podium=new ArrayList<>(3);
        private void podium(GuiGraphicsExtractor g,int top,int width,int mx,int my){
            int cell=(width-8)/3;
            for(int i=0;i<podium.size();i++){
                Winner winner=podium.get(i);
                int rank=winner.rank;
                int tint=rank==1?0xffffda76:rank==2?0xffd3e5f4:0xffeda879;
                int side=i==0?1:i==1?0:2;
                int l=listX+4+side*cell,base=top+96;
                int height=rank==1?48:rank==2?35:26;
                int t=base-height,cx=l+cell/2;
                boolean hot=mx>=l&&mx<l+cell&&my>=top&&my<base;
                card(g,l+2,t,cell-4,height,blend(0xff162739,tint,hot?.38f:.24f));
                g.fill(l+4,t,l+cell-4,t+2,tint);
                g.fill(l+5,t+3,l+7,base-4,fade(tint,.32f));
                if(rank==1){
                    g.fill(cx-8,t-31,cx+8,t-26,tint);
                    for(int k=-1;k<=1;k++)g.fill(cx+7*k-1,t-(k==0?36:34),cx+7*k+1,t-30,tint);
                }
                g.pose().pushMatrix();
                g.pose().translate((float)cx,(float)t-14);
                float scale=rank==1?1.35f:1.15f;
                g.pose().scale(scale,scale);
                int room=(int)((cell-6)/scale);
                centered(g,winner.name,-room/2,-8,room,16,hot?TEXT:tint);
                g.pose().popMatrix();
                centered(g,winner.place,l,t+2,cell,13,tint);
                centered(g,winner.points,l,base-14,cell,13,TEXT);
                if(hot)tooltip(winner.place+" · "+winner.name+" · "+winner.points+" · "+pointRules,mx,my);
            }
        }
        private void homeButton(){
            for(var b:view().buttons())if(b.action().equals("lobby")){
                controls.add(new Control(x+w-65,y+h-42,57,20,tr("返回主城","To hub"),()->choose("lobby"),-2,b));break;
            }
        }
        private void prepareReport(){
            homeButton();
            listing=directory=players=false;
            listX=x+8;listY=y+31;listW=w-16;listH=h-78;rowHeight=34;
            report.clear();podium.clear();matchRows.clear();durations.clear();revealAt.clear();pointRules="";reportHeight=85;rows=100;offset=0;
            line(23,tr("各游戏表现","Performance"),tr("场次  ·  胜场  ·  胜率","Games  ·  Wins  ·  Rate"),"",-1,"profile");
            for(var row:chart.entries())line(21,row.name(),row.first()+"  ·  "+row.second()+"  ·  "+row.last(),row.tip(),(float)row.fraction(),"");
            if(chart.entries().isEmpty())line(21,tr("暂无对局","No games yet"),"","",-1,"");
            String part="";
            int high=1;
            var sections=new ArrayList<>(view().fields());
            sections.sort(Comparator.comparingInt(f->f.id().equals("section_points")||f.id().startsWith("points_")?1:0));
            for(var f:sections){
                if(f.id().startsWith("section_")){
                    part=f.id().substring(8);
                    line(27,f.label(),"","",-1,part);
                    if(part.equals("history"))line(19,"","","",-1,"");
                    if(part.equals("playtime"))line(66,"","","",-1,"");
                }else if(!part.isEmpty()&&f.id().startsWith(part+"_")){
                    String key=f.id().substring(part.length()+1);
                    if(part.equals("points")&&key.equals("scope")){pointRules=f.value();continue;}
                    float share=-1;
                    if(key.startsWith("rank")){
                        int score=parseScore(f.value());
                        high=Math.max(high,score);share=(float)score/high;
                        if(key.equals("rank0")||key.equals("rank1")||key.equals("rank2")){
                            int split=f.label().indexOf(" · ");
                            if(split>0){
                                String place=f.label().substring(0,split);
                                int ranking=place.equals("第 1 名")?1:place.equals("第 2 名")?2:3;
                                if(podium.isEmpty())line(102,"","","",-1,"");
                                podium.add(new Winner(place,f.label().substring(split+3),f.value(),ranking));
                                continue;
                            }
                        }
                    }
                    if(key.startsWith("spent")){
                        int split=f.value().indexOf(" · "),end=f.value().indexOf('%');
                        if(split>=0&&end>split+3)try{share=Float.parseFloat(f.value().substring(split+3,end))/100f;}catch(NumberFormatException ignored){}
                    }
                    String tip=f.label()+" · "+f.value();
                    if(key.startsWith("match")){
                        var m=MatchCard.from(f);
                        if(m!=null){matchRows.put(reportHeight,m);line(32,"","","",-1,"");continue;}
                    }
                    line(22,f.label(),f.value(),tip,share,"");
                    if(key.startsWith("spent")&&share>0)durations.add(report.getLast());
                }
            }
            buildClock();listScroll.resize(listH,reportHeight+6);
        }
        private static int parseScore(String value){
            try{return Integer.parseInt(value.split(" ")[0]);}catch(NumberFormatException ignored){return 0;}
        }
        private String paging(String part,boolean next){
            if(part.isEmpty())return null;
            for(var b:view().buttons())if(b.action().startsWith("inline "+part+" ")&&b.label().equals(next?"下一组":"上一组"))return b.action();
            return null;
        }
        private void reportClick(double mx,double my){
            int right=listX+listW-10;
            if(mx>=right){wheelAt=0;listScroll.press(my-listY);return;}
            int pos=(int)(my-listY)+listScroll.position();
            for(var row:report)if(!row.part.isEmpty()&&pos>=row.top&&pos<row.top+row.height&&mx>=right-54){
                String action=paging(row.part,mx>=right-27);if(action!=null)choose(action);return;
            }
        }
        private void drawReport(GuiGraphicsExtractor g,int mx,int my){
            int top=listY-listScroll.position(),width=listW-11,right=listX+width;
            g.enableScissor(listX,listY,right,listY+listH);
            if(listScroll.position()<84){
                g.pose().pushMatrix();g.pose().translate(0f,top-y-28f);
                label(g,chart.warning().isEmpty()?chart.title():chart.warning(),listX+4,y+30,width-8,GOLD);
                drawRing(g,listX,width);g.pose().popMatrix();
            }
            for(var row:report){
                int py=top+row.top;
                if(py>=listY+listH)break;
                if(py+row.height<=listY)continue;
                boolean hot=inside(mx,my)&&my>=py&&my<py+row.height;
                boolean heading=!row.part.isEmpty();
                WinterPanel.strip(g,listX,py,width,row.height-2,heading?HEADER:hot?HOVER:ROW);
                if(row.height==102){podium(g,py,width,mx,my);continue;}
                if(row.height==66){clockChart(g,py,width,mx,my);continue;}
                if(row.height==19||row.height==32){historyLine(g,matchRows.get(row.top),py,width,hot,mx,my);continue;}
                if(hot&&(row.part.equals("points")||row.name.equals("我的积分"))&&!pointRules.isEmpty())tooltip(pointRules,mx,my);
                int lx=listX+6,col=lx+width/3;
                label(g,row.name,lx,py+5,width/3-6,heading?GOLD:TEXT);
                label(g,row.value,col,py+5,right-col-(heading?58:6),heading?MUTED:MINT);
                if(row.share>0){
                    float fill=motion(revealAt.computeIfAbsent(row.top,k->System.nanoTime()),650);
                    g.fill(col,py+16,right-6,py+18,0xff38495c);
                    g.fill(col,py+16,col+Math.round((right-col-6)*row.share*fill),py+18,MINT);
                }
                if(heading){
                    for(int k=0;k<2;k++)if(paging(row.part,k==1)!=null){
                        int bx=right-53+26*k;
                        WinterPanel.strip(g,bx,py+2,23,17,BUTTON);
                        centered(g,k==0?"‹":"›",bx,py+2,23,17,TEXT);
                    }
                }else if(hot&&!row.detail.isEmpty())tooltip(row.detail,mx,my);
            }
            g.disableScissor();track(g,listX+listW,listScroll,mx>=right);
        }
        private void drawRing(GuiGraphicsExtractor g,int l,int width){
            int cx=l+40,cy=y+77;
            WinterPanel.strip(g,l,y+45,width,64,ROW);
            int win=PanelPrefs.Part.BUTTON.winter()?0xff78e6bf:0xff77c5ff;
            int other=ring.empty()?0xff415668:0xff7386a6;
            for(var s:ring.spans())g.fill(cx+s.left(),cy+s.y(),cx+s.right(),cy+s.y()+1,s.win()?win:other);
            centered(g,chart.values()[2],cx-21,cy-7,42,14,TEXT);
            int start=l+81,cell=(width-85)/3;
            for(int i=0;i<3;i++){
                int a=start+i*cell;
                int color=i==0?TEXT:i==1?win:other;
                if(i>0)g.fill(a+4,cy-12,a+9,cy-7,color);
                centered(g,i==0?"总场次":i==1?"胜场":"其他场次",a+7,cy-17,cell-7,14,MUTED);
                centered(g,i==2?ring.other():chart.values()[i],a,cy,cell,15,i==2?TEXT:color);
            }
            if(chart.entries().size()>rows)
                centered(g,(offset+1)+"–"+Math.min(chart.entries().size(),offset+rows)+" / "+chart.entries().size(),x+65,y+h-43,w-130,20,MUTED);
        }
        private void drawChart(GuiGraphicsExtractor g,int mx,int my){
            int l=x+8,width=w-16,r=l+width;
            boolean board=chart.board(),time=view().page().equals("playtime");
            String notice=chart.warning();
            label(g,notice.isEmpty()?chart.title():notice,l+3,y+31,width-6,notice.isEmpty()?TEXT:GOLD);
            if(my>=y+29&&my<y+43&&mx>=l&&mx<r)tooltip(chart.title()+" "+notice,mx,my);
            if(ring!=null)drawRing(g,l,width);
            else for(int i=0;i<3;i++){
                int a=l+i*width/3,b=l+(i+1)*width/3-2;
                WinterPanel.strip(g,a,y+45,b-a,28,i==2?PRIMARY:HEADER);
                centered(g,chart.captions()[i],a,y+46,b-a,12,MUTED);
                centered(g,chart.values()[i],a,y+58,b-a,14,i==1?GOLD:MINT);
            }
            int head=y+(ring==null?75:111);
            int col=l+width/3,bar=board?col+10:col+94,end=r-55;
            label(g,board?"名次      玩家":"游戏",l+7,head+2,110,MUTED);
            if(time)centered(g,"累计时长",col,head,90,14,MUTED);
            else if(!board){
                centered(g,"场次",col,head,44,14,MUTED);
                centered(g,"胜场",col+44,head,44,14,MUTED);
            }
            label(g,time?"时长占比":board?"积分对比 · 本组":"胜率",bar,head+2,end-bar,MUTED);
            centered(g,board?"积分":"百分比",end,head,54,14,MUTED);
            int n=chart.entries().size();
            if(n==0)centered(g,board?"暂无排名":"完成一局后，这里会显示各游戏表现",l,head+22,width,52,MUTED);
            int step=Math.clamp((y+h-69-head-16)/Math.max(1,Math.min(n,rows)),ring==null?12:14,23);
            float grow=ease(shown,390);
            for(int i=0;i<rows&&offset+i<n;i++){
                var row=chart.entries().get(offset+i);
                int top=head+16+i*step,cy=top+(step-1)/2;
                boolean hot=mx>=l&&mx<r&&my>=top&&my<top+step;
                WinterPanel.strip(g,l,top,width,step-1,hot?HOVER:ROW);
                int color=board?switch(row.first()){
                    case "#1"->GOLD;case "#2"->0xffdae8fa;case "#3"->0xffedaa80;default->MINT;
                }:MINT;
                if(board){
                    centered(g,row.first(),l,top,40,step-1,color);
                    label(g,row.name(),l+41,cy-5,bar-l-45,TEXT);
                }else{
                    label(g,row.name(),l+7,cy-5,col-l-10,TEXT);
                    centered(g,row.first(),col,top,time?90:44,step-1,time?GOLD:TEXT);
                    if(!time)centered(g,row.second(),col+44,top,44,step-1,GOLD);
                }
                card(g,bar,cy-2,end-bar,5,0xff0d1e29);
                int fill=(int)Math.round((end-bar)*row.fraction()*grow);
                if(fill>0)card(g,bar,cy-2,fill,5,color);
                centered(g,row.last(),end,top,54,step-1,color);
                if(hot)tooltip(row.tip(),mx,my);
            }
        }
        private MatchCard[] matches;
        private String summary;
        private void prepareHistory(){
            var fields=view().fields();
            var parsed=new MatchCard[fields.size()];
            int count=0,wins=0,losses=0;
            for(int i=0;i<parsed.length;i++){
                var m=parsed[i]=MatchCard.from(fields.get(i));
                if(m==null)continue;
                count++;
                if(m.result().equals("胜利"))wins++;
                if(m.result().equals("失败"))losses++;
            }
            if(count==0)return;
            matches=parsed;
            int other=count-wins-losses;
            summary="本组 "+count+" 局    "+wins+" 胜    "+losses+" 负"+(other>0?"    其他 "+other:"");
        }
        private void drawHistory(GuiGraphicsExtractor g,int mx,int my){
            int left=x+8,width=w-16,right=left+width;
            WinterPanel.strip(g,left,y+32,width,22,HEADER);
            label(g,summary,left+7,y+39,width-100,GOLD);
            int mark=right-8;
            for(int j=matches.length-1;j>=0;j--){
                if(matches[j]==null)continue;
                mark-=8;
                g.fill(mark,y+40,mark+6,y+47,matches[j].color());
            }
            for(int i=0;i<rows&&offset+i<matches.length;i++){
                int top=y+59+i*36;
                var f=view().fields().get(offset+i);
                var m=matches[offset+i];
                boolean hot=mx>=left&&mx<right&&my>=top&&my<top+33;
                WinterPanel.strip(g,left,top,width,33,hot?ICE:ROW);
                if(m==null){
                    label(g,f.label(),left+7,top+5,width-14,GOLD);
                    label(g,f.value(),left+7,top+19,width-14,TEXT);
                }else{
                    g.fill(left+2,top+4,left+4,top+29,m.color());
                    centered(g,m.result(),left+6,top,50,33,m.color());
                    int start=left+59,split=right-Math.max(99,width/3);
                    label(g,m.game(),start,top+5,split-start-5,TEXT);
                    label(g,m.context(),start,top+19,split-start-5,MUTED);
                    label(g,m.detail(),Math.max(split,right-7-pixels(m.detail())),top+5,right-split-7,GOLD);
                    label(g,m.date(),Math.max(split,right-7-pixels(m.date())),top+19,right-split-7,MUTED);
                }
                if(hot)tooltip(f.label()+"\n"+f.value(),mx,my);
            }
            if(matches.length>rows)centered(g,(offset+1)+"–"+Math.min(matches.length,offset+rows)+" / "+matches.length,x+65,y+h-43,w-130,20,MUTED);
        }
        private void drawPanel(GuiGraphicsExtractor g,int mx,int my){
            if(view().page().equals("settings")){settingsPanel(g,mx,my);return;}
            header(g,x+5,y+5,w-10,true);
            if(view().page().equals("vote")){drawVote(g,mx,my);return;}
            if(view().page().equals("contest")){
                card(g,x+10,y+29,w-20,20,0x9911283a);
                centered(g,view().fields().getFirst().value(),x+12,y+30,w-24,18,MINT);
                for(int i=0;i<controls.size()-1;i++){
                    var b=view().buttons().get(i);var c=controls.get(i);
                    icon(g,b.icon(),c.x()-18,c.y()+Math.max(0,(c.height()-16)/2));
                    if(c.contains(mx,my))tooltip(b.label(),mx,my);
                }
                drawControls(g,mx,my);return;
            }
            if(integrated){drawReport(g,mx,my);drawControls(g,mx,my);return;}
            if(directory){drawDirectory(g,mx,my);pageStamp(g);drawControls(g,mx,my);
                if(view().page().equals("lobby")){
                    if(total==0)centered(g,"该分类暂无游戏",listX,listY+30,listW,20,MUTED);

                }
                return;}
            if(listing&&players)drawRoom(g,mx,my);
            else if(listing)renderLists(g,mx,my);
            else if(chart!=null)drawChart(g,mx,my);
            else if(matches!=null)drawHistory(g,mx,my);
            else for(int i=0;i<rows && offset+i<view().fields().size();i++) {
                var f=view().fields().get(offset+i);
                int top=y+32+i*23;
                boolean hover=mx>x+8 && mx<x+w-8 && my>=top && my<top+21;
                WinterPanel.strip(g,x+8,top,w-16,21,hover?ICE:ROW);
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
