package io.github.jiaotianjian67.smallgame;

import java.util.List;
import net.minecraft.world.inventory.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class HandsCheck {
    private static void menuTransitions(){
        var inventory=new net.minecraft.world.entity.player.Inventory(null,new net.minecraft.world.entity.EntityEquipment());
        var button=new Button("返回","back","minecraft:arrow");
        var room=new View("room","room","测试",List.of(new Field("rules","目标","活到最后","minecraft:paper"),
            new Field("p1","P1","准备","minecraft:feather")),List.of(button,new Button("PvP","pvp on","minecraft:iron_sword"),new Button("模式","mode next","minecraft:paper"),new Button("离开","leave","minecraft:barrier"),new Button("返回主城","lobby","minecraft:compass")),0,0,0);
        var profile=new View("profile","profile","资料",List.of(new Field("player","玩家","P1","minecraft:paper")),List.of(button),0,0,0);
        var menu=new Vanilla.Menu(1,null,inventory,new net.minecraft.world.SimpleContainer(54),room);
        var remote=new ContainerSynchronizer(){
            int snapshots;
            public RemoteSlot createSlot(){return RemoteSlot.PLACEHOLDER;}
            public void sendSlotChange(AbstractContainerMenu m,int slot,ItemStack value){}
            public void sendCarriedChange(AbstractContainerMenu m,ItemStack value){assert value.isEmpty();}
            public void sendDataChange(AbstractContainerMenu m,int index,int value){}
            public void sendInitialData(AbstractContainerMenu m,List<ItemStack> items,ItemStack cursor,int[] data){
                snapshots++;
                assert items.size()==90&&cursor.isEmpty()&&m.containerId==1;
                var occupied=menu.view==room?List.of(4,19,44,45,47,49,53):List.of(19,45,49);
                for(int i=0;i<54;i++)assert items.get(i).isEmpty()!=occupied.contains(i):i;
                assert "pvp on".equals(menu.actions.get(47))==(menu.view==room);
                if(menu.view==room)assert items.get(47).is(net.minecraft.world.item.Items.IRON_SWORD);
                assert "mode next".equals(menu.actions.get(49))==(menu.view==room);
                assert menu.actions.containsKey(53)==(menu.view==room);
            }
        };
        menu.setSynchronizer(remote);
        for(int i=0;i<100;i++){
            menu.update(i%2==0?profile:room);
            menu.sendAllDataToRemote();
        }
        assert remote.snapshots>=100;
        for(var page:List.of("profile","points","history")){
            var rows=new java.util.ArrayList<Field>();
            for(int n=0;n<17;n++)rows.add(new Field("f"+n,"item"+n,"x","minecraft:paper"));
            menu.update(new View(page,page,"复测",rows,List.of(new Button("前",page+" 0","minecraft:arrow"),
                new Button("后",page+" 2","minecraft:arrow"),button),0,0,0));
            for(int n=0;n<17;n++)assert menu.getSlot(Vanilla.memberSlot(n)).getItem().getHoverName().getString().contains("item"+n+" ");
            assert menu.getSlot(0).getItem().isEmpty()&&menu.getSlot(18).getItem().isEmpty()&&menu.getSlot(26).getItem().isEmpty();
            assert menu.actions.equals(java.util.Map.of(45,"back",50,page+" 0",51,page+" 2"));
        }
        menu.update(new View("game","detail","测试 · 游戏大厅",List.of(),List.of(
            new Button("进入大厅","hall test","minecraft:ender_pearl"),
            new Button("返回主城","lobby","minecraft:compass")),0,0,0));
        assert menu.getSlot(49).getItem().is(Items.NAME_TAG);
        assert menu.getSlot(8).getItem().is(Items.ENDER_PEARL)&&menu.getSlot(53).getItem().is(Items.COMPASS);
        assert "hall test".equals(menu.actions.get(8))&&"lobby".equals(menu.actions.get(53));
        menu.update(new View("capacity","room","测试",room.fields(),List.of(
            new Button("当前人数","limits 2 8","minecraft:paper"),button),0,0,0));
        assert menu.getSlot(18).getItem().is(Items.PLAYER_HEAD)&&menu.getSlot(26).getItem().is(Items.ARMOR_STAND);
        assert "limits 3 8".equals(menu.actions.get(9))&&"limits 2 9".equals(menu.actions.get(17));
        assert "limits 1 8".equals(menu.actions.get(27))&&"limits 2 7".equals(menu.actions.get(35));
        menu.update(new View("capacity","room","测试",room.fields(),List.of(
            new Button("当前人数","limits 1 1","minecraft:paper"),button),0,0,0));
        assert !menu.actions.containsKey(9)&&!menu.actions.containsKey(27)&&!menu.actions.containsKey(35);
        menu.update(room);
        assert !menu.actions.containsKey(17);
        for(int count:new int[]{0,10,21,22,42,43}){
            assert Lobby.pages(count)==(count<=21?1:count<=42?2:3);
            for(int page=0;page<Lobby.pages(count);page++){
                var games=new java.util.ArrayList<Field>();
                var actions=new java.util.ArrayList<>(Lobby.tabs);
                actions.add(new Button("当前房间","room","minecraft:ender_pearl"));
                if(count>21)actions.add(new Button("下一页","page "+((page+1)%Lobby.pages(count)),"minecraft:arrow"));
                for(int k=page*21;k<Math.min(count,(page+1)*21);k++){
                    games.add(new Field("game_g"+k,"G"+k,"","minecraft:apple"));
                    actions.add(new Button("查看","detail g"+k,"minecraft:apple"));
                }
                menu.update(new View("list","lobby","大厅",games,actions,0,0,0));
                assert "social".equals(menu.actions.get(3))&&menu.getSlot(3).getItem().is(Items.CAMPFIRE);
                assert "room".equals(menu.actions.get(4));
                assert menu.getSlot(49).getItem().is(Items.NAME_TAG);
                assert menu.actions.containsKey(45)==(count>21);
                for(int slot=18;slot<45;slot++){
                    int index=(slot/9-2)*7+slot%9-1;
                    if(slot%9==0||slot%9==8||index>=games.size())assert menu.getSlot(slot).getItem().isEmpty();
                    else assert ("detail g"+(page*21+index)).equals(menu.actions.get(slot));
                }
            }
        }
        var social=new SocialPanel(new java.util.ArrayList<>(),new java.util.ArrayList<>());
        for(int i=0;i<16;i++)social.row("玩家"+i,"在线","contact "+i,"player_head");
        social.buttons().add(button);
        menu.update(new View("social","people","好友",social.fields(),social.buttons(),1,0,0));
        for(int i=0;i<16;i++)assert ("ui contact "+i).equals(menu.actions.get(Vanilla.memberSlot(i)));
        assert "back".equals(menu.actions.get(45));
        var stats=List.of("player_head","chest","ender_eye","nether_star");
        menu.update(new View("info","server","服务器信息",stats.stream()
            .map(s->new Field(s,s,"1","minecraft:"+s)).toList(),List.of(button),0,0,0));
        assert menu.actions.equals(java.util.Map.of(45,"back"));
        var icons=List.of(Items.PLAYER_HEAD,Items.CHEST,Items.ENDER_EYE,Items.NETHER_STAR);
        for(int i=0;i<4;i++)assert menu.getSlot(19+2*i).getItem().is(icons.get(i));
        assert Vanilla.preparationSlot("refresh")==52;
        var confirm=new View("choice","confirm","确认切换房间",List.of(),List.of(
            new Button("确认切换","confirm","minecraft:lime_dye"),
            new Button("取消","cancel","minecraft:red_dye")),0,0,0);
        for(int i=0;i<20;i++){
            menu.update(confirm);
            assert menu.getSlot(65).getItem().is(Items.LIME_DYE)&&"confirm".equals(menu.actions.get(65));
            assert menu.getSlot(69).getItem().is(Items.RED_DYE)&&"cancel".equals(menu.actions.get(69));
            assert inventory.isEmpty();
            menu.update(room);
            assert menu.getSlot(65).getItem().isEmpty()&&menu.getSlot(69).getItem().isEmpty();
            assert menu.choices.isEmpty()&&!menu.actions.containsKey(65)&&!menu.actions.containsKey(69);
        }
    }

    public static void main(String[] args){
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Standalone test has no world data pack to supply item defaults.
        for(var item:java.util.List.of(Items.IRON_SWORD,Items.DIAMOND_SWORD,Items.WOODEN_SHOVEL,Items.SNOWBALL,Items.FEATHER,Items.PAPER,Items.NAME_TAG,Items.ARROW,Items.BARRIER,Items.LIME_DYE,Items.RED_DYE,Items.ENDER_PEARL,Items.COMPASS,
                Items.ARMOR_STAND,Items.GRAY_DYE,Items.APPLE,Items.PLAYER_HEAD,Items.GOLD_INGOT,Items.WRITTEN_BOOK,Items.ENDER_EYE,Items.NETHER_STAR,Items.CHEST,Items.REPEATER,Items.CAMPFIRE)){
            var holder=item.builtInRegistryHolder();
            if(!holder.areComponentsBound())holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        }
        menuTransitions();
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++)for(int h=0;h<=6;h++)
            assert (HallDesign.sky(1,x,z,h)!=net.minecraft.world.level.block.Blocks.AIR)
                ==(h==0||Math.max(Math.abs(x),Math.abs(z))==7&&h<=4);
        var halls=new java.util.HashSet<List<net.minecraft.world.level.block.Block>>();
        for(int dimension=1;dimension<=64;dimension++){
            var platforms=new java.util.HashSet<List<net.minecraft.world.level.block.Block>>();
            for(int slot=0;slot<=4;slot++){
                var floor=new java.util.ArrayList<net.minecraft.world.level.block.Block>();
                for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
                    floor.add(HallDesign.tile(dimension,slot,x,z,0));
                    for(int h=1;h<=4;h++)assert (HallDesign.tile(dimension,slot,x,z,h)==net.minecraft.world.level.block.Blocks.AIR)
                        ==(Math.max(Math.abs(x),Math.abs(z))<5||h>2);
                }
                assert platforms.add(floor);
                if(slot==0)assert halls.add(floor);
            }
        }
        var hands=new Hotbar.Hands();
        var shovel=new ItemStack(Items.WOODEN_SHOVEL);
        var snow=new ItemStack(Items.SNOWBALL,8);
        var feather=new ItemStack(Items.FEATHER);
        assert hands.changes(null,null)==0;
        assert hands.changes(shovel,null)==1;
        assert hands.changes(shovel.copy(),null)==0;
        assert hands.changes(snow,feather)==3;
        assert hands.changes(snow.copyWithCount(7),feather)==1;
        assert hands.changes(null,feather)==1;
        assert hands.changes(null,null)==2;
        assert hands.changes(null,null)==0;
    }
}
