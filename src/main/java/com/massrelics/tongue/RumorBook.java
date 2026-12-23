package com.massrelics.tongue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** What the relic remembers for a player: today's rumors, the deals made today, and the digs that aren't finished. */
public record RumorBook(long day, List<Offer> offers, int bought, List<Dig> digs) {
    /** A rumor for sale. direction: eighths of a turn, clockwise from north. */
    public record Offer(int tier, int direction, int rumor, boolean sold) {
        static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 2).fieldOf("tier").forGetter(Offer::tier), Codec.intRange(0, 7).fieldOf("direction").forGetter(Offer::direction),
                Codec.INT.fieldOf("rumor").forGetter(Offer::rumor), Codec.BOOL.fieldOf("sold").forGetter(Offer::sold)).apply(i, Offer::new));
        public static final StreamCodec<ByteBuf, Offer> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Offer::tier, ByteBufCodecs.VAR_INT, Offer::direction,
                ByteBufCodecs.VAR_INT, Offer::rumor, ByteBufCodecs.BOOL, Offer::sold, Offer::new);
    }

    /** A map that was bought. The spot itself is only put in the ground (placed) once the player gets close. */
    public record Dig(long id, ResourceKey<Level> level, BlockPos pos, boolean placed, int tier) {
        static final Codec<Dig> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("id").forGetter(Dig::id), Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(Dig::level),
                BlockPos.CODEC.fieldOf("pos").forGetter(Dig::pos), Codec.BOOL.fieldOf("placed").forGetter(Dig::placed),
                Codec.intRange(0, 2).fieldOf("tier").forGetter(Dig::tier)).apply(i, Dig::new));
    }

    public static final RumorBook EMPTY = new RumorBook(-1, List.of(), 0, List.of());
    public static final MapCodec<RumorBook> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.LONG.fieldOf("day").forGetter(RumorBook::day), Offer.CODEC.listOf().fieldOf("offers").forGetter(RumorBook::offers),
            Codec.INT.fieldOf("bought").forGetter(RumorBook::bought), Dig.CODEC.listOf().fieldOf("digs").forGetter(RumorBook::digs)).apply(i, RumorBook::new));

    public RumorBook newDay(long day) { return new RumorBook(day, List.of(), 0, digs); }

    RumorBook withOffers(List<Offer> now) { return new RumorBook(day, List.copyOf(now), bought, digs); }

    RumorBook sold(int offer, Dig dig) {
        List<Offer> o = new ArrayList<>(offers);
        Offer was = o.get(offer);
        o.set(offer, new Offer(was.tier(), was.direction(), was.rumor(), true));
        List<Dig> d = new ArrayList<>(digs);
        d.add(dig);
        return new RumorBook(day, List.copyOf(o), bought + 1, List.copyOf(d));
    }

    /** Swaps a dig for its new state, or takes it out when now is null. */
    RumorBook change(Dig old, Dig now) {
        List<Dig> d = new ArrayList<>(digs);
        int i = d.indexOf(old);
        if (i >= 0) { if (now == null) d.remove(i); else d.set(i, now); }
        return new RumorBook(day, offers, bought, List.copyOf(d));
    }
}
