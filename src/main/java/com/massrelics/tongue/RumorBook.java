package com.massrelics.tongue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What the relic remembers for a player: what each villager is saying today, the deals made today, and the digs that aren't finished. */
public record RumorBook(long day, Map<UUID, List<Offer>> villagers, int bought, List<Dig> digs) {
    /** A rumor for sale. direction: eighths of a turn, clockwise from north. target: only for places that had to be looked up. */
    public record Offer(Kind kind, int tier, int direction, int rumor, boolean sold, Optional<BlockPos> target) {
        static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Kind.CODEC.optionalFieldOf("kind", Kind.NORMAL).forGetter(Offer::kind),
                Codec.intRange(0, 2).fieldOf("tier").forGetter(Offer::tier), Codec.intRange(0, 7).fieldOf("direction").forGetter(Offer::direction),
                Codec.INT.fieldOf("rumor").forGetter(Offer::rumor), Codec.BOOL.fieldOf("sold").forGetter(Offer::sold),
                BlockPos.CODEC.optionalFieldOf("target").forGetter(Offer::target)).apply(i, Offer::new));
        public static final StreamCodec<ByteBuf, Offer> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.map(k -> Kind.values()[Math.floorMod(k, Kind.values().length)], Kind::ordinal), Offer::kind, ByteBufCodecs.VAR_INT, Offer::tier,
                ByteBufCodecs.VAR_INT, Offer::direction, ByteBufCodecs.VAR_INT, Offer::rumor, ByteBufCodecs.BOOL, Offer::sold,
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Offer::target, Offer::new);

        public int price() { return kind.price(tier); }
        /** Its text in the language file. */
        public String text() { return "rumor.massrelics." + (kind == Kind.NORMAL ? "" : kind.name + ".") + rumor; }
    }

    /** A map that was bought. The spot itself is only put in the ground (placed) once the player gets close. paid: the emeralds it cost. */
    public record Dig(long id, ResourceKey<Level> level, BlockPos pos, boolean placed, int tier, Kind kind, int paid) {
        static final Codec<Dig> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("id").forGetter(Dig::id), Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(Dig::level),
                BlockPos.CODEC.fieldOf("pos").forGetter(Dig::pos), Codec.BOOL.fieldOf("placed").forGetter(Dig::placed),
                Codec.intRange(0, 2).fieldOf("tier").forGetter(Dig::tier), Kind.CODEC.optionalFieldOf("kind", Kind.NORMAL).forGetter(Dig::kind),
                Codec.INT.optionalFieldOf("paid", 5).forGetter(Dig::paid)).apply(i, Dig::new));

        Dig placedAt(BlockPos spot) { return new Dig(id, level, spot, true, tier, kind, paid); }
    }

    public static final RumorBook EMPTY = new RumorBook(-1, Map.of(), 0, List.of());
    public static final MapCodec<RumorBook> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.LONG.fieldOf("day").forGetter(RumorBook::day),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Offer.CODEC.listOf()).optionalFieldOf("villagers", Map.of()).forGetter(RumorBook::villagers),
            Codec.INT.fieldOf("bought").forGetter(RumorBook::bought), Dig.CODEC.listOf().fieldOf("digs").forGetter(RumorBook::digs)).apply(i, RumorBook::new));

    public RumorBook newDay(long day) { return new RumorBook(day, Map.of(), 0, digs); }

    public List<Offer> offers(UUID villager) { return villagers.getOrDefault(villager, List.of()); }

    RumorBook withOffers(UUID villager, List<Offer> now) {
        Map<UUID, List<Offer>> all = new HashMap<>(villagers);
        all.put(villager, List.copyOf(now));
        return new RumorBook(day, Map.copyOf(all), bought, digs);
    }

    RumorBook sold(UUID villager, int offer) {
        List<Offer> o = new ArrayList<>(offers(villager));
        Offer was = o.get(offer);
        o.set(offer, new Offer(was.kind(), was.tier(), was.direction(), was.rumor(), true, was.target()));
        RumorBook now = withOffers(villager, o);
        return new RumorBook(day, now.villagers, bought + 1, digs);
    }

    RumorBook with(Dig dig) {
        List<Dig> d = new ArrayList<>(digs);
        d.add(dig);
        return new RumorBook(day, villagers, bought, List.copyOf(d));
    }

    /** Swaps a dig for its new state, or takes it out when now is null. */
    RumorBook change(Dig old, Dig now) {
        List<Dig> d = new ArrayList<>(digs);
        int i = d.indexOf(old);
        if (i >= 0) { if (now == null) d.remove(i); else d.set(i, now); }
        return new RumorBook(day, villagers, bought, List.copyOf(d));
    }
}
