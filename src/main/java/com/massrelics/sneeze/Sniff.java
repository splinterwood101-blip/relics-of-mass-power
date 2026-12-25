package com.massrelics.sneeze;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** On the item, for its animations: since when the player is cranking (0: not), and when they last sneezed (game time). */
public record Sniff(long since, long sneezed) {
    public static final Sniff NONE = new Sniff(0, 0);
    public static final StreamCodec<ByteBuf, Sniff> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Sniff::since, ByteBufCodecs.VAR_LONG, Sniff::sneezed, Sniff::new);
    /** How long the sneeze itself is acted out, in ticks. */
    public static final int CHOO = 12;

    /** Ticks of cranking so far, or -1. */
    public float cranking(double now) { return since > 0 ? (float) Math.max(0, now - since) : -1; }
    /** 1 right at the sneeze, down to 0 when it's over. */
    public float sneezing(double now) { return sneezed > 0 && now - sneezed < CHOO ? (float) (1 - Math.max(0, now - sneezed) / CHOO) : 0; }
}
