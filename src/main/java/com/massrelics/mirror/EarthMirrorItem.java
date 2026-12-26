package com.massrelics.mirror;

import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** The Earth Mirror: what you build on one side of the chunk also appears on the other. Mirroring is in EarthMirror, the reflection's work in Workshop. */
public class EarthMirrorItem extends RelicItem {
    /** From which evolution each option can be used. */
    public static final int TURN = 1, BREAK = 2, CORNERS = 3, REFLECTION = 4, CHESTS = 5, MEMORY = 6, BIG = 7, WORLD = 8;

    public EarthMirrorItem(Properties p) { super(p); }

    public static ItemStack find(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (player.getInventory().getItem(i).getItem() instanceof EarthMirrorItem) return player.getInventory().getItem(i);
        return ItemStack.EMPTY;
    }

    /** Blocks a second for each reflection. */
    public static int speed(int evolution) { return switch (evolution) { case 4 -> 2; case 5 -> 3; case 6 -> 4; case 7 -> 6; default -> 8; }; }
    public static int reflections(int evolution) { return evolution >= WORLD ? 3 : 1; }
    public static int memories(int evolution) { return evolution >= WORLD ? 5 : evolution >= MEMORY ? 1 : 0; }
    /** The longest side of an area. */
    public static int reach(int evolution) { return evolution >= BIG ? 48 : evolution >= MEMORY ? 32 : 16; }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) EarthMirror.use(p, player.getItemInHand(hand));
        return InteractionResult.CONSUME;
    }

    @Override
    protected void stats(RelicData d, Consumer<Component> out) {
        int e = d.evolution();
        if (e >= REFLECTION) out.accept(Component.translatable("relic.massrelics.earth_mirror.speed", speed(e), reflections(e)).withStyle(ChatFormatting.GREEN));
        for (int i = 0; i <= e; i++) out.accept(Component.translatable("relic.massrelics.earth_mirror.power." + i).withStyle(ChatFormatting.LIGHT_PURPLE));
        out.accept(Component.translatable("relic.massrelics.earth_mirror.menu").withStyle(ChatFormatting.GRAY));
    }
}
