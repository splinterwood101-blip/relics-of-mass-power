package com.massrelics.relic;

import com.massrelics.MassRelics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;

/** You keep your relics when you die: they're taken out of the death drops and given back when you respawn. */
public final class RelicKeeping {
    public static void drops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer player)) return;
        List<ItemStack> kept = new ArrayList<>(player.getData(MassRelics.KEPT));
        e.getDrops().removeIf(drop -> {
            if (!(drop.getItem().getItem() instanceof RelicItem)) return false;
            kept.add(drop.getItem().copy());
            return true;
        });
        player.setData(MassRelics.KEPT, List.copyOf(kept));
    }

    public static void respawn(PlayerEvent.Clone e) {
        if (!e.isWasDeath()) return;
        for (ItemStack s : e.getOriginal().getData(MassRelics.KEPT)) e.getEntity().getInventory().add(s.copy());
    }

    private RelicKeeping() {}
}
