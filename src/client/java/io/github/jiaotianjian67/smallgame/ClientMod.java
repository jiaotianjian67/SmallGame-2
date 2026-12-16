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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import io.github.jiaotianjian67.smallgame.Api.Field;
import io.github.jiaotianjian67.smallgame.Api.View;

public final class ClientMod implements ClientModInitializer {
    private static final int TEXT=0xffedf6ff, MUTED=0xffa2b7ce, MINT=0xff65ebc0, GOLD=0xffffd079;
    private static final Map<String,ItemStack> icons=new LinkedHashMap<>();
    private static Frames.State base;
    private static long received, timerSpan, waiting, changed;
    private static int serial, retries;
    private static boolean ready,visible,deferred;
    private static KeyMapping actions;
    private static boolean inventoryLocked;

    public static boolean blockInventory(Screen screen) {
        if(!inventoryLocked)return false;
        if(screen instanceof CreativeModeInventoryScreen){
            // The creative screen installs its menu during construction, before setScreen.
            var player=Minecraft.getInstance().player;
            if(player!=null)player.containerMenu=player.inventoryMenu;
            return true;
        }
        return screen instanceof InventoryScreen;
    }

    @Override public void onInitializeClient() {
        actions=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.smallgame.actions",71,
            KeyMapping.Category.register(Identifier.parse("smallgame:game"))));
        ClientPlayNetworking.registerGlobalReceiver(Wire.Down.TYPE,(data,ctx)->receive(ctx.client(),data.data()));
        ClientPlayNetworking.registerGlobalReceiver(InventoryLock.State.TYPE,(state,ctx)->{
            inventoryLocked=state.locked();
            if(blockInventory(ctx.client().screen))ctx.client().setScreen(null);
        });
        ClientPlayConnectionEvents.JOIN.register((handler,sender,mc)->{
            reset(mc); retries=100;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->reset(mc));
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(mc.getConnection()==null) return;
            if(deferred && visible && mc.screen==null && !hud()) {
                deferred=false;
                mc.setScreen(new Panel());
            }
            if(!ready && retries>0 && --retries%10==9 && ClientPlayNetworking.canSend(Wire.Up.TYPE)) send(Frames.OFFER);
            if(waiting>0 && System.nanoTime()-waiting>3_000_000_000L) {
                waiting=0;
                send(Frames.RESET);
            }
            if(visible&&mc.screen instanceof Panel panel)panel.loadWindow();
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
        ready=false; serial=retries=0;
        clear(mc);
    }
    private static void clear(Minecraft mc) {
        visible=false; deferred=false; waiting=0; base=null; icons.clear();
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
        if(Arrays.equals(bytes,Frames.ACCEPT)) {ready=true;return;}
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
            if(pageChange || view().deadline()!=v.deadline()) {
                timerSpan=Math.max(1,v.deadline()-v.now());
                changed=received;
            }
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
    private static void card(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        g.fill(x+2,y,x+w-2,y+h,color);
        g.fill(x,y+2,x+2,y+h-2,color);
        g.fill(x+w-2,y+2,x+w,y+h-2,color);
    }
    private static void label(GuiGraphicsExtractor g,String text,int x,int y,int width,int color) {
        var font=Minecraft.getInstance().font;
        String fit=font.width(text)>width?font.plainSubstrByWidth(text,Math.max(1,width-9))+"…":text;
        g.text(font,fit,x,y,color,false);
    }
    private static void header(GuiGraphicsExtractor g,int x,int y,int w) {
        var v=view();
        int edge=System.nanoTime()-changed<650_000_000L?GOLD:MINT;
        card(g,x,y,w,22,0xee102236);
        int inset=v.buttons().stream().anyMatch(b->b.action().equals("back"))?44:0;
        label(g,v.title(),x+8+inset,y+6,w-inset-(v.deadline()>0?62:16),TEXT);
        if(v.deadline()>0) {
            long left=Math.max(0,v.deadline()-now());
            label(g,((left+19)/20)+" 秒",x+w-45,y+6,42,left<=60?GOLD:MINT);
            g.fill(x+2,y+20,x+2+(int)((w-4)*Math.min(1,left/(double)timerSpan)),y+22,edge);
        } else g.fill(x+4,y+20,x+34,y+22,edge);
    }
    private static void drawHud(GuiGraphicsExtractor g) {
        int w=Math.min(220,g.guiWidth()-16);
        int center=(g.guiWidth()-w)/2;
        header(g,center,5,w);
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
            int offset=font.width(countdown)+16;
            boolean wrap=!notice.isEmpty()&&font.width(notice)>w-offset-6;
            card(g,center,28,w,wrap?31:17,0xee102236);
            label(g,countdown,center+8,32,w-16,MINT);
            if(wrap)label(g,notice,center+8,46,w-16,GOLD);
            else if(!notice.isEmpty())label(g,notice,center+offset,32,w-offset-6,GOLD);
            top=wrap?63:49;
        }
        int rowW=Math.min(165,g.guiWidth()/2-25);
        if(rowW<32) return;
        int leftY=top,rightY=top,rightX=g.guiWidth()-rowW-5;
        int bottom=g.guiHeight()-48;
        for(var f:view().fields()) {
            if(grant>0&&(GrantClock.end(f)>0||f.id().equals("sg:notice")))continue;
            boolean left="left".equals(f.region());
            int x=left?5:rightX, y=left?leftY:rightY;
            if(y+21>bottom) continue;
            card(g,x,y,rowW,20,0xd5112032);
            icon(g,f.icon(),x+3,y+2);
            int pad=f.icon().isBlank()?6:23,space=rowW-pad-4;
            String data=value(f),text=f.label()+"  "+data;
            if(Minecraft.getInstance().font.width(text)>space && !data.isBlank()) text=data;
            label(g,text,x+pad,y+5,space,TEXT);
            if(left) leftY+=21; else rightY+=21;
        }
        if(!view().buttons().isEmpty()) {
            boolean left=rightY+14>bottom;
            int y=left?leftY:rightY;
            if(y+14<=bottom) label(g,"["+actions.getTranslatedKeyMessage().getString()+"] 操作",
                left?8:rightX+3,y+3,rowW-3,MINT);
        }
    }

    private static final class Panel extends Screen {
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
            if(reset) {offset=0;buttonPage=0;infoScroll.reset();listScroll.reset();}
            rebuildWidgets();
        }
        private void button(String title,int bx,int by,int bw,Runnable action) {
            addRenderableWidget(Button.builder(Component.literal(title),b->action.run())
                .bounds(bx,by,bw,20).build());
        }
        private void choose(String action){
            if(waiting!=0||!visible)return;
            waiting=System.nanoTime();
            request(Frames.ACTION,action);
        }
        private boolean directory;
        private static final class Tile extends Button {
            private final int index;
            private final Api.Button option;
            Tile(int x,int y,int width,int height,int index,Api.Button option,String title,Runnable click){
                super(x,y,width,height,Component.literal(title),b->click.run(),DEFAULT_NARRATION);
                this.index=index;
                this.option=option;
                active=option!=null;
            }
            @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float delta){
                int x=getX(),y=getY(),w=getWidth(),h=getHeight(),cy=y+h/2;
                boolean hover=isHoveredOrFocused();
                card(g,x,y,w,h,hover&&active?0xff30556a:0xff1a3044);
                String tip;
                if(index<0){
                    icon(g,option.icon(),x+(w-16)/2,y+3);
                    String name=switch(option.action()){
                        case "profile"->"个人";case "points"->"积分";case "history"->"战绩";
                        case "occupied"->"房间";default->"服务器";
                    };
                    var font=Minecraft.getInstance().font;
                    if(font.width(name)>w-2)name="服务";
                    g.text(font,name,x+(w-font.width(name))/2,y+21,hover?GOLD:TEXT,false);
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
                if(hover)g.setTooltipForNextFrame(Component.literal(tip),mx,my);
            }
        }
        private void directoryWidgets(){
            var v=view();
            int inner=w-16,top=y+32;
            var footer=new ArrayList<Api.Button>();
            for(var option:v.buttons()){
                int slot=Lobby.slot(option.action());
                if(slot>=0){
                    int left=inner*slot/9;
                    addRenderableWidget(new Tile(x+8+left,top,inner*(slot+1)/9-left-2,34,-1,
                        option,option.label(),()->choose(option.action())));
                }else if(!option.action().startsWith("detail ")&&!option.action().startsWith("join "))footer.add(option);
            }
            if(v.page().equals("lobby"))top+=40;
            int bottom=y+h-28;
            int step=Math.min(38,(bottom-top-2)/4);
            for(int i=0;i<v.fields().size();i++){
                var field=v.fields().get(i);
                String action=Lobby.action(field);
                var option=v.buttons().stream().filter(b->b.action().equals(action)).findFirst().orElse(null);
                addRenderableWidget(new Tile(x+8,top+i*step,inner,step-2,i,option,field.label(),()->choose(action)));
            }
            int cell=inner/(footer.size()+1);
            for(int i=0;i<footer.size();i++){
                var option=footer.get(i);
                button(option.label(),x+8+i*cell,bottom,cell-2,()->choose(option.action()));
            }
            button("关闭",x+8+footer.size()*cell,bottom,cell-2,this::onClose);
        }
        private int contentRows(){return view().fields().size();}
        private final ListScroll infoScroll=new ListScroll(),listScroll=new ListScroll();
        private int listX,listY,listH,listW,infoW,first,rowHeight,windowStart,total;
        private boolean listing,players;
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
            footer=view().buttons().stream().filter(b->!back(b)&&(!listing||
                (!b.action().startsWith("join ")&&!b.action().startsWith("occupied ")))).toList();
        }
        private void layoutLists(int bottom){
            listY=y+49;listH=Math.max(20,bottom-listY-5);
            infoW=view().page().equals("occupied")?0:(w-24)*(players?48:36)/100;
            listX=x+8+(infoW==0?0:infoW+8);
            listW=x+w-8-listX;
            rowHeight=players?26:36;
            listScroll.resize(listH,total*rowHeight);
            infoScroll.resize(listH,first*32);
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
                g.enableScissor(left,listY,left+infoW-9,listY+listH);
                for(int i=0;i<first;i++){
                    int top=listY+i*32-infoScroll.position();
                    if(top+32<=listY||top>=listY+listH)continue;
                    var f=view().fields().get(i);
                    label(g,f.label(),left+2,top+3,infoW-14,MUTED);
                    label(g,value(f),left+2,top+15,infoW-14,TEXT);
                    if(inside(mx,my)&&mx<left+infoW-9&&my>=top&&my<top+31)
                        g.setTooltipForNextFrame(Component.literal(f.label()+" · "+value(f)),mx,my);
                }
                g.disableScissor();
                if(infoScroll.max()>0)track(g,left+infoW,infoScroll,mx>=left+infoW-9&&mx<left+infoW);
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
                if(hover)g.setTooltipForNextFrame(Component.literal(f.label()+" · "+value(f)),mx,my);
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
            int status=font.width(f.value());
            label(g,f.label(),listX+24,top+7,width-status-34,TEXT);
            label(g,f.value(),listX+width-status-5,top+7,status,marked?0xffcaffdf:0xffced5df);
        }
        private Api.Button option(Field f){
            String action=Lobby.action(f);
            return view().buttons().stream().filter(b->b.action().equals(action)).findFirst().orElse(null);
        }
        private int actionWidth(){return Math.clamp(listW/3,66,86);}
        private boolean onAction(double mx,double my,int top){
            int end=listX+listW-16;
            return mx>=end-actionWidth()&&mx<end&&my>=top+6&&my<top+27;
        }
        private void roomRow(GuiGraphicsExtractor g,Field f,int top,boolean hover,int mx,int my){
            int width=listW-11,bw=actionWidth(),bx=listX+width-5-bw;
            card(g,listX,top,width,33,hover?0xff253f56:0xff1a3044);
            var action=option(f);
            boolean empty=f.id().equals("empty");
            int textW=width-14-(empty?0:bw+6);
            label(g,f.label(),listX+6,top+5,textW,TEXT);
            label(g,f.value(),listX+6,top+18,textW,MUTED);
            if(empty)return;
            boolean hot=action!=null&&onAction(mx,my,top);
            card(g,bx,top+6,bw,21,action==null?0xff263643:hot?0xff55d8bf:0xff28695f);
            String name=action==null?"暂不可用":action.label();
            label(g,name,bx+Math.max(3,(bw-font.width(name))/2),top+12,bw-5,action==null?MUTED:hot?0xff102236:TEXT);
        }
        @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
            if(listing&&e.button()==0&&inside(e.x(),e.y())){
                int right=listX+listW;
                if(e.x()>=right-9)return listScroll.press(e.y()-listY);
                if(infoW>0&&e.x()>=x+infoW-1&&e.x()<x+8+infoW)return infoScroll.press(e.y()-listY);
                if(!players&&e.x()>=listX){
                    int i=(int)((e.y()-listY+listScroll.position())/rowHeight);
                    int index=first+i-windowStart;
                    if(index>=first&&index<view().fields().size()&&onAction(e.x(),e.y(),listY+i*rowHeight-listScroll.position())){
                        var option=option(view().fields().get(index));
                        if(option!=null)choose(option.action());
                    }
                }
                return true;
            }
            return super.mouseClicked(e,twice);
        }
        @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
            if(listing&&e.button()==0&&(listScroll.drag(e.y()-listY)||infoScroll.drag(e.y()-listY)))return true;
            return super.mouseDragged(e,dx,dy);
        }
        @Override public boolean mouseReleased(MouseButtonEvent e){
            listScroll.release();infoScroll.release();
            return super.mouseReleased(e);
        }
        @Override protected void init() {
            if(base==null) return;
            w=Math.min(396,width-16); h=Math.min(316,height-16);
            x=(width-w)/2; y=(height-h)/2;
            if(view().buttons().stream().anyMatch(Panel::back))
                button("← 返回",x+6,y+5,42,()->choose("back"));
            directory=view().page().equals("lobby");
            listing=false;
            if(directory){directoryWidgets();return;}
            setupLists();
            columns=w>=285?3:2;
            int buttonCount=footer.size();
            int buttonRows=Math.min(3,Math.max(listing?0:1,(buttonCount+columns-1)/columns));
            capacity=Math.max(1,columns*buttonRows);
            int bw=(w-16)/columns,by=y+h-31-buttonRows*22;
            if(listing)layoutLists(by);
            rows=Math.max(1,(by-y-38)/23);
            offset=Math.clamp(offset,0,Math.max(0,contentRows()-rows));
            buttonPage=Math.clamp(buttonPage,0,Math.max(0,(buttonCount-1)/capacity));
            for(int i=0;i<capacity && buttonPage*capacity+i<buttonCount;i++) {
                var option=footer.get(buttonPage*capacity+i);
                button(option.label(),x+8+i%columns*bw,by+i/columns*22,bw-2,()->choose(option.action()));
            }
            int bottom=y+h-26;
            button(hud()?"继续":"关闭",x+w-64,bottom,56,this::onClose);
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
            if(base==null||directory) return false;
            if(listing){
                if(!inside(mouseX,mouseY))return false;
                if(mouseX<listX&&infoScroll.max()>0)infoScroll.wheel(dy,32);
                else listScroll.wheel(dy,rowHeight);
                return true;
            }
            offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,contentRows()-rows));
            return true;
        }
        @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
            if(base==null) return;
            card(g,x,y,w,h,0xf7101927);
            header(g,x+5,y+5,w-10);
            if(directory){super.extractRenderState(g,mx,my,delta);return;}
            if(listing)renderLists(g,mx,my);
            else for(int i=0;i<rows && offset+i<view().fields().size();i++) {
                var f=view().fields().get(offset+i);
                int top=y+32+i*23;
                boolean hover=mx>x+8 && mx<x+w-8 && my>=top && my<top+21;
                card(g,x+8,top,w-16,21,hover?0xff30485d:0xff1a3044);
                icon(g,f.icon(),x+11,top+2);
                int left=x+(f.icon().isBlank()?14:32);
                int lw=Math.min(w/3,font.width(f.label())+6);
                label(g,f.label(),left,top+6,lw,MINT);
                label(g,value(f),left+lw,top+6,x+w-14-left-lw,TEXT);
                if(hover) g.setTooltipForNextFrame(Component.literal(f.label()+"  "+value(f)),mx,my);
            }
            String status=waiting>0?"等待确认…":footer.size()>capacity?
                "操作 "+(buttonPage+1)+"/"+((footer.size()+capacity-1)/capacity):
                !listing&&contentRows()>rows?(offset+1)+"–"+(offset+rows)+" / "+contentRows():"SmallGame";
            label(g,status,x+111,y+h-20,w-180,MUTED);
            super.extractRenderState(g,mx,my,delta);
        }
    }
}
