package com.massrelics.glutton;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Stone Glutton: wake it in a cave and feed it souls before the time runs out, or become an ore statue yourself.
 * Its numbers are here. Each list goes from evolution 0 to evolution 8.
 */
public class StoneGluttonItem extends RelicItem {
    private static final int[] SOULS = {6, 7, 8, 9, 10, 12, 13, 14, 16};
    private static final int[] SECONDS = {120, 125, 130, 140, 150, 160, 170, 180, 200};
    public static final int REST_SECONDS = 120, GREED_SECONDS = 10;
    /** From evolution 5, how often a statue comes to life. */
    public static final float LIVING_CHANCE = 0.12f;

    public StoneGluttonItem(Properties p) { super(p.component(MassRelics.MOUTH.get(), Mouth.SHUT)); }

    public static int souls(RelicData d) { return SOULS[d.evolution()]; }
    public static int seconds(RelicData d) { return SECONDS[d.evolution()]; }

    public static ItemStack find(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.getItem() instanceof StoneGluttonItem) return s;
        }
        return ItemStack.EMPTY;
    }

    static void mouth(ItemStack stack, Mouth mouth) {
        stack.set(MassRelics.MOUTH.get(), mouth);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(mouth.open()), List.of(), List.of()));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) Glutton.use(p, player.getItemInHand(hand));
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack now, boolean slotChanged) { return slotChanged || old.getItem() != now.getItem(); }

    @Override
    protected void stats(RelicData d, Consumer<Component> out) {
        out.accept(Component.translatable("relic.massrelics.stone_glutton.hunger", souls(d)).withStyle(ChatFormatting.RED));
        out.accept(Component.translatable("relic.massrelics.stone_glutton.time", Glutton.clock(seconds(d) * 20)).withStyle(ChatFormatting.RED));
        for (int e = 0; e <= d.evolution(); e++) out.accept(Component.translatable("relic.massrelics.stone_glutton.power." + e).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
