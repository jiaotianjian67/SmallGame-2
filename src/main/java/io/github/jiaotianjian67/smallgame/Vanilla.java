package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class Vanilla {
    private Objective side;
    private List<String> previous=List.of();
    private List<Field> sideFields;
    private String title="";
    private List<String> titleLines=List.of();
    static ItemStack icon(String id){
        Identifier key=id==null?null:Identifier.tryParse(id);
        Item type=key==null?null:BuiltInRegistries.ITEM.getValue(key);
        return new ItemStack(type==null||type==Items.AIR?Items.PAPER:type);
    }
    private static ItemStack item(String id,String name,String lore){
        var stack=icon(id);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        List<Component> lines=new ArrayList<>();
        for(String line:lore.split("\n"))for(int i=0;i<line.length();i+=28)
            lines.add(Component.literal("§7"+line.substring(i,Math.min(i+28,line.length()))));
        if(!lines.isEmpty())stack.set(DataComponents.LORE,new ItemLore(lines));
        return stack;
    }
    static final class Menu extends ChestMenu {
        static final int ACCEPT=65,CANCEL=69; // Player inventory, middle row, columns 3 and 7.
        final SimpleContainer box;
        final ServerPlayer viewer;
        View view;
        int rosterPage;
        final Map<Integer,ItemStack> choices=new HashMap<>();
        final Map<Integer,String> actions=new HashMap<>();
        Menu(int id,ServerPlayer p,net.minecraft.world.entity.player.Inventory inventory,SimpleContainer box,View v){
            super(MenuType.GENERIC_9x6,id,inventory,box,6);
            this.box=box; viewer=p;
            for(int i:new int[]{ACCEPT,CANCEL}){
                Slot real=slots.get(i);
                // The dyes exist only in this window. Never write to the player's inventory.
                Slot projected=new Slot(inventory,real.getContainerSlot(),real.x,real.y){
                    @Override public ItemStack getItem(){
                        ItemStack dye=choices.get(i);
                        return dye==null?super.getItem():dye;
                    }
                };
                projected.index=i;
                slots.set(i,projected);
            }
            update(v);
        }
        void update(View v){
            if(view!=null&&view.key().equals(v.key())&&view.fields().equals(v.fields())&&view.buttons().equals(v.buttons())
                    &&seconds(view)==seconds(v)&&view.deadline()==v.deadline())return;
            view=v; actions.clear();choices.clear();box.clearContent();
            if(v.page().equals("vote")){
                box.setItem(4,item("minecraft:clock",v.deadline()==0?"§b预选地图":"§b地图投票 · "+seconds(v)+" 秒","点击地图可改票"));
                if(v.deadline()==0&&Frames.permits(v,"room")){
                    box.setItem(49,item("minecraft:compass","§b返回准备房间","第 3 格地图可重新打开"));
                    actions.put(49,"room");
                }
                int slot=v.fields().size()==6?19:9;
                for(var f:v.fields()){
                    String action="vote "+f.id().substring(4);
                    boolean enabled=v.buttons().stream().anyMatch(b->b.action().equals(action));
                    boolean chosen=f.value().startsWith("已选择");
                    box.setItem(slot,item(!enabled?"minecraft:barrier":chosen?"minecraft:lime_dye":"minecraft:map",
                        (!enabled?"§7":chosen?"§a":"§f")+f.label(),f.value()));
                    if(enabled)actions.put(slot,action);
                    slot++;
                }
                broadcastChanges();return;
            }
            if(v.page().equals("contest")){
                box.setItem(4,item("minecraft:bricks","§b"+v.title(),v.fields().getFirst().value()));
                int n=0;
                for(var b:v.buttons()){
                    int slot=v.buttons().size()<=6?19+n++:9+n++;
                    if(b.action().equals("dismiss"))slot=49;
                    if(slot>=54)break;
                    box.setItem(slot,item(b.icon(),"§a"+b.label(),v.fields().getFirst().value()));
                    actions.put(slot,b.action());
                }
                broadcastChanges();return;
            }
            if(v.page().equals("room")&&!v.fields().isEmpty()&&v.fields().getFirst().id().equals("rules")){
                preparation(v);
                broadcastChanges();
                return;
            }
            boolean lobby=v.page().equals("lobby");
            boolean records=records(v.page());
            box.setItem(49,item("minecraft:name_tag","§b"+v.title(),"当前页面"));
            int i=0,gameRow=0;
            for(Field f:v.fields()){
                if(i==(lobby?Lobby.GAMES_PER_PAGE:27))break;
                if(Lobby.directory(v.page())){
                    int slot=lobby||Lobby.tiles(v.page())?memberSlot(i++):Lobby.rowSlot(i++);
                    String action=Lobby.action(f);
                    var option=v.buttons().stream().filter(b->b.action().equals(action)).findFirst();
                    String prompt=option.map(b->"\n§a点击"+b.label()).orElse("");
                    if(lobby&&action.startsWith("detail "))prompt+="\n§e右键"+(f.label().startsWith("★ ")?"取消收藏":"收藏");
                    var entry=item(f.icon(),"§b"+f.label(),f.value()+prompt);
                    var contact=SocialPanel.contactId(f.id());
                    if(contact!=null&&viewer!=null){
                        var online=viewer.level().getServer().getPlayerList().getPlayer(contact);
                        if(online!=null)entry.set(net.minecraft.core.component.DataComponents.PROFILE,
                            net.minecraft.world.item.component.ResolvableProfile.createResolved(online.getGameProfile()));
                    }
                    box.setItem(slot,entry);
                    if(option.isPresent())actions.put(slot,action);
                    continue;
                }
                if(v.page().equals("detail")&&f.id().startsWith("slot")){
                    int slot=roomSlot(f.id());
                    box.setItem(slot,item(f.icon(),"§b"+f.label(),f.value()));
                    continue;
                }
                if(v.page().equals("detail")&&f.id().equals("rules")){
                    box.setItem(i++,item(f.icon(),"§b"+f.label(),f.value()));
                    continue;
                }
                String text=f.value();
                int fieldSlot=v.page().equals("profile")&&f.id().startsWith("game")?memberSlot(7+gameRow++):records?memberSlot(i++):v.page().equals("server")?Lobby.rowSlot(i++):i++;
                box.setItem(fieldSlot,item(f.icon(),"§b"+f.label()+" §f"+(text.length()>22?text.substring(0,21)+"…":text),text));
            }
            if(v.deadline()>0)box.setItem(26,item("clock","§e剩余 "+seconds(v)+" 秒",""));
            i=0;
            for(Button b:v.buttons()){
                if(b.action().equals("lobby")){box.setItem(53,item(b.icon(),"§b返回主城","点击返回主城"));actions.put(53,"lobby");continue;}
                if(Lobby.directory(v.page())){
                    int tab=Lobby.slot(b.action());
                    if(lobby){
                        if(b.action().startsWith("page "))tab=45;
                        if(b.action().equals("fast"))tab=16;
                        if(b.action().startsWith("filter "))tab=10+List.of("all","recent","popular").indexOf(b.action().substring(7));
                        if(b.action().equals("room")||b.action().equals("controls"))tab=4;
                    }
                    if(tab>=0){
                        box.setItem(tab,item(b.icon(),"§b"+b.label(),"点击查看"));
                        actions.put(tab,b.action());
                        continue;
                    }
                    if(b.action().startsWith("ui ")||b.action().startsWith("detail ")||b.action().startsWith("join "))continue;
                }
                if(v.page().equals("detail")&&b.action().startsWith("modes ")){
                    int entry=47;
                    box.setItem(entry,item(b.icon(),"§a"+b.label(),v.title()));actions.put(entry,b.action());continue;
                }
                if(v.page().equals("detail")&&b.action().startsWith("hall ")){
                    box.setItem(8,item(b.icon(),"§a返回大厅",v.title()));
                    actions.put(8,b.action());
                    continue;
                }
                if(v.page().equals("detail")&&b.action().startsWith("join ")){
                    actions.put(roomSlot(b.action()),b.action());
                    continue;
                }
                if(v.page().equals("confirm")&&(b.action().equals("confirm")||b.action().equals("cancel"))){
                    boolean accept=b.action().equals("confirm");
                    int index=accept?ACCEPT:CANCEL;
                    choices.put(index,item(b.icon(),(accept?"§a":"§c")+b.label(),accept?"点击确认":"留在当前房间"));
                    actions.put(index,b.action());
                    continue;
                }
                int slot=records?recordButton(b.action(),i++):switch(b.action()){
                    case "back"->45;
                    case "lobby","cancel"->52;
                    case "directory"->45;
                    case "refresh"->51;
                    case "exit","leave"->50;
                    default->28+(i/7)*9+i++%7;
                };
                if(slot>=54)break;
                box.setItem(slot,item(b.icon(),"§a"+b.label(),"点击执行"));
                actions.put(slot,b.action());
            }
            broadcastChanges();
        }
        private void preparation(View v){
            Field rules=v.fields().getFirst();
            box.setItem(4,item(rules.icon(),"§b规则 · "+rules.label(),rules.value()+"\n"+v.title()));
            int last=Math.max(0,(v.fields().size()-2)/21);
            rosterPage=Math.min(rosterPage,last);
            if(rosterPage>0)box.setItem(50,item("minecraft:arrow","§b上一组",""));
            if(rosterPage<last)box.setItem(51,item("minecraft:arrow","§b下一组",""));
            int start=1+21*rosterPage;
            for(int i=start;i<Math.min(start+21,v.fields().size());i++){
                Field player=v.fields().get(i);
                box.setItem(memberSlot(i-start),item(player.icon(),"§f"+player.label(),player.value()));
            }
            boolean editable=false;
            for(Button button:v.buttons()){
                if(button.action().startsWith("limits ")){
                    String[] limits=button.action().split(" ");
                    capacity(v,Integer.parseInt(limits[1]),Integer.parseInt(limits[2]),true);
                    editable=true;
                    continue;
                }
                int slot=button.action().startsWith("host interval ")?(button.label().endsWith("−")?10:11):
                    button.action().startsWith("host platform ")?15:preparationSlot(button.action());
                String[] text=button.label().split("\n",2);
                box.setItem(slot,item(button.icon(),"§a"+text[0],text.length==2?text[1]:"点击执行"));
                actions.put(slot,button.action());
            }
            if(!editable&&viewer!=null){
                Room seat=SmallGame.live.seats.get(viewer.getUUID());
                if(seat!=null)capacity(v,seat.minimum(),seat.maximum(),false);
            }
            if(v.deadline()>0)box.setItem(48,item("minecraft:clock","§e剩余 "+seconds(v)+" 秒",""));
        }
        private void capacity(View v,int min,int max,boolean editable){
            Room seat=viewer==null?null:SmallGame.live.seats.get(viewer.getUUID());
            for(int center:new int[]{18,26}){
                boolean lower=center==18;
                String name=lower?"最少人数":"最多人数";
                box.setItem(center,item(lower?"minecraft:player_head":"minecraft:armor_stand",
                    "§b"+name+" §f"+(lower?min:max)+" 人",editable?"上方增加，下方减少":"当前人数限制"));
                if(!editable)continue;
                for(int delta:new int[]{1,-1}){
                    int a=min+(lower?delta:0),b=max+(lower?0:delta);
                    String action="limits "+a+" "+b;
                    int slot=center-9*delta;
                    boolean allowed=Frames.permits(v,action);
                    if(allowed&&seat!=null){
                        try{seat.validateLimits(viewer.getUUID(),a,b);}
                        catch(IllegalArgumentException|IllegalStateException e){allowed=false;}
                    }
                    String label=name+(delta>0?" +1":" −1");
                    box.setItem(slot,item(!allowed?"minecraft:gray_dye":delta>0?"minecraft:lime_dye":"minecraft:red_dye",
                        (allowed?"§a":"§7")+label,allowed?"点击调整":"已到当前房间限制"));
                    if(allowed)actions.put(slot,action);
                }
            }
        }
        @Override public void clicked(int index,int button,ContainerInput type,Player player){
            if(player==viewer&&type==ContainerInput.PICKUP&&button==0&&view.page().equals("room")
                    &&!view.fields().isEmpty()&&view.fields().getFirst().id().equals("rules")
                    &&(index==50&&rosterPage>0||index==51&&view.fields().size()>1+21*(rosterPage+1))){
                rosterPage+=index==50?-1:1;
                box.clearContent();actions.clear();preparation(view);return;
            }
            String action=actions.get(index);
            if(player==viewer&&type==ContainerInput.PICKUP&&button==1&&view.page().equals("lobby")
                &&action!=null&&action.startsWith("detail ")){
                SmallGame.intent(viewer,view.key(),"star "+action.substring(7));
                if(viewer.containerMenu==this)sendAllDataToRemote();
                return;
            }
            if(player==viewer&&action!=null&&type==ContainerInput.PICKUP&&button==0)
                SmallGame.intent(viewer,view.key(),action);
        }
        @Override public ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
        @Override public void removed(Player p){
            super.removed(p);
            if(!choices.isEmpty())viewer.inventoryMenu.sendAllDataToRemote();
            SmallGame.closed(viewer,view.key());
        }
    }
    // Detail field IDs (slotN) and join actions (join id:N) end in the same room number.
    static int roomSlot(String key){
        int n=Character.digit(key.charAt(key.length()-1),10);
        if(n<1||n>4)throw new IllegalArgumentException("房间编号无效");
        return 27+n;
    }
    static final int MODE_SLOT=49,PVP_SLOT=47,SPECIES_SLOT=46;
    static int preparationSlot(String action){
        return switch(action){
            case "back"->45;
            case "leave"->44;
            case "lobby"->53;
            case "refresh"->52;
            case "maps"->16;
            case "host teams 2","host teams 3","host teams 4","host teams off"->12;
            case "host practice on","host practice off"->14;
            case "pvp on","pvp off"->PVP_SLOT;
            default->action.startsWith("species ")?SPECIES_SLOT:MODE_SLOT;
        };
    }
    static boolean records(String page){return page.equals("profile")||page.equals("points")||page.equals("history")||page.equals("playtime");}
    static int recordButton(String action,int index){return switch(action){case "back"->45;case "points"->3;case "history"->4;case "playtime"->5;default->50+(index>=3?index-3:index);};}
    static int memberSlot(int index){
        if(index<0||index>=21)throw new IllegalArgumentException("成员序号越界");
        return 19+index/7*9+index%7;
    }
    static long seconds(View v){return Math.max(0,(v.deadline()-v.now()+19)/20);}
    void show(ServerPlayer p,View v){
        if(v.page().equals("hud")){
            if(p.containerMenu instanceof Menu)p.closeContainer();
            sidebar(p,v);return;
        }
        Room seat=SmallGame.live.seats.get(p.getUUID());
        if(seat==null||seat.game!=null)clearSide(p);
        if(p.containerMenu instanceof Menu menu && menu.viewer==p){
            menu.update(v);return;
        }
        Hotbar bar=SmallGame.live.sessions.get(p.getUUID()).bar;
        var provider=new SimpleMenuProvider((id,inv,player)->{
            bar.opening=id;
            return new Menu(id,p,inv,new SimpleContainer(54),v);
        },Component.literal("§3SmallGame"));
        try{p.openMenu(provider);}finally{bar.opening=-1;}
    }
    void preparation(ServerPlayer p,Room r){
        sidebar(p,Pages.readySidebar(r,0));
    }
    void sidebar(ServerPlayer p,View v){
        if(side==null||!title.equals(v.title())){
            clearSide(p);
            title=v.title();
            titleLines=Sidebar.wrap("§b"+title);
            side=new Objective(new Scoreboard(),"sg_"+UUID.randomUUID().toString().substring(0,8),ObjectiveCriteria.DUMMY,
                Component.literal(titleLines.getFirst()),ObjectiveCriteria.RenderType.INTEGER,false,BlankFormat.INSTANCE);
            p.connection.send(new ClientboundSetObjectivePacket(side,0));
            p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR,side));
        }
        if(v.fields().equals(sideFields))return;
        var lines=Sidebar.lines(v.fields(),titleLines);
        for(int i=0;i<lines.size();i++){
            if(i<previous.size()&&previous.get(i).equals(lines.get(i)))continue;
            p.connection.send(new ClientboundSetScorePacket("sg"+i,side.getName(),15-i,Optional.of(Component.literal(lines.get(i))),Optional.empty()));
        }
        for(int i=lines.size();i<previous.size();i++)p.connection.send(new ClientboundResetScorePacket("sg"+i,side.getName()));
        previous=lines;sideFields=List.copyOf(v.fields());
    }
    void clearSide(ServerPlayer p){
        if(side==null)return;
        p.connection.send(new ClientboundSetObjectivePacket(side,1));
        p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR,p.level().getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR)));
        side=null; previous=List.of();sideFields=null;
    }
    void clear(ServerPlayer p){
        clearSide(p);
        if(p.containerMenu instanceof Menu)p.closeContainer();
    }
}
