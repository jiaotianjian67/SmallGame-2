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
            new Field("p1","P1","准备","minecraft:feather")),List.of(button,new Button("PvP","pvp on","minecraft:iron_sword"),new Button("模式","mode next","minecraft:paper"),new Button("离开","leave","minecraft:barrier")),0,0,0);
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
                var occupied=menu.view==room?List.of(4,19,45,47,49,53):List.of(0,44,45);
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
        menu.update(new View("game","detail","测试 · 游戏大厅",List.of(),List.of(
            new Button("进入大厅","hall test","minecraft:ender_pearl"),
            new Button("返回主城","lobby","minecraft:compass")),0,0,0));
        assert menu.getSlot(44).getItem().is(Items.NAME_TAG);
        assert menu.getSlot(53).getItem().is(Items.ENDER_PEARL);
        assert "hall test".equals(menu.actions.get(53))&&"lobby".equals(menu.actions.get(52));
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
        for(var item:java.util.List.of(Items.IRON_SWORD,Items.DIAMOND_SWORD,Items.WOODEN_SHOVEL,Items.SNOWBALL,Items.FEATHER,Items.PAPER,Items.NAME_TAG,Items.ARROW,Items.BARRIER,Items.LIME_DYE,Items.RED_DYE,Items.ENDER_PEARL,Items.COMPASS)){
            var holder=item.builtInRegistryHolder();
            if(!holder.areComponentsBound())holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        }
        menuTransitions();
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
