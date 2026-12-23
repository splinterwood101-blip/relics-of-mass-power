package com.massrelics.glutton;

import net.minecraft.world.entity.EntityType;

/** What a statue looks like: whose shape it has, and which ore it's made of. */
public interface Statue {
    String shape();
    float shapeScale();
    Ore ore();
    boolean deepslate();

    /** All of that in one number for syncing: the ore, and whether it's the deepslate kind. */
    static int pack(Ore ore, boolean deepslate) { return ore.ordinal() * 2 + (deepslate ? 1 : 0); }

    static EntityType<?> type(String shape) {
        var id = net.minecraft.resources.Identifier.tryParse(shape);
        return id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
    }
}
