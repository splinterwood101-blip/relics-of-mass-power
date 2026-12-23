package com.massrelics.relic;

import com.massrelics.MassRelics;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps every relic one of a kind, so Hector can hand back a lost one. Each relic he gives has a number; when he gives a new
 * copy the number goes up, and any older copy crumbles as soon as somebody carries it.
 */
public final class RelicCopies {
    /** On the item: whose relic it is and which copy. */
    public record Stamp(String owner, int number) {
        public static final Codec<Stamp> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("owner").forGetter(Stamp::owner), Codec.INT.fieldOf("number").forGetter(Stamp::number)).apply(i, Stamp::new));
        public static final StreamCodec<ByteBuf, Stamp> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Stamp::owner, ByteBufCodecs.VAR_INT, Stamp::number, Stamp::new);
    }

    /** With the world: the newest copy's number, and how far the relic had come when last seen. */
    public record Entry(int number, RelicData data) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("number").forGetter(Entry::number), RelicData.CODEC.fieldOf("data").forGetter(Entry::data)).apply(i, Entry::new));
    }

    private static String owner(ServerPlayer p, Relics.Relic r) { return p.getUUID() + "/" + r.id(); }
    private static Map<String, Entry> all(MinecraftServer s) { return s.overworld().getData(MassRelics.COPIES); }
    private static void put(MinecraftServer s, String owner, Entry e) {
        Map<String, Entry> now = new HashMap<>(all(s));
        now.put(owner, e);
        s.overworld().setData(MassRelics.COPIES, Map.copyOf(now));
    }

    /** A new copy: brand new when it's bought, with its old levels when it was lost. */
    public static ItemStack give(ServerPlayer p, Relics.Relic r, boolean lost) {
        MinecraftServer s = p.level().getServer();
        Entry old = all(s).get(owner(p, r));
        Entry now = new Entry(old == null ? 1 : old.number + 1, lost && old != null ? old.data : RelicData.NEW);
        put(s, owner(p, r), now);
        ItemStack stack = new ItemStack(r.item().get());
        stack.set(MassRelics.RELIC_DATA.get(), now.data);
        stack.set(MassRelics.STAMP.get(), new Stamp(owner(p, r), now.number));
        return stack;
    }

    public static boolean carries(ServerPlayer p, Relics.Relic r) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.getItem() == r.item().get() && !old(p.level().getServer(), s)) return true;
        }
        return false;
    }

    static boolean old(MinecraftServer s, ItemStack stack) {
        Stamp stamp = stack.get(MassRelics.STAMP.get());
        if (stamp == null) return false;
        Entry e = all(s).get(stamp.owner);
        return e != null && e.number > stamp.number;
    }

    /** Remembers the relic's levels, and gives relics bought before version 0.3 their number. */
    static void remember(ServerPlayer p, ItemStack stack) {
        MinecraftServer s = p.level().getServer();
        Stamp stamp = stack.get(MassRelics.STAMP.get());
        if (stamp == null) {
            Relics.Relic r = Relics.of(stack.getItem());
            if (r == null || !p.getData(MassRelics.OWNED).contains(r.id()) || all(s).containsKey(owner(p, r))) return;
            stamp = new Stamp(owner(p, r), 1);
            stack.set(MassRelics.STAMP.get(), stamp);
        }
        Entry e = all(s).get(stamp.owner);
        RelicData now = RelicItem.data(stack);
        if (e == null || e.number == stamp.number && !e.data.equals(now)) put(s, stamp.owner, new Entry(stamp.number, now));
    }

    static void crumble(ServerPlayer p, ItemStack stack) {
        p.sendSystemMessage(Component.translatable("relic.massrelics.crumbled", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
        stack.setCount(0);
    }

    private RelicCopies() {}
}
