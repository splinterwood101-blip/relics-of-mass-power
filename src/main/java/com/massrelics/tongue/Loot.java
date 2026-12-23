package com.massrelics.tongue;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.List;

/**
 * What the chests hold. In each list, weight is how common a find is next to the others. Longer trips bring bigger amounts
 * and make the rare half of a list more likely; so does evolution 7.
 */
final class Loot {
    /** item null: an enchanted book, with min as its enchanting level */
    private record Find(int weight, Item item, int min, int max, boolean rare) {}
    private static Find f(int weight, Item item, int min, int max) { return new Find(weight, item, min, max, false); }
    private static Find rare(int weight, Item item, int min, int max) { return new Find(weight, item, min, max, true); }

    private static final List<Find> NORMAL = List.of(
            f(36, Items.EMERALD, 4, 9), f(28, Items.GOLD_INGOT, 3, 8), rare(14, Items.GOLDEN_APPLE, 1, 1), rare(12, Items.DIAMOND, 1, 2), rare(10, null, 12, 0));
    private static final List<Find> SPECIAL = List.of(
            f(22, Items.EMERALD, 10, 20), f(22, Items.GOLD_INGOT, 8, 18), f(18, Items.DIAMOND, 2, 4), f(12, Items.GOLDEN_APPLE, 2, 3),
            rare(18, null, 25, 0), rare(5, Items.NETHERITE_SCRAP, 1, 1), rare(3, Items.ENCHANTED_GOLDEN_APPLE, 1, 1));
    private static final List<Find> NETHER = List.of(
            f(24, Items.GOLD_INGOT, 12, 24), f(14, Items.BLAZE_ROD, 3, 7), f(10, Items.GHAST_TEAR, 1, 3), f(12, Items.QUARTZ, 16, 32),
            rare(16, null, 25, 0), rare(12, Items.NETHERITE_SCRAP, 1, 2), rare(7, Items.ANCIENT_DEBRIS, 1, 1), rare(5, Items.WITHER_SKELETON_SKULL, 1, 1));
    private static final List<Find> PALE = List.of(
            f(24, Items.RESIN_CLUMP, 12, 28), f(18, Items.EMERALD, 12, 24), f(18, Items.GOLD_INGOT, 10, 20), f(14, Items.DIAMOND, 2, 5),
            rare(18, null, 28, 0), rare(5, Items.CREAKING_HEART, 1, 1), rare(3, Items.ENCHANTED_GOLDEN_APPLE, 1, 1));
    private static final List<Find> DARK = List.of(
            f(20, Items.EXPERIENCE_BOTTLE, 10, 22), f(20, Items.DIAMOND, 3, 6), f(16, Items.ECHO_SHARD, 1, 3), f(10, Items.DISC_FRAGMENT_5, 1, 3),
            rare(20, null, 30, 0), rare(8, Items.SCULK_CATALYST, 1, 2), rare(6, Items.ENCHANTED_GOLDEN_APPLE, 1, 1));

    static ItemStack roll(ServerLevel level, RandomSource rnd, Kind kind, int tier, boolean richer) {
        List<Find> list = switch (kind) { case NORMAL -> NORMAL; case SPECIAL -> SPECIAL; case NETHER -> NETHER; case PALE -> PALE; case DARK -> DARK; };
        float rareBoost = 1 + (kind == Kind.NORMAL || kind == Kind.SPECIAL ? 0.4f * tier : 0) + (richer ? 0.6f : 0);
        float amount = (kind == Kind.NORMAL || kind == Kind.SPECIAL ? 1 + 0.5f * tier : 1) * (richer ? 1.5f : 1);
        float total = 0;
        for (Find x : list) total += x.weight * (x.rare ? rareBoost : 1);
        float at = rnd.nextFloat() * total;
        Find won = list.getFirst();
        for (Find x : list) if ((at -= x.weight * (x.rare ? rareBoost : 1)) < 0) { won = x; break; }
        if (won.item == null) {
            var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.ON_RANDOM_LOOT);
            return EnchantmentHelper.enchantItem(rnd, new ItemStack(Items.BOOK), won.min + 5 * tier + (richer ? 5 : 0), level.registryAccess(), enchantments);
        }
        int n = won.max == 1 ? 1 : Math.round(rnd.nextIntBetweenInclusive(won.min, won.max) * amount); // the single treasures stay single
        return new ItemStack(won.item, Math.min(n, won.item.getDefaultMaxStackSize()));
    }

    private Loot() {}
}
