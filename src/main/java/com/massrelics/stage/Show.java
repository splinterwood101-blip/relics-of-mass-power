package com.massrelics.stage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A player's shows, in game time: when the one on stage ends, how many mobs are watching it, and when the next one may start. */
public record Show(long ends, int crowd, long ready) {
    public static final Show NONE = new Show(0, 0, 0);
    public static final MapCodec<Show> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Codec.LONG.fieldOf("ends").forGetter(Show::ends),
            Codec.INT.fieldOf("crowd").forGetter(Show::crowd), Codec.LONG.fieldOf("ready").forGetter(Show::ready)).apply(i, Show::new));
    public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Show::ends, ByteBufCodecs.VAR_INT, Show::crowd,
            ByteBufCodecs.VAR_LONG, Show::ready, Show::new);
}
