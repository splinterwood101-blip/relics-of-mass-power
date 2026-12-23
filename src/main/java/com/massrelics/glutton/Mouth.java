package com.massrelics.glutton;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** On the item, for its animations: whether the mouth is open, since when, and when it last ate (game time). */
public record Mouth(boolean open, long since, long ate) {
    public static final Mouth SHUT = new Mouth(false, 0, 0);
    public static final Codec<Mouth> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.BOOL.fieldOf("open").forGetter(Mouth::open),
            Codec.LONG.fieldOf("since").forGetter(Mouth::since), Codec.LONG.fieldOf("ate").forGetter(Mouth::ate)).apply(i, Mouth::new));
    public static final StreamCodec<ByteBuf, Mouth> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Mouth::open, ByteBufCodecs.VAR_LONG, Mouth::since,
            ByteBufCodecs.VAR_LONG, Mouth::ate, Mouth::new);
}
