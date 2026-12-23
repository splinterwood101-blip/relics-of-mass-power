package com.massrelics.glutton;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * What a statue can be made of. evolution: from when the glutton can make it. weight: how common it is next to the others.
 * most: the most pieces one statue holds.
 */
public enum Ore {
    STONE(Blocks.STONE, Blocks.DEEPSLATE, 99, 0, 1, false), // from spawner mobs: worth nothing
    COAL(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, 0, 30, 12, false),
    COPPER(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, 0, 26, 8, false),
    IRON(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, 1, 28, 12, false),
    GOLD(Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, 2, 16, 10, false),
    REDSTONE(Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, 3, 12, 6, false),
    LAPIS(Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, 3, 9, 5, false),
    EMERALD(Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, 4, 6, 5, false),
    DIAMOND(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, 5, 7, 4, false),
    NETHER_GOLD(Blocks.NETHER_GOLD_ORE, Blocks.NETHER_GOLD_ORE, 7, 44, 12, true),
    QUARTZ(Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_QUARTZ_ORE, 7, 50, 12, true),
    DEBRIS(Blocks.ANCIENT_DEBRIS, Blocks.ANCIENT_DEBRIS, 7, 5, 1, true);

    private final Block block, deep;
    public final int evolution, weight, most;
    public final boolean nether;

    Ore(Block block, Block deep, int evolution, int weight, int most, boolean nether) {
        this.block = block;
        this.deep = deep;
        this.evolution = evolution;
        this.weight = weight;
        this.most = most;
        this.nether = nether;
    }

    public Block block(boolean deepslate) { return deepslate ? deep : block; }

    /** The block's own picture, taken from the game (or the player's resource pack). */
    public String texture(boolean deepslate) {
        return "textures/block/" + (this == DEBRIS ? "ancient_debris_side" : BuiltInRegistries.BLOCK.getKey(block(deepslate)).getPath()) + ".png";
    }

    /** greed: extra souls eaten at evolution 8; each one makes gold and better more likely. */
    public static Ore roll(RandomSource rnd, int evolution, boolean nether, int greed) {
        float total = 0;
        for (Ore o : values()) total += o.chance(evolution, nether, greed);
        float at = rnd.nextFloat() * total;
        for (Ore o : values()) if ((at -= o.chance(evolution, nether, greed)) < 0) return o;
        return nether ? QUARTZ : COAL;
    }

    private float chance(int evolution, boolean nether, int greed) {
        if (this.evolution > evolution || this.nether != nether) return 0;
        boolean good = this == GOLD || this == EMERALD || this == DIAMOND || this == DEBRIS;
        return weight * (good ? 1 + 0.35f * greed : 1);
    }

    public static Ore byId(int i) { return values()[Math.floorMod(i, values().length)]; }
}
