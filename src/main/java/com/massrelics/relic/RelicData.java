package com.massrelics.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** How far a relic has come. Reaching level 10 evolves it and puts it back to level 1, up to 8 evolutions. */
public record RelicData(int evolution, int level, int xp) {
    public static final int MAX_LEVEL = 10, MAX_EVOLUTION = 8;
    public static final RelicData NEW = new RelicData(0, 1, 0);

    public static final Codec<RelicData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, MAX_EVOLUTION).optionalFieldOf("evolution", 0).forGetter(RelicData::evolution),
            Codec.intRange(1, MAX_LEVEL).optionalFieldOf("level", 1).forGetter(RelicData::level),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("xp", 0).forGetter(RelicData::xp)).apply(i, RelicData::new));
    public static final StreamCodec<ByteBuf, RelicData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RelicData::evolution, ByteBufCodecs.VAR_INT, RelicData::level, ByteBufCodecs.VAR_INT, RelicData::xp, RelicData::new);

    public boolean maxed() { return evolution >= MAX_EVOLUTION; }

    /** XP to the next level: quick at first, and every evolution asks for half as much again as the first one did. */
    public int needed() { return (4 + 2 * level) * (2 + evolution) / 2; }

    public RelicData plus(int amount) {
        RelicData d = new RelicData(evolution, level, xp + amount);
        while (!d.maxed() && d.xp >= d.needed()) {
            int left = d.xp - d.needed();
            d = d.level + 1 >= MAX_LEVEL ? new RelicData(d.evolution + 1, 1, left) : new RelicData(d.evolution, d.level + 1, left);
        }
        return d.maxed() ? new RelicData(MAX_EVOLUTION, 1, 0) : d;
    }
}
