package com.massrelics.tongue;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The spots the rumors lead to. A spot is a normal suspicious sand or gravel block, put on the surface once its owner gets
 * close with the relic. When it has been brushed away, the relic decides what was in it.
 */
public final class Digs {
    public record Found(boolean treasure, boolean undead) {}

    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 10 != 0 || !p.isAlive() || p.isSpectator()) return;
        RumorBook book = p.getData(MassRelics.RUMORS);
        for (RumorBook.Dig dig : book.digs()) {
            if (dig.level() != p.level().dimension()) continue;
            double dx = p.getX() - dig.pos().getX(), dz = p.getZ() - dig.pos().getZ(), far = dx * dx + dz * dz;
            if (far > 48 * 48 || !p.level().hasChunksAt(dig.pos().offset(-16, 0, -16), dig.pos().offset(16, 0, 16))) continue;
            if (!dig.placed()) {
                if (far < 40 * 40) place(p, dig);
            } else check(p, dig, far);
        }
    }

    private static void place(ServerPlayer p, RumorBook.Dig dig) {
        if (LooseTongueItem.find(p).isEmpty()) {
            p.sendOverlayMessage(Component.translatable("rumor.massrelics.need_relic"));
            return;
        }
        ServerLevel level = p.level();
        BlockPos spot = surface(level, dig.pos());
        if (spot == null) { // nothing but water and buildings here: money back
            save(p, dig, null);
            takeMap(p, dig);
            ItemStack money = new ItemStack(Items.EMERALD, LooseTongueItem.PRICE[dig.tier()]);
            if (!p.addItem(money)) p.spawnAtLocation(level, money);
            p.sendSystemMessage(Component.translatable("rumor.massrelics.refund").withStyle(ChatFormatting.GRAY));
            return;
        }
        boolean sand = level.getBlockState(spot).is(BlockTags.SAND);
        level.setBlock(spot, (sand ? Blocks.SUSPICIOUS_SAND : Blocks.SUSPICIOUS_GRAVEL).defaultBlockState(), 3);
        save(p, dig, new RumorBook.Dig(dig.id(), dig.level(), spot, true, dig.tier()));
        p.sendOverlayMessage(Component.translatable("rumor.massrelics.close").withStyle(ChatFormatting.GREEN));
    }

    /** The nearest natural ground to the X; never swaps out something a player built with. */
    private static BlockPos surface(ServerLevel level, BlockPos near) {
        for (Heightmap.Types type : new Heightmap.Types[]{Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR})
            for (int r = 0; r <= 15; r++)
                for (int x = -r; x <= r; x++)
                    for (int z = -r; z <= r; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                        BlockPos top = level.getHeightmapPos(type, near.offset(x, 0, z)).below();
                        if (natural(level.getBlockState(top)) && level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)
                                && level.getBlockState(top.above()).getCollisionShape(level, top.above()).isEmpty()) return top;
                    }
        return null;
    }

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TURNS_INTO_DIRT_PATH)
                || s.getBlock() == Blocks.GRASS_BLOCK || s.getBlock() == Blocks.GRAVEL || s.getBlock() == Blocks.SNOW_BLOCK || s.getBlock() == Blocks.MUD;
    }

    private static void check(ServerPlayer p, RumorBook.Dig dig, double far) {
        ServerLevel level = p.level();
        BlockState now = level.getBlockState(dig.pos());
        if (now.getBlock() instanceof BrushableBlock) {
            if (far < 32 * 32 && p.tickCount % 20 == 0) // a green shimmer only its owner sees
                level.sendParticles(p, ParticleTypes.HAPPY_VILLAGER, true, false, dig.pos().getX() + 0.5, dig.pos().getY() + 1.8, dig.pos().getZ() + 0.5, 6, 0.2, 0.7, 0.2, 0);
            return;
        }
        save(p, dig, null);
        takeMap(p, dig);
        if (now.getBlock() != Blocks.SAND && now.getBlock() != Blocks.GRAVEL) { // dug up with a shovel, or it fell
            p.sendSystemMessage(Component.translatable("rumor.massrelics.ruined").withStyle(ChatFormatting.RED));
            return;
        }
        ItemStack relic = LooseTongueItem.find(p);
        Found found = payOut(p, relic.isEmpty() ? RelicData.NEW : RelicItem.data(relic), dig.pos(), dig.tier());
        String told = found.treasure() ? "true" : "lie." + level.getRandom().nextInt(4);
        p.sendSystemMessage(Component.translatable("rumor.massrelics." + told).withStyle(found.treasure() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        if (found.undead()) p.sendSystemMessage(Component.translatable("rumor.massrelics.undead").withStyle(ChatFormatting.RED));
        if (!relic.isEmpty()) RelicItem.gainXp(p, relic, found.treasure() ? LooseTongueItem.XP_TRUE : LooseTongueItem.XP_LIE);
    }

    /** Rolls the relic's luck at a brushed spot and puts whatever was there into the world. */
    public static Found payOut(ServerPlayer p, RelicData d, BlockPos pos, int tier) {
        ServerLevel level = p.level();
        RandomSource rnd = level.getRandom();
        boolean treasure = rnd.nextFloat() * 100 < LooseTongueItem.luck(d);
        boolean undead = LooseTongueItem.chests(d) && rnd.nextFloat() < LooseTongueItem.UNDEAD_CHANCE;
        if (treasure) {
            List<ItemStack> loot = new ArrayList<>();
            for (int n = rnd.nextIntBetweenInclusive(LooseTongueItem.lootMin(d), LooseTongueItem.lootMax(d)); n > 0; n--) loot.add(loot(level, rnd, tier));
            if (LooseTongueItem.chests(d)) {
                level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, p.getDirection().getOpposite()), 3);
                if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest)
                    for (ItemStack s : loot) {
                        int slot = rnd.nextInt(27);
                        while (!chest.getItem(slot).isEmpty()) slot = (slot + 1) % 27;
                        chest.setItem(slot, s);
                    }
                level.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.7f, 0.8f);
            } else for (ItemStack s : loot) {
                ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, s);
                item.setDefaultPickUpDelay();
                level.addFreshEntity(item);
            }
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 15, 0.4, 0.3, 0.4, 0);
        }
        if (undead) raise(level, pos, rnd);
        return new Found(treasure, undead);
    }

    private static void raise(ServerLevel level, BlockPos pos, RandomSource rnd) {
        List<EntityType<? extends Mob>> kinds = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.HUSK, EntityTypes.STRAY);
        Mob mob = kinds.get(rnd.nextInt(kinds.size())).spawn(level, pos.above(), EntitySpawnReason.EVENT);
        if (mob == null) return;
        if (mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // so the sun doesn't get it first
        level.sendParticles(ParticleTypes.SOUL, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
        level.playSound(null, pos, SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1, 0.7f);
    }

    /** One find. Longer trips (tier 1 and 2) bring more of it, and better things more often. */
    private static ItemStack loot(ServerLevel level, RandomSource rnd, int tier) {
        int roll = rnd.nextInt(100) + tier * 15;
        if (roll < 36) return some(Items.EMERALD, rnd, 4 + 3 * tier, 9 + 6 * tier);
        if (roll < 64) return some(Items.GOLD_INGOT, rnd, 3 + 3 * tier, 8 + 5 * tier);
        if (roll < 78) return some(Items.GOLDEN_APPLE, rnd, 1, 1 + tier);
        if (roll < 90) return some(Items.DIAMOND, rnd, 1 + tier / 2, 2 + tier);
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.ON_RANDOM_LOOT);
        return EnchantmentHelper.enchantItem(rnd, new ItemStack(Items.BOOK), 12 + 9 * tier, level.registryAccess(), enchantments);
    }

    private static ItemStack some(Item item, RandomSource rnd, int min, int max) { return new ItemStack(item, rnd.nextIntBetweenInclusive(min, max)); }

    private static void save(ServerPlayer p, RumorBook.Dig old, RumorBook.Dig now) {
        p.setData(MassRelics.RUMORS, p.getData(MassRelics.RUMORS).change(old, now));
    }

    private static void takeMap(ServerPlayer p, RumorBook.Dig dig) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            Long id = p.getInventory().getItem(i).get(MassRelics.DIG_ID.get());
            if (id != null && id == dig.id()) p.getInventory().setItem(i, ItemStack.EMPTY);
        }
    }

    private Digs() {}
}
