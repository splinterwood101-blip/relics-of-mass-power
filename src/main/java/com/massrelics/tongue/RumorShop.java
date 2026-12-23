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
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/** The villagers' secret shop: right-click one with the relic to hear rumors and buy the maps that go with them. */
public final class RumorShop {
    /** How many rumors are written in the language file (rumor.massrelics.0 and up). */
    private static final int RUMORS = 16;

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
        RumorBook book = today(p, d);
        say(v, SoundEvents.VILLAGER_AMBIENT);
        Packets.openRumors(p, v.getId(), book.offers(), LooseTongueItem.deals(d) - book.bought());
    }

    /** New rumors every day. There's always one more than you can buy, so you have to choose. */
    private static RumorBook today(ServerPlayer p, RelicData d) {
        long day = Math.floorDiv(p.level().getDefaultClockTime(), 24000L);
        RumorBook book = p.getData(MassRelics.RUMORS);
        if (book.day() != day) book = book.newDay(day);
        List<RumorBook.Offer> offers = new ArrayList<>(book.offers());
        RandomSource rnd = p.getRandom();
        while (offers.size() < LooseTongueItem.deals(d) + 1) {
            int rumor = rnd.nextInt(RUMORS);
            if (offers.stream().anyMatch(o -> o.rumor() == rumor)) continue;
            int best = LooseTongueItem.tier(d), tier = rnd.nextFloat() < 0.6f ? best : rnd.nextInt(best + 1);
            offers.add(new RumorBook.Offer(tier, rnd.nextInt(8), rumor, false));
        }
        book = book.withOffers(offers);
        p.setData(MassRelics.RUMORS, book);
        return book;
    }

    /** Checks everything again on the server. */
    public static void buy(ServerPlayer p, int villager, int index) {
        ItemStack relic = LooseTongueItem.find(p);
        if (relic.isEmpty() || !p.isAlive() || !(p.level().getEntity(villager) instanceof Villager v) || !v.isAlive() || v.distanceToSqr(p) > 64
                || !p.level().dimensionType().hasSkyLight()) return;
        RelicData d = RelicItem.data(relic);
        RumorBook book = today(p, d);
        if (index < 0 || index >= book.offers().size() || book.offers().get(index).sold() || book.bought() >= LooseTongueItem.deals(d)) return;
        RumorBook.Offer offer = book.offers().get(index);
        if (!p.hasInfiniteMaterials() && !Hector.pay(p.getInventory(), Items.EMERALD, LooseTongueItem.PRICE[offer.tier()])) {
            say(v, SoundEvents.VILLAGER_NO);
            return;
        }
        ServerLevel level = p.level();
        BlockPos target = target(level, p.blockPosition(), offer);
        long id = p.getRandom().nextLong();
        p.setData(MassRelics.RUMORS, book.sold(index, new RumorBook.Dig(id, level.dimension(), target, false, offer.tier())));
        ItemStack map = map(level, target, offer, id);
        if (!p.addItem(map)) p.spawnAtLocation(level, map);
        say(v, SoundEvents.VILLAGER_YES);
        open(p, v); // refreshes the open shop
    }

    /** A place in the rumor's direction, on dry land if there is any. */
    private static BlockPos target(ServerLevel level, BlockPos from, RumorBook.Offer offer) {
        RandomSource rnd = level.getRandom();
        BlockPos pos = from;
        for (int i = 0; i < 48; i++) {
            double spread = i < 24 ? 22 : 180; // only looks the other way when that whole direction is sea
            double angle = Math.toRadians(offer.direction() * 45 + (rnd.nextDouble() * 2 - 1) * spread);
            int near = LooseTongueItem.NEAR[offer.tier()], far = LooseTongueItem.FAR[offer.tier()];
            double dist = near + rnd.nextDouble() * (far - near);
            pos = new BlockPos(from.getX() + (int) (Math.sin(angle) * dist), level.getSeaLevel(), from.getZ() - (int) (Math.cos(angle) * dist));
            var biome = level.getUncachedNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2); // doesn't have to make the land yet
            if (level.getWorldBorder().isWithinBounds(pos) && !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER)) break;
        }
        return pos;
    }

    private static ItemStack map(ServerLevel level, BlockPos target, RumorBook.Offer offer, long id) {
        ItemStack map = MapItem.create(level, target.getX(), target.getZ(), (byte) (2 + offer.tier()), true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, target, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, Component.translatable("item.massrelics.rumor_map"));
        map.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("rumor.massrelics." + offer.rumor()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))));
        map.set(MassRelics.DIG_ID.get(), id);
        return map;
    }

    private static void say(Villager v, SoundEvent s) { v.level().playSound(null, v.getX(), v.getY(), v.getZ(), s, SoundSource.NEUTRAL, 0.8f, 0.8f); }

    private RumorShop() {}
}
