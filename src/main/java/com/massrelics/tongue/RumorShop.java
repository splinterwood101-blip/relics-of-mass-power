package com.massrelics.tongue;

import com.massrelics.MassRelics;
import com.massrelics.hector.Hector;
import com.massrelics.net.Packets;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The villagers' secret shop: right-click one with the relic to hear rumors and buy the maps that go with them. */
public final class RumorShop {
    /** How many rumors are written in the language file (rumor.massrelics.0 and up). */
    private static final int RUMORS = 16, KIND_RUMORS = 4;
    /** Where a search for a rare biome came up empty, so it isn't done again for every rumor. */
    private static final Map<String, BlockPos> NOTHING_NEAR = new HashMap<>();

    public static void rightClick(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getItemStack().getItem() instanceof LooseTongueItem) || !(e.getTarget() instanceof Villager v) || v.isBaby()) return;
        e.setCanceled(true); // instead of the normal trades
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getEntity() instanceof ServerPlayer p) open(p, v);
    }

    public static void open(ServerPlayer p, Villager v) {
        if (!p.level().dimensionType().hasSkyLight()) {
            p.sendOverlayMessage(Component.translatable("rumor.massrelics.nowhere"));
            return;
        }
        RelicData d = RelicItem.data(LooseTongueItem.find(p));
        RumorBook book = today(p, d, v);
        say(v, SoundEvents.VILLAGER_AMBIENT);
        Packets.openRumors(p, v.getId(), book.offers(v.getUUID()), LooseTongueItem.deals(d) - book.bought());
    }

    /** Every villager hears their own rumors, new ones each day. The deals are the player's own, however many villagers they ask. */
    private static RumorBook today(ServerPlayer p, RelicData d, Villager v) {
        long day = Math.floorDiv(p.level().getDefaultClockTime(), 24000L);
        RumorBook book = p.getData(MassRelics.RUMORS);
        if (book.day() != day) book = book.newDay(day);
        if (book.offers(v.getUUID()).isEmpty()) {
            RandomSource rnd = p.getRandom();
            List<RumorBook.Offer> offers = new ArrayList<>();
            int count = rnd.nextIntBetweenInclusive(LooseTongueItem.RUMORS_MIN, LooseTongueItem.RUMORS_MAX);
            while (offers.size() < count) {
                Kind kind = Kind.NORMAL;
                if (rnd.nextFloat() < LooseTongueItem.specialChance(d)) {
                    List<Kind> known = Arrays.stream(Kind.values()).filter(k -> k != Kind.NORMAL && d.evolution() >= k.evolution).toList();
                    if (!known.isEmpty()) kind = known.get(rnd.nextInt(known.size()));
                }
                RumorBook.Offer offer = offer(p, d, kind);
                if (offer != null && offers.stream().noneMatch(o -> o.text().equals(offer.text()))) offers.add(offer);
            }
            book = book.withOffers(v.getUUID(), offers);
        }
        p.setData(MassRelics.RUMORS, book);
        return book;
    }

    /** Makes up one rumor. Null when there's no such place anywhere near (a pale forest, a deep dark). */
    public static RumorBook.Offer offer(ServerPlayer p, RelicData d, Kind kind) {
        RandomSource rnd = p.getRandom();
        int best = LooseTongueItem.tier(d), tier = rnd.nextFloat() < 0.6f ? best : rnd.nextInt(best + 1), direction = rnd.nextInt(8);
        if (kind.biome == null) return new RumorBook.Offer(kind, tier, direction, rnd.nextInt(kind == Kind.NORMAL ? RUMORS : KIND_RUMORS), false, Optional.empty());
        String key = p.getUUID() + kind.name + p.level().dimension();
        BlockPos nothing = NOTHING_NEAR.get(key);
        if (nothing != null && nothing.distSqr(p.blockPosition()) < 1000 * 1000) return null; // already looked around here
        BlockPos found = findBiome(p.level(), p.blockPosition(), kind);
        if (found == null) {
            NOTHING_NEAR.put(key, p.blockPosition());
            return null;
        }
        double angle = Math.toDegrees(Math.atan2(found.getX() - p.getX(), p.getZ() - found.getZ()));
        return new RumorBook.Offer(kind, 2, Math.floorMod(Math.round(angle / 45), 8), rnd.nextInt(KIND_RUMORS), false, Optional.of(found));
    }

    /** Looks in growing circles for the kind's biome, without making any land. Starts off to one side, so it isn't the same one every time. */
    private static BlockPos findBiome(ServerLevel level, BlockPos from, Kind kind) {
        RandomSource rnd = level.getRandom();
        double turn = rnd.nextDouble() * Math.PI * 2, off = rnd.nextDouble() * 600;
        int cx = from.getX() + (int) (Math.cos(turn) * off), cz = from.getZ() + (int) (Math.sin(turn) * off), y = kind == Kind.DARK ? -44 : level.getSeaLevel() + 12;
        for (int r = 96; r <= 8000; r += r < 4000 ? 96 : 144) { // pale forests are rare
            int points = Math.max(6, (int) (2 * Math.PI * r / (r < 4000 ? 96 : 144)));
            double start = rnd.nextDouble() * Math.PI * 2;
            for (int i = 0; i < points; i++) {
                double a = start + i * 2 * Math.PI / points;
                BlockPos at = new BlockPos(cx + (int) (Math.cos(a) * r), y, cz + (int) (Math.sin(a) * r));
                if (level.getUncachedNoiseBiome(at.getX() >> 2, y >> 2, at.getZ() >> 2).is(kind.biome) && level.getWorldBorder().isWithinBounds(at)) return at;
            }
        }
        return null;
    }

    /** Checks everything again on the server. */
    public static void buy(ServerPlayer p, int villager, int index) {
        ItemStack relic = LooseTongueItem.find(p);
        if (relic.isEmpty() || !p.isAlive() || !(p.level().getEntity(villager) instanceof Villager v) || !v.isAlive() || v.distanceToSqr(p) > 64
                || !p.level().dimensionType().hasSkyLight()) return;
        RelicData d = RelicItem.data(relic);
        RumorBook book = today(p, d, v);
        List<RumorBook.Offer> offers = book.offers(v.getUUID());
        if (index < 0 || index >= offers.size() || offers.get(index).sold() || book.bought() >= LooseTongueItem.deals(d)) return;
        RumorBook.Offer offer = offers.get(index);
        if (!p.hasInfiniteMaterials() && !Hector.pay(p.getInventory(), Items.EMERALD, offer.price())) {
            say(v, SoundEvents.VILLAGER_NO);
            return;
        }
        p.setData(MassRelics.RUMORS, book.sold(v.getUUID(), index));
        deal(p, offer);
        say(v, SoundEvents.VILLAGER_YES);
        open(p, v); // refreshes the open shop
    }

    /** Hands over the map and remembers the dig. */
    public static RumorBook.Dig deal(ServerPlayer p, RumorBook.Offer offer) {
        ServerLevel level = p.level();
        BlockPos from = p.blockPosition();
        if (offer.kind() == Kind.NETHER) {
            level = level.getServer().getLevel(Level.NETHER);
            from = new BlockPos(from.getX() / 8, 64, from.getZ() / 8); // where a portal from here would come out
        }
        BlockPos target = offer.target().isPresent() ? offer.target().get() : target(level, from, offer);
        long id = p.getRandom().nextLong();
        RumorBook.Dig dig = new RumorBook.Dig(id, level.dimension(), target, false, offer.tier(), offer.kind(), offer.price());
        p.setData(MassRelics.RUMORS, p.getData(MassRelics.RUMORS).with(dig));
        ItemStack map = map(level, target, offer, id);
        if (!p.addItem(map)) p.spawnAtLocation(p.level(), map);
        return dig;
    }

    /** A place in the rumor's direction, on dry land if there is any. */
    private static BlockPos target(ServerLevel level, BlockPos from, RumorBook.Offer offer) {
        RandomSource rnd = level.getRandom();
        BlockPos pos = from;
        for (int i = 0; i < 48; i++) {
            double spread = i < 24 ? 22 : 180; // only looks the other way when that whole direction is sea
            double angle = Math.toRadians(offer.direction() * 45 + (rnd.nextDouble() * 2 - 1) * spread);
            boolean nether = offer.kind() == Kind.NETHER; // the Nether is slow and dangerous to cross, so trips there stay short
            int near = nether ? 80 : LooseTongueItem.NEAR[offer.tier()], far = nether ? 220 : LooseTongueItem.FAR[offer.tier()];
            double dist = near + rnd.nextDouble() * (far - near);
            pos = new BlockPos(from.getX() + (int) (Math.sin(angle) * dist), level.getSeaLevel(), from.getZ() - (int) (Math.cos(angle) * dist));
            var biome = level.getUncachedNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2); // doesn't have to make the land yet
            if (level.getWorldBorder().isWithinBounds(pos) && !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER)) break;
        }
        return pos;
    }

    private static ItemStack map(ServerLevel level, BlockPos target, RumorBook.Offer offer, long id) {
        ItemStack map = MapItem.create(level, target.getX(), target.getZ(), (byte) (offer.kind() == Kind.NETHER ? 2 : 2 + offer.tier()), true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, target, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, Component.translatable("item.massrelics.rumor_map" + (offer.kind() == Kind.NORMAL ? "" : "." + offer.kind().name)));
        map.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(offer.text()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))));
        map.set(MassRelics.DIG_ID.get(), id);
        return map;
    }

    private static void say(Villager v, SoundEvent s) { v.level().playSound(null, v.getX(), v.getY(), v.getZ(), s, SoundSource.NEUTRAL, 0.8f, 0.8f); }

    private RumorShop() {}
}
