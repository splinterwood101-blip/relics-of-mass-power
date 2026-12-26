package com.massrelics.relic;

import com.massrelics.MassRelics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.function.Supplier;

/** Every relic in Hector's catalog, in order. To add one: register its item in MassRelics and add a line here. */
public final class Relics {
    public static final int PRICE = 32;

    /** tags: the six tags it was designed from, which the catalog shows and searches */
    public record Relic(Identifier id, Supplier<? extends Item> item, List<String> tags) {
        public Component name() { return item.get().getDefaultInstance().getHoverName(); }
        public Component description() { return Component.translatable(item.get().getDescriptionId() + ".desc"); }
    }

    public static final List<Relic> ALL = List.of(
            new Relic(MassRelics.id("loose_tongue"), MassRelics.LOOSE_TONGUE,
                    List.of("Villager", "Trading", "Gamble", "Exploring", "Rumor", "Treasure")),
            new Relic(MassRelics.id("stone_glutton"), MassRelics.STONE_GLUTTON,
                    List.of("Poison", "Cave", "Greed", "Curse", "Hunger", "Double-edged")),
            new Relic(MassRelics.id("great_distraction"), MassRelics.GREAT_DISTRACTION,
                    List.of("Sound", "Explosion", "Clone", "Trap", "Theater", "Joke")),
            new Relic(MassRelics.id("dragon_pepper"), MassRelics.DRAGON_PEPPER,
                    List.of("Draconic", "Speed", "Power", "Joke", "Sneeze", "Ice")),
            new Relic(MassRelics.id("earth_mirror"), MassRelics.EARTH_MIRROR,
                    List.of("Earth", "Mirror", "Peaceful", "Building", "Memory", "Chunk effect")));

    public static Relic get(Identifier id) {
        for (Relic r : ALL) if (r.id().equals(id)) return r;
        return null;
    }

    public static Relic of(Item item) {
        for (Relic r : ALL) if (r.item().get() == item) return r;
        return null;
    }

    private Relics() {}
}
