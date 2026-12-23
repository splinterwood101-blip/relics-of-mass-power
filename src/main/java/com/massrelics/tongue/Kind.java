package com.massrelics.tongue;

import com.massrelics.chest.LootChest;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/** What a rumor can lead to. evolution: from when villagers tell this kind. price: emeralds, or 0 when it goes by distance. */
public enum Kind {
    NORMAL("normal", 0, 0, LootChest.Look.NORMAL, null),
    SPECIAL("special", 3, 0, LootChest.Look.BETTER, null),
    NETHER("nether", 4, 24, LootChest.Look.NETHER, null),
    PALE("pale", 5, 28, LootChest.Look.CREAKING, Biomes.PALE_GARDEN),
    DARK("dark", 5, 32, LootChest.Look.SCULK, Biomes.DEEP_DARK);

    public final String name;
    public final int evolution, price;
    public final LootChest.Look look;
    /** the biome it has to be in, or null for anywhere */
    public final ResourceKey<Biome> biome;

    Kind(String name, int evolution, int price, LootChest.Look look, ResourceKey<Biome> biome) {
        this.name = name;
        this.evolution = evolution;
        this.price = price;
        this.look = look;
        this.biome = biome;
    }

    static final Codec<Kind> CODEC = Codec.intRange(0, values().length - 1).xmap(i -> values()[i], Kind::ordinal);

    /** Special maps cost three times as much as a normal map for the same trip. */
    public int price(int tier) { return price > 0 ? price : LooseTongueItem.PRICE[tier] * (this == SPECIAL ? 3 : 1); }
    /** Spots that always hold something: a chest, or a mini boss carrying the loot. */
    public boolean guarded() { return this == SPECIAL || this == NETHER; }
    /** Spots inside caves, where the ground isn't the surface. */
    public boolean cave() { return this == NETHER || this == DARK; }
}
