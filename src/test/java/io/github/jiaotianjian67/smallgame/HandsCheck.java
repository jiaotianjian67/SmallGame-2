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
            new Field("p1","P1","准备","minecraft:feather")),List.of(button,new Button("离开","leave","minecraft:barrier")),0,0,0);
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
                var occupied=menu.view==room?List.of(4,19,45,53):List.of(0,44,45);
                for(int i=0;i<54;i++)assert items.get(i).isEmpty()!=occupied.contains(i):i;
                assert menu.actions.containsKey(53)==(menu.view==room);
            }
        };
        menu.setSynchronizer(remote);
        for(int i=0;i<100;i++){
            menu.update(i%2==0?profile:room);
            menu.sendAllDataToRemote();
        }
        assert remote.snapshots>=100;
    }

    public static void main(String[] args){
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Standalone test has no world data pack to supply item defaults.
        for(var item:java.util.List.of(Items.WOODEN_SHOVEL,Items.SNOWBALL,Items.FEATHER,Items.PAPER,Items.NAME_TAG,Items.ARROW,Items.BARRIER)){
            var holder=item.builtInRegistryHolder();
            if(!holder.areComponentsBound())holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        }
        menuTransitions();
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
