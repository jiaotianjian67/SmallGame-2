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
    private String title="";
    private static ItemStack item(String id,String name,String lore){
        Identifier key=id==null?null:Identifier.tryParse(id);
        Item type=key==null?null:BuiltInRegistries.ITEM.getValue(key);
        var stack=new ItemStack(type==null||type==Items.AIR?Items.PAPER:type);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        List<Component> lines=new ArrayList<>();
        for(String line:lore.split("\n"))for(int i=0;i<line.length();i+=28)
            lines.add(Component.literal("§7"+line.substring(i,Math.min(i+28,line.length()))));
        if(!lines.isEmpty())stack.set(DataComponents.LORE,new ItemLore(lines));
        return stack;
    }
    static final class Menu extends ChestMenu {
        final SimpleContainer box;
        final ServerPlayer viewer;
        View view;
        int rosterPage;
        final Map<Integer,String> actions=new HashMap<>();
        Menu(int id,ServerPlayer p,SimpleContainer box,View v){
            super(MenuType.GENERIC_9x6,id,p.getInventory(),box,6);
            this.box=box; viewer=p; update(v);
        }
        void update(View v){
            if(view!=null&&view.key().equals(v.key())&&view.fields().equals(v.fields())&&view.buttons().equals(v.buttons())
                    &&seconds(view)==seconds(v)&&view.deadline()==v.deadline())return;
            view=v; actions.clear();box.clearContent();
            if(v.page().equals("room")&&!v.fields().isEmpty()&&v.fields().getFirst().id().equals("rules")){
                preparation(v);
                broadcastChanges();
                return;
            }
            box.setItem(44,item("minecraft:name_tag","§b"+v.title(),"当前页面"));
            int i=0;
            for(Field f:v.fields()){
                if(i==27)break;
                if(Lobby.directory(v.page())){
                    int slot=Lobby.rowSlot(i++);
                    String action=Lobby.action(f);
                    var option=v.buttons().stream().filter(b->b.action().equals(action)).findFirst();
                    String prompt=option.map(b->"\n§a点击"+b.label()).orElse("");
                    box.setItem(slot,item(f.icon(),"§b"+f.label(),f.value()+prompt));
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
                box.setItem(i++,item(f.icon(),"§b"+f.label()+" §f"+(text.length()>22?text.substring(0,21)+"…":text),text));
            }
            if(v.deadline()>0)box.setItem(26,item("clock","§e剩余 "+seconds(v)+" 秒",""));
            i=0;
            for(Button b:v.buttons()){
                if(Lobby.directory(v.page())){
                    int tab=Lobby.slot(b.action());
                    if(tab>=0){
                        box.setItem(tab,item(b.icon(),"§b"+b.label(),"点击查看"));
                        actions.put(tab,b.action());
                        continue;
                    }
                    if(b.action().startsWith("detail ")||b.action().startsWith("join "))continue;
                }
                if(v.page().equals("detail")&&b.action().startsWith("join ")){
                    actions.put(roomSlot(b.action()),b.action());
                    continue;
                }
                int slot=switch(b.action()){
                    case "back"->45;
                    case "lobby","cancel"->52;
                    case "directory"->49;
                    case "exit","leave"->53;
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
            if(rosterPage>0)box.setItem(50,item("minecraft:arrow","§b上一页",""));
            if(rosterPage<last)box.setItem(51,item("minecraft:arrow","§b下一页",""));
            int start=1+21*rosterPage;
            for(int i=start;i<Math.min(start+21,v.fields().size());i++){
                Field player=v.fields().get(i);
                box.setItem(memberSlot(i-start),item(player.icon(),"§f"+player.label(),player.value()));
            }
            int mode=0;
            for(Button button:v.buttons()){
                int slot=switch(button.action()){
                    case "back"->45;
                    case "leave"->53;
                    default->modeSlot(mode++);
                };
                box.setItem(slot,item(button.icon(),"§a"+button.label(),"点击执行"));
                actions.put(slot,button.action());
            }
            if(v.deadline()>0)box.setItem(49,item("clock","§e剩余 "+seconds(v)+" 秒",""));
        }
        @Override public void clicked(int index,int button,ContainerInput type,Player player){
            if(player==viewer&&type==ContainerInput.PICKUP&&button==0&&view.page().equals("room")
                    &&!view.fields().isEmpty()&&view.fields().getFirst().id().equals("rules")
                    &&(index==50&&rosterPage>0||index==51&&view.fields().size()>1+21*(rosterPage+1))){
                rosterPage+=index==50?-1:1;
                box.clearContent();actions.clear();preparation(view);sendAllDataToRemote();return;
            }
            String action=actions.get(index);
            sendAllDataToRemote();
            if(player==viewer&&action!=null&&type==ContainerInput.PICKUP&&button==0)
                SmallGame.intent(viewer,view.key(),action);
        }
        @Override public ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
        @Override public void removed(Player p){
            super.removed(p);
            SmallGame.closed(viewer,view.key());
        }
    }
    // Detail field IDs (slotN) and join actions (join id:N) end in the same room number.
    static int roomSlot(String key){
        int n=Character.digit(key.charAt(key.length()-1),10);
        if(n<1||n>4)throw new IllegalArgumentException("房间编号无效");
        return 27+n;
    }
    static int modeSlot(int index){
        if(index<0||index>=3)throw new IllegalArgumentException("可切换模式序号越界");
        return 46+index;
    }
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
        if(!v.page().equals("room"))clearSide(p);
        if(p.containerMenu instanceof Menu menu && menu.viewer==p){
            menu.update(v);return;
        }
        Hotbar bar=SmallGame.live.sessions.get(p.getUUID()).bar;
        var provider=new SimpleMenuProvider((id,inv,player)->{
            bar.opening=id;
            return new Menu(id,p,new SimpleContainer(54),v);
        },Component.literal("§3SmallGame"));
        try{p.openMenu(provider);}finally{bar.opening=-1;}
    }
    void preparation(ServerPlayer p,Room r){
        sidebar(p,Pages.readySidebar(r,0));
    }
    private void sidebar(ServerPlayer p,View v){
        if(side==null||!title.equals(v.title())){
            clearSide(p);
            title=v.title();
            side=new Objective(new Scoreboard(),"sg_"+UUID.randomUUID().toString().substring(0,8),ObjectiveCriteria.DUMMY,
                Component.literal("§b"+title),ObjectiveCriteria.RenderType.INTEGER,false,BlankFormat.INSTANCE);
            p.connection.send(new ClientboundSetObjectivePacket(side,0));
            p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR,side));
        }
        List<String> lines=new ArrayList<>();
        for(Field f:v.fields()){
            if(f.id().equals("time"))continue;
            if(lines.size()>=14)break;
            lines.add("§7"+f.label()+" §f"+f.value());
        }
        for(int i=0;i<lines.size();i++){
            if(i<previous.size()&&previous.get(i).equals(lines.get(i)))continue;
            p.connection.send(new ClientboundSetScorePacket("sg"+i,side.getName(),15-i,Optional.of(Component.literal(lines.get(i))),Optional.empty()));
        }
        for(int i=lines.size();i<previous.size();i++)p.connection.send(new ClientboundResetScorePacket("sg"+i,side.getName()));
        previous=lines;
    }
    void clearSide(ServerPlayer p){
        if(side==null)return;
        p.connection.send(new ClientboundSetObjectivePacket(side,1));
        p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR,p.level().getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR)));
        side=null; previous=List.of();
    }
    void clear(ServerPlayer p){
        clearSide(p);
        if(p.containerMenu instanceof Menu)p.closeContainer();
    }
}
