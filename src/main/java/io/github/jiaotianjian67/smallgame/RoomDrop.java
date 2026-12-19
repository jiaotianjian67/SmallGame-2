package io.github.jiaotianjian67.smallgame;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Vanilla item renderer. Only the room arbitration pass may transfer ownership. */
public final class RoomDrop extends ItemEntity {
    RoomDrop(ServerLevel world,Vec3 at,Item item){
        super(world,at.x,at.y,at.z,new ItemStack(item),0,0,0);
        setNeverPickUp();setNoGravity(true);setInvulnerable(true);
    }
    @Override public void tick(){baseTick();}
    @Override public void playerTouch(Player p){}
    @Override public boolean shouldBeSaved(){return false;}
}
