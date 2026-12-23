package com.massrelics.tongue;

import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * The Loose Tongue and Liar's Compass: show it to a villager and they sell you maps to things they've heard are buried.
 * All its numbers are here. Each list goes from evolution 0 to evolution 8.
 */
public class LooseTongueItem extends RelicItem {
    private static final int[] LUCK = {40, 50, 50, 50, 50, 65, 65, 65, 65};
    private static final int[] DEALS = {2, 2, 3, 3, 3, 3, 5, 5, 5};
    private static final int[] LOOT_MIN = {1, 1, 1, 2, 2, 2, 2, 3, 3}, LOOT_MAX = {2, 2, 2, 3, 3, 3, 3, 5, 5};
    private static final int[] TIER = {0, 0, 0, 0, 1, 1, 1, 1, 2};

    /** short, medium and long trips: emeralds for the map, and how far away the spot is */
    public static final int[] PRICE = {5, 9, 14}, NEAR = {80, 250, 600}, FAR = {200, 500, 1000};
    /** A dig's XP by kind of rumor (normal, special, nether, pale, dark). An empty spot gives half. */
    public static final int[] XP = {28, 42, 50, 50, 60};
    /** By evolution, how often a rumor is about one of the special places. */
    private static final float[] SPECIAL_CHANCE = {0, 0, 0, 0.25f, 0.3f, 0.4f, 0.4f, 0.4f, 0.4f};
    /** How many rumors each villager has in a day. */
    public static final int RUMORS_MIN = 2, RUMORS_MAX = 4;
    /** From evolution 8, how often there's a second chest, and then a third. */
    public static final float SECOND_CHEST = 0.4f, THIRD_CHEST = 0.25f;
    /** From evolution 2, how often something undead comes up with the dig. */
    public static final float UNDEAD_CHANCE = 0.25f;

    public LooseTongueItem(Properties p) { super(p); }

    /** Every level also adds half a percent of luck. */
    public static float luck(RelicData d) { return LUCK[d.evolution()] + (d.level() - 1) * 0.5f; }
    public static int deals(RelicData d) { return DEALS[d.evolution()]; }
    public static int lootMin(RelicData d) { return LOOT_MIN[d.evolution()]; }
    public static int lootMax(RelicData d) { return LOOT_MAX[d.evolution()]; }
    public static float specialChance(RelicData d) { return SPECIAL_CHANCE[d.evolution()]; }
    public static int tier(RelicData d) { return TIER[d.evolution()]; }
    public static boolean eye(RelicData d) { return d.evolution() >= 1; }
    public static boolean chests(RelicData d) { return d.evolution() >= 2; }
    public static boolean refunds(RelicData d) { return d.evolution() >= 6; }
    public static boolean richer(RelicData d) { return d.evolution() >= 7; }
    public static boolean moreChests(RelicData d) { return d.evolution() >= 8; }

    public static ItemStack find(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.getItem() instanceof LooseTongueItem) return s;
        }
        return ItemStack.EMPTY;
    }

    @Override
    protected void stats(RelicData d, Consumer<Component> out) {
        String luck = luck(d) % 1 == 0 ? Integer.toString((int) luck(d)) : Float.toString(luck(d));
        out.accept(Component.translatable("relic.massrelics.loose_tongue.luck", luck).withStyle(ChatFormatting.GREEN));
        out.accept(Component.translatable("relic.massrelics.loose_tongue.distance", Component.translatable("relic.massrelics.loose_tongue.trip." + tier(d))).withStyle(ChatFormatting.GREEN));
        out.accept(Component.translatable("relic.massrelics.loose_tongue.deals", deals(d)).withStyle(ChatFormatting.GREEN));
        out.accept(Component.translatable("relic.massrelics.loose_tongue.loot", lootMin(d), lootMax(d)).withStyle(ChatFormatting.GREEN));
        for (int e = 1; e <= d.evolution(); e++) out.accept(Component.translatable("relic.massrelics.loose_tongue.power." + e).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
