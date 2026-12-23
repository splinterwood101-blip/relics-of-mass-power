package com.massrelics.relic;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Right-click to gain XP. Only here to try out levels and evolutions before the first real relic. */
public class PracticeRelicItem extends RelicItem {
    public PracticeRelicItem(Properties p) { super(p); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp) gainXp(sp, player.getItemInHand(hand), 5);
        return InteractionResult.SUCCESS;
    }
}
