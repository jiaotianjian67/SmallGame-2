package io.github.jiaotianjian67.smallgame.mixin;

import java.util.List;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface RoleInfo {
    @Mutable @Accessor("entries")
    void smallgameEntries(List<ClientboundPlayerInfoUpdatePacket.Entry> entries);
}
