package com.massrelics.tongue;

import com.massrelics.MassRelics;
import com.massrelics.chest.LootChest;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The spots the rumors lead to. A spot is a normal suspicious sand or gravel block, put on the surface once its owner gets
 * close with the relic. When it has been brushed away, the relic decides what was in it.
 */
public final class Digs {
    /** chests: how many came up. boss: a mini boss came up instead, carrying the loot. */
    public record Found(boolean treasure, boolean undead, boolean boss, int chests) {}

    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 5 != 0 || !p.isAlive() || p.isSpectator()) return;
        RumorBook book = p.getData(MassRelics.RUMORS);
        if (!book.digs().isEmpty()) eye(p, book);
        if (p.tickCount % 10 != 0) return;
        for (RumorBook.Dig dig : book.digs()) {
            if (dig.level() != p.level().dimension()) continue;
            double dx = p.getX() - dig.pos().getX(), dz = p.getZ() - dig.pos().getZ(), far = dx * dx + dz * dz;
            if (far > 48 * 48 || !p.level().hasChunksAt(dig.pos().offset(-16, 0, -16), dig.pos().offset(16, 0, 16))) continue;
            if (!dig.placed()) {
                if (far < 40 * 40) place(p, dig);
            } else check(p, dig, far);
        }
    }

    /** Evolution 1, Twitching Eye: while you hold the relic, it points at the nearest spot. */
    private static void eye(ServerPlayer p, RumorBook book) {
        ItemStack relic = p.getMainHandItem().getItem() instanceof LooseTongueItem ? p.getMainHandItem() : p.getOffhandItem();
        if (!(relic.getItem() instanceof LooseTongueItem) || !LooseTongueItem.eye(RelicItem.data(relic))) return;
        RumorBook.Dig nearest = null;
        double best = Double.MAX_VALUE;
        for (RumorBook.Dig d : book.digs()) {
            double dx = d.pos().getX() + 0.5 - p.getX(), dz = d.pos().getZ() + 0.5 - p.getZ();
            if (d.level() == p.level().dimension() && dx * dx + dz * dz < best) {
                best = dx * dx + dz * dz;
                nearest = d;
            }
        }
        if (nearest == null) {
            p.sendOverlayMessage(Component.translatable("rumor.massrelics.eye.elsewhere").withStyle(ChatFormatting.GREEN));
            return;
        }
        double dx = nearest.pos().getX() + 0.5 - p.getX(), dz = nearest.pos().getZ() + 0.5 - p.getZ(), dy = nearest.pos().getY() - p.getY();
        int turn = Math.floorMod(Math.round((Math.toDegrees(Math.atan2(-dx, dz)) - p.getYRot()) / 45), 8);
        String height = !nearest.placed() && nearest.kind() != Kind.DARK || Math.abs(dy) < 5 ? "" : dy < 0 ? ".below" : ".above";
        p.sendOverlayMessage(Component.translatable("rumor.massrelics.eye" + height, "\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196".substring(turn, turn + 1), (int) Math.sqrt(best)).withStyle(ChatFormatting.GREEN));
    }

    private static void place(ServerPlayer p, RumorBook.Dig dig) {
        if (LooseTongueItem.find(p).isEmpty()) {
            p.sendOverlayMessage(Component.translatable("rumor.massrelics.need_relic"));
            return;
        }
        ServerLevel level = p.level();
        BlockPos spot = dig.kind().cave() ? cave(level, dig.pos(), dig.kind(), p.getBlockY()) : surface(level, dig.pos());
        if (spot == null) { // nothing but water and buildings here: money back
            save(p, dig, null);
            takeMap(p, dig);
            refund(p, dig);
            p.sendSystemMessage(Component.translatable("rumor.massrelics.refund").withStyle(ChatFormatting.GRAY));
            return;
        }
        boolean sand = level.getBlockState(spot).is(BlockTags.SAND);
        level.setBlock(spot, (sand ? Blocks.SUSPICIOUS_SAND : Blocks.SUSPICIOUS_GRAVEL).defaultBlockState(), 3);
        save(p, dig, dig.placedAt(spot));
        p.sendSystemMessage(Component.translatable("rumor.massrelics.close" + (dig.kind() == Kind.DARK ? ".dark" : "")).withStyle(ChatFormatting.GREEN));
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

    /** The nearest cave floor to the X. When it's solid rock all around, a small hollow is made for it. */
    private static BlockPos cave(ServerLevel level, BlockPos near, Kind kind, int height) {
        boolean nether = kind == Kind.NETHER;
        if (nether) {
            BlockPos open = openGround(level, near);
            if (open != null) return open;
        }
        int low = nether ? 32 : -58, high = nether ? 112 : -6;
        for (int r = 0; r <= 16; r++) {
            BlockPos best = null;
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    for (int y = low; y <= high; y++) {
                        BlockPos p = new BlockPos(near.getX() + x, y, near.getZ() + z);
                        if (!natural(level.getBlockState(p)) || !free(level, p.above()) || !free(level, p.above(2)) || !natural(level.getBlockState(p.below()))) continue;
                        if (!nether && !level.getBiome(p).is(kind.biome)) continue;
                        if (best == null || Math.abs(y - height) < Math.abs(best.getY() - height)) best = p;
                    }
                }
            if (best != null) return best;
        }
        for (int i = 0; i < 40; i++) {
            BlockPos p = new BlockPos(near.getX() + level.getRandom().nextInt(25) - 12, nether ? 60 + level.getRandom().nextInt(30) : -50 + level.getRandom().nextInt(12), near.getZ() + level.getRandom().nextInt(25) - 12);
            boolean ok = true;
            for (BlockPos b : BlockPos.betweenClosed(p.offset(-2, -1, -2), p.offset(2, 4, 2))) ok &= natural(level.getBlockState(b)) || level.getBlockState(b).isAir();
            if (!ok) continue;
            for (BlockPos b : BlockPos.betweenClosed(p.offset(-1, 1, -1), p.offset(1, 3, 1))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos b : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 0, 1)))
                if (level.getBlockState(b).isAir()) level.setBlock(b, (nether ? Blocks.BLACKSTONE : Blocks.DEEPSLATE).defaultBlockState(), 3);
            return p;
        }
        return null;
    }

    /**
     * The roomiest place around the X in the Nether, so the Ash Warden can't be fought from a tunnel. If even that is
     * cramped, the rock around it is cleared to make room.
     */
    private static BlockPos openGround(ServerLevel level, BlockPos near) {
        List<BlockPos> floors = new ArrayList<>();
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++)
                for (int y = 32; y <= 112; y++) {
                    BlockPos p = new BlockPos(near.getX() + x, y, near.getZ() + z);
                    if (free(level, p.above()) && natural(level.getBlockState(p)) && free(level, p.above(2)) && natural(level.getBlockState(p.below()))) floors.add(p);
                }
        BlockPos best = null;
        float most = 0;
        for (int i = 0; i < 250 && !floors.isEmpty() && most < 0.95f; i++) {
            BlockPos p = floors.remove(level.getRandom().nextInt(floors.size()));
            float score = room(level, p);
            if (score > most) {
                most = score;
                best = p;
            }
        }
        if (best == null) return null;
        if (most < 0.75f)
            for (BlockPos b : BlockPos.betweenClosed(best.offset(-5, 1, -5), best.offset(5, 5, 5))) {
                double dx = b.getX() - best.getX(), dz = b.getZ() - best.getZ();
                if (dx * dx + dz * dz > 27 || !natural(level.getBlockState(b))) continue;
                boolean dry = true; // never lets lava in
                for (Direction d : Direction.values()) dry &= level.getFluidState(b.relative(d)).isEmpty();
                if (dry) level.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            }
        return best;
    }

    /** From 0 to 1: how much of the space around here is free, and how much of the ground can be walked on. */
    public static float room(ServerLevel level, BlockPos p) {
        int cells = 0, air = 0, columns = 0, ground = 0;
        for (int x = -5; x <= 5; x++)
            for (int z = -5; z <= 5; z++) {
                if (x * x + z * z > 27) continue;
                columns++;
                for (int y = -1; y <= 1; y++)
                    if (level.getBlockState(p.offset(x, y, z)).isFaceSturdy(level, p.offset(x, y, z), Direction.UP) && free(level, p.offset(x, y + 1, z))) { ground++; break; }
                for (int y = 2; y <= 5; y++) {
                    cells++;
                    if (free(level, p.offset(x, y, z))) air++;
                }
            }
        return Math.min((float) air / cells, 0.3f + (float) ground / columns);
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getFluidState().isEmpty() && s.getCollisionShape(level, p).isEmpty();
    }

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TURNS_INTO_DIRT_PATH)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.NYLIUM) || s.is(BlockTags.MOSS_BLOCKS) || s.getBlock() == Blocks.SCULK
                || s.getBlock() == Blocks.SOUL_SAND || s.getBlock() == Blocks.SOUL_SOIL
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
        finish(p, dig);
    }

    /** The spot was brushed away: gives the player whatever the rumor was worth. */
    public static Found finish(ServerPlayer p, RumorBook.Dig dig) {
        ItemStack relic = LooseTongueItem.find(p);
        RelicData d = relic.isEmpty() ? RelicData.NEW : RelicItem.data(relic);
        Found found = payOut(p, d, dig.pos(), dig.kind(), dig.tier());
        String told = found.boss() ? "boss" : !found.treasure() ? "lie." + p.level().getRandom().nextInt(4) : found.chests() > 1 ? "true.more" : "true";
        p.sendSystemMessage(Component.translatable("rumor.massrelics." + told, found.chests())
                .withStyle(found.boss() ? ChatFormatting.RED : found.treasure() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        if (found.undead()) p.sendSystemMessage(Component.translatable("rumor.massrelics.undead").withStyle(ChatFormatting.RED));
        boolean worth = found.treasure() || found.boss();
        if (!worth && LooseTongueItem.refunds(d)) {
            refund(p, dig);
            p.sendSystemMessage(Component.translatable("rumor.massrelics.money_back", dig.paid()).withStyle(ChatFormatting.GREEN));
        }
        if (!relic.isEmpty()) RelicItem.gainXp(p, relic, LooseTongueItem.XP[dig.kind().ordinal()] / (worth ? 1 : 2));
        return found;
    }

    private static void refund(ServerPlayer p, RumorBook.Dig dig) {
        ItemStack money = new ItemStack(Items.EMERALD, dig.paid());
        if (!p.addItem(money)) p.spawnAtLocation(p.level(), money);
    }

    /** Rolls the relic's luck at a brushed spot and puts whatever was there into the world. */
    public static Found payOut(ServerPlayer p, RelicData d, BlockPos pos, Kind kind, int tier) {
        ServerLevel level = p.level();
        RandomSource rnd = level.getRandom();
        boolean lucky = rnd.nextFloat() * 100 < LooseTongueItem.luck(d), peaceful = level.getDifficulty() == Difficulty.PEACEFUL;
        if (kind.guarded() && !lucky && !peaceful && boss(p, pos, kind, tier, loot(level, rnd, d, kind, tier))) return new Found(false, false, true, 0);
        boolean treasure = lucky || kind.guarded(), undead = kind == Kind.NORMAL && !peaceful && LooseTongueItem.chests(d) && rnd.nextFloat() < LooseTongueItem.UNDEAD_CHANCE;
        int chests = 0;
        if (treasure) {
            if (LooseTongueItem.chests(d)) {
                chests = 1;
                if (LooseTongueItem.moreChests(d) && rnd.nextFloat() < LooseTongueItem.SECOND_CHEST) chests += rnd.nextFloat() < LooseTongueItem.THIRD_CHEST ? 2 : 1;
                chests(p, pos, kind, tier, d, chests);
            } else for (ItemStack s : loot(level, rnd, d, kind, tier)) {
                ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, s);
                item.setDefaultPickUpDelay();
                level.addFreshEntity(item);
            }
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 15, 0.4, 0.3, 0.4, 0);
        }
        if (undead) raise(level, pos, rnd);
        return new Found(treasure, undead, false, chests);
    }

    /** The first chest stands on the spot, the others on free places next to it, all facing the player. */
    private static void chests(ServerPlayer p, BlockPos pos, Kind kind, int tier, RelicData d, int count) {
        ServerLevel level = p.level();
        float yaw = p.getDirection().getOpposite().toYRot();
        List<BlockPos> places = new ArrayList<>(List.of(pos.above()));
        for (BlockPos b : List.of(pos.above().relative(p.getDirection().getClockWise()), pos.above().relative(p.getDirection().getCounterClockWise()), pos.above().relative(p.getDirection())))
            if (free(level, b)) places.add(b);
        for (int i = 0; i < count; i++)
            LootChest.spawn(level, Vec3.atBottomCenterOf(places.get(Math.min(i, places.size() - 1))), yaw, kind.look, loot(level, level.getRandom(), d, kind, tier));
        level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.8f, 0.8f);
    }

    /** Bigger, tougher and named. It holds the loot, and drops it when it dies. */
    private static boolean boss(ServerPlayer p, BlockPos pos, Kind kind, int tier, List<ItemStack> loot) {
        ServerLevel level = p.level();
        boolean nether = kind == Kind.NETHER;
        List<EntityType<? extends Mob>> kinds = nether ? List.of(EntityTypes.WITHER_SKELETON) : List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.HUSK, EntityTypes.STRAY);
        EntityType<? extends Mob> type = kinds.get(level.getRandom().nextInt(kinds.size()));
        Mob mob = type.spawn(level, pos.above(), EntitySpawnReason.EVENT);
        if (mob == null) return false;
        if (mob.isBaby()) mob.setBaby(false);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(nether ? 80 : 50 + 15 * tier);
        mob.setHealth(mob.getMaxHealth());
        mob.getAttribute(Attributes.SCALE).setBaseValue(1.35);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
        mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + 3);
        if (!nether) {
            mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            if (type == EntityTypes.ZOMBIE || type == EntityTypes.HUSK) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.setDropChance(slot, 0);
        mob.setCustomName(Component.translatable("entity.massrelics.boss." + kind.name).withStyle(ChatFormatting.RED));
        mob.setCustomNameVisible(true);
        mob.setPersistenceRequired();
        mob.setData(MassRelics.BOSS_LOOT, List.copyOf(loot));
        if (!p.isCreative()) mob.setTarget(p);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 40, 0.5, 1, 0.5, 0.03);
        level.playSound(null, pos, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, SoundSource.HOSTILE, 1, 0.8f);
        return true;
    }

    public static void bossDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || !mob.hasData(MassRelics.BOSS_LOOT)) return;
        for (ItemStack s : mob.getData(MassRelics.BOSS_LOOT)) e.getDrops().add(new ItemEntity(mob.level(), mob.getX(), mob.getY() + 0.5, mob.getZ(), s.copy()));
        mob.setData(MassRelics.BOSS_LOOT, List.of());
    }

    private static void raise(ServerLevel level, BlockPos pos, RandomSource rnd) {
        List<EntityType<? extends Mob>> kinds = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.HUSK, EntityTypes.STRAY);
        Mob mob = kinds.get(rnd.nextInt(kinds.size())).spawn(level, pos.above(), EntitySpawnReason.EVENT);
        if (mob == null) return;
        if (mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // so the sun doesn't get it first
        level.sendParticles(ParticleTypes.SOUL, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
        level.playSound(null, pos, SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 1, 0.7f);
    }

    /** Everything in one chest (or carried by one mini boss). */
    private static List<ItemStack> loot(ServerLevel level, RandomSource rnd, RelicData d, Kind kind, int tier) {
        List<ItemStack> loot = new ArrayList<>();
        for (int n = rnd.nextIntBetweenInclusive(LooseTongueItem.lootMin(d), LooseTongueItem.lootMax(d)); n > 0; n--)
            loot.add(Loot.roll(level, rnd, kind, tier, LooseTongueItem.richer(d)));
        return loot;
    }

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
