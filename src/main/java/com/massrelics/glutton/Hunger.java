package com.massrelics.glutton;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** How a player's Stone Glutton is doing. ticks: until you turn to ore (awake) or until it can wake again (resting). */
public record Hunger(int phase, int ticks, int fed, int need, boolean greedy) {
    public static final int ASLEEP = 0, AWAKE = 1, RESTING = 2;
    public static final Hunger NONE = new Hunger(ASLEEP, 0, 0, 0, false);

    public static final MapCodec<Hunger> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.fieldOf("phase").forGetter(Hunger::phase), Codec.INT.fieldOf("ticks").forGetter(Hunger::ticks), Codec.INT.fieldOf("fed").forGetter(Hunger::fed),
            Codec.INT.fieldOf("need").forGetter(Hunger::need), Codec.BOOL.fieldOf("greedy").forGetter(Hunger::greedy)).apply(i, Hunger::new));
    public static final StreamCodec<ByteBuf, Hunger> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hunger::phase, ByteBufCodecs.VAR_INT, Hunger::ticks,
            ByteBufCodecs.VAR_INT, Hunger::fed, ByteBufCodecs.VAR_INT, Hunger::need, ByteBufCodecs.BOOL, Hunger::greedy, Hunger::new);

    public boolean awake() { return phase == AWAKE; }
    public boolean full() { return awake() && fed >= need; }
    Hunger ticks(int now) { return new Hunger(phase, Math.max(0, now), fed, need, greedy); }
}
