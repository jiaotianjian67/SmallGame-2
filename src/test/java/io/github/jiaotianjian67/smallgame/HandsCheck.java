package io.github.jiaotianjian67.smallgame;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class HandsCheck {
    public static void main(String[] args){
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Standalone test has no world data pack to supply item defaults.
        for(var item:java.util.List.of(Items.WOODEN_SHOVEL,Items.SNOWBALL,Items.FEATHER)){
            var holder=item.builtInRegistryHolder();
            if(!holder.areComponentsBound())holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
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
