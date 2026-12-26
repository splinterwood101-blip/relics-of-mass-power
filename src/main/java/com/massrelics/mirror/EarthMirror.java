package com.massrelics.mirror;

import com.massrelics.MassRelics;
import com.massrelics.net.Packets;
import com.massrelics.relic.RelicItem;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/** Turning the mirror on and off, its menu, and copying what the player places and breaks. */
public final class EarthMirror {
    private record Placed(List<BlockPos> at, List<BlockState> before, Block block) {}
    private record Broken(BlockPos at, BlockState was, ItemStack tool) {}

    /** What happened since the last tick. The copying waits until the player's own block is really there, or really gone. */
    private static final class Todo {
        final List<Placed> placed = new ArrayList<>();
        final List<Broken> broken = new ArrayList<>();
        final LongLinkedOpenHashSet counted = new LongLinkedOpenHashSet(); // no XP for the same spot again and again
        MirrorFrame frame;
    }
    private static final Map<ServerPlayer, Todo> TODO = new WeakHashMap<>();
    private static Todo todo(ServerPlayer p) { return TODO.computeIfAbsent(p, k -> new Todo()); }

    public static MirrorState state(ServerPlayer p) { return p.getData(MassRelics.MIRROR); }
    static void set(ServerPlayer p, MirrorState s) { p.setData(MassRelics.MIRROR, s); }
    static String dim(ServerPlayer p) { return p.level().dimension().identifier().toString(); }
    static int evolution(ServerPlayer p) {
        ItemStack s = EarthMirrorItem.find(p);
        return s.isEmpty() ? -1 : RelicItem.data(s).evolution();
    }
    static void tell(ServerPlayer p, ChatFormatting colour, String key, Object... args) {
        p.sendOverlayMessage(Component.translatable("relic.massrelics.earth_mirror." + key, args).withStyle(colour));
    }
    static void sound(ServerPlayer p, SoundEvent s, float pitch) { p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 0.8f, pitch); }

    // ---------- using it ----------
    static void use(ServerPlayer p, ItemStack stack) {
        int e = RelicItem.data(stack).evolution();
        MirrorState s = state(p);
        if (p.isShiftKeyDown()) {
            if (s.picking() != MirrorState.NOTHING) set(p, s.pick(MirrorState.NOTHING, 0, BlockPos.ZERO));
            open(p);
        } else if (s.picking() != MirrorState.NOTHING) {
            HitResult hit = p.pick(32, 1, false);
            if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) pick(p, s, b, e);
            else tell(p, ChatFormatting.GRAY, "aim");
        } else toggle(p, e);
    }

    public static void toggle(ServerPlayer p, int e) {
        MirrorState s = state(p);
        boolean here = s.dim().equals(dim(p)) && s.covers(p.blockPosition());
        if (s.on() && here) {
            set(p, s.at(false, s.dim(), s.cx(), s.cz(), s.mode()));
            tell(p, ChatFormatting.GRAY, "off");
            sound(p, SoundEvents.BEACON_DEACTIVATE, 1.6f);
            return;
        }
        // before evolution 1 it always mirrors left to right, as you're looking now
        int mode = e >= EarthMirrorItem.TURN ? s.mode() : p.getDirection().getAxis() == Direction.Axis.Z ? MirrorState.EAST_WEST : MirrorState.NORTH_SOUTH;
        set(p, s.at(true, dim(p), p.getBlockX() >> 4, p.getBlockZ() >> 4, mode));
        tell(p, ChatFormatting.GREEN, "on");
        sound(p, SoundEvents.BEACON_ACTIVATE, 1.6f);
    }

    private static void pick(ServerPlayer p, MirrorState s, BlockHitResult hit, int e) {
        BlockPos at = hit.getBlockPos();
        sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
        if (s.picking() == MirrorState.FIRST) {
            set(p, s.area(Optional.of(at), Optional.empty()).pick(MirrorState.SECOND, 0, BlockPos.ZERO));
            tell(p, ChatFormatting.GREEN, "second");
        } else if (s.picking() == MirrorState.SECOND && s.a().isPresent()) {
            BlockPos a = s.a().get();
            int far = EarthMirrorItem.reach(e) - 1;
            BlockPos b = new BlockPos(near(a.getX(), at.getX(), far), near(a.getY(), at.getY(), far), near(a.getZ(), at.getZ(), far));
            set(p, s.area(Optional.of(a), Optional.of(b)).pick(MirrorState.NOTHING, 0, BlockPos.ZERO));
            open(p);
        } else {
            List<Blueprint> known = p.getData(MassRelics.BLUEPRINTS);
            set(p, s.pick(MirrorState.NOTHING, 0, BlockPos.ZERO));
            if (s.slot() >= known.size()) return;
            Blueprint b = known.get(s.slot());
            int turns = b.turns(p.getDirection());
            BlockPos corner = MirrorState.corner(at.relative(hit.getDirection()), b.size(), turns);
            Workshop.start(p, new Job(Job.BUILD, dim(p), corner, corner, "", s.slot(), turns, 0, 0, ""));
        }
    }
    private static int near(int a, int b, int far) { return Math.clamp(b, a - far, a + far); }

    static void open(ServerPlayer p) { Packets.openMirror(p, p.getData(MassRelics.BLUEPRINTS).stream().map(Blueprint::label).toList()); }

    // ---------- the menu ----------
    public static final int TOGGLE = 0, MODE = 1, BIG = 2, BREAKS = 3, AREA = 4, NO_AREA = 5, WORK = 6, SAVE = 7, BUILD = 8, FORGET = 9, STOP = 10;

    public static void action(ServerPlayer p, int what, int arg, String item) {
        int e = evolution(p);
        if (e < 0) return;
        MirrorState s = state(p);
        switch (what) {
            case TOGGLE -> toggle(p, e);
            case MODE -> { if (e >= (arg == MirrorState.CORNERS ? EarthMirrorItem.CORNERS : EarthMirrorItem.TURN) && arg >= 0 && arg <= 2) set(p, s.set(arg, s.big(), s.breaks())); }
            case BIG -> { if (e >= EarthMirrorItem.BIG) set(p, s.set(s.mode(), !s.big(), s.breaks())); }
            case BREAKS -> { if (e >= EarthMirrorItem.BREAK) set(p, s.set(s.mode(), s.big(), !s.breaks())); }
            case AREA -> {
                if (e < EarthMirrorItem.REFLECTION) return;
                set(p, s.area(Optional.empty(), Optional.empty()).pick(MirrorState.FIRST, 0, BlockPos.ZERO));
                tell(p, ChatFormatting.GREEN, "first");
            }
            case NO_AREA -> set(p, s.area(Optional.empty(), Optional.empty()));
            case WORK -> {
                if (e < EarthMirrorItem.REFLECTION || arg < Job.FLATTEN || arg > Job.FILL || s.a().isEmpty() || s.b().isEmpty()) return;
                Workshop.start(p, new Job(arg, dim(p), s.a().get(), s.b().get(), item, 0, 0, 0, 0, ""));
            }
            case SAVE -> {
                if (EarthMirrorItem.memories(e) == 0 || s.a().isEmpty() || s.b().isEmpty()) return;
                List<Blueprint> known = new ArrayList<>(p.getData(MassRelics.BLUEPRINTS));
                Blueprint b = Blueprint.of(p.level(), BlockPos.min(s.a().get(), s.b().get()), BlockPos.max(s.a().get(), s.b().get()), p.getDirection());
                if (b.blocks().isEmpty()) return;
                if (known.size() >= EarthMirrorItem.memories(e)) known.removeFirst(); // it forgets the oldest
                known.add(b);
                p.setData(MassRelics.BLUEPRINTS, List.copyOf(known));
                set(p, s.area(Optional.empty(), Optional.empty()));
                sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1);
                open(p);
            }
            case BUILD -> {
                List<Blueprint> known = p.getData(MassRelics.BLUEPRINTS);
                if (EarthMirrorItem.memories(e) == 0 || arg < 0 || arg >= known.size()) return;
                Blueprint b = known.get(arg);
                set(p, s.pick(MirrorState.SPOT, arg, b.turns(p.getDirection()) % 2 == 0 ? b.size() : new BlockPos(b.size().getZ(), b.size().getY(), b.size().getX())));
                tell(p, ChatFormatting.GREEN, "spot");
            }
            case FORGET -> {
                List<Blueprint> known = new ArrayList<>(p.getData(MassRelics.BLUEPRINTS));
                if (arg < 0 || arg >= known.size()) return;
                known.remove(arg);
                p.setData(MassRelics.BLUEPRINTS, List.copyOf(known));
                if (p.getData(MassRelics.JOB).type() == Job.BUILD) Workshop.stop(p);
                open(p);
            }
            case STOP -> Workshop.stop(p);
            default -> {}
        }
    }

    // ---------- copying ----------
    public static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !active(p, e.getPos())) return;
        List<BlockPos> at = new ArrayList<>();
        List<BlockState> before = new ArrayList<>();
        for (BlockSnapshot s : e instanceof BlockEvent.EntityMultiPlaceEvent m ? m.getReplacedBlockSnapshots() : List.of(e.getBlockSnapshot())) {
            at.add(s.getPos().immutable());
            before.add(s.getState());
        }
        todo(p).placed.add(new Placed(at, before, p.level().getBlockState(e.getPos()).getBlock()));
    }

    public static void broken(BreakBlockEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !active(p, e.getPos()) || !state(p).breaks() || evolution(p) < EarthMirrorItem.BREAK) return;
        todo(p).broken.add(new Broken(e.getPos().immutable(), e.getState(), p.getMainHandItem().copy()));
    }

    private static boolean active(ServerPlayer p, BlockPos at) {
        MirrorState s = state(p);
        return s.on() && s.dim().equals(dim(p)) && s.covers(at) && evolution(p) >= 0;
    }

    private static void copy(ServerPlayer p, MirrorState m, Placed placed, int e) {
        ServerLevel level = p.level();
        Item item = placed.block.asItem();
        for (MirrorState.Flip flip : m.flips()) {
            List<BlockPos> to = new ArrayList<>();
            List<BlockState> as = new ArrayList<>();
            boolean ok = true;
            for (int i = 0; i < placed.at.size() && ok; i++) {
                BlockState now = level.getBlockState(placed.at.get(i));
                BlockPos t = flip.pos(m, placed.at.get(i));
                BlockState there = level.getBlockState(t), like = flip.state(now);
                if (like.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
                    like = like.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, there.getFluidState().is(net.minecraft.world.level.material.Fluids.WATER));
                // free, or the same thing that was here before, such as the first half of a double slab
                boolean free = there.canBeReplaced() || there.is(now.getBlock()) && there == flip.state(placed.before.get(i));
                ok = now.is(placed.block) && free && level.isInWorldBounds(t) && level.hasChunkAt(t) && level.mayInteract(p, t) && (i > 0 || like.canSurvive(level, t))
                        && level.isUnobstructed(like, t, CollisionContext.empty());
                to.add(t);
                as.add(like);
            }
            if (!ok) continue;
            if (!Materials.take(p, item, 1, e >= EarthMirrorItem.CHESTS, to.getFirst())) {
                tell(p, ChatFormatting.GOLD, "empty", item.getDefaultInstance().getHoverName());
                return;
            }
            for (int i = 0; i < to.size(); i++) put(level, to.get(i), as.get(i));
            glint(level, to.getFirst());
            if (counts(p, to.getFirst())) RelicItem.gainXp(p, EarthMirrorItem.find(p), 1);
        }
    }

    /** Puts a block down as if a player had: it joins up with its neighbours and makes its sound. */
    static void put(ServerLevel level, BlockPos at, BlockState s) {
        level.setBlock(at, Materials.twoHalves(s) ? s : Block.updateFromNeighbourShapes(s, level, at), Block.UPDATE_ALL);
        level.playSound(null, at, s.getSoundType(level, at, null).getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.9f);
    }

    static void glint(ServerLevel level, BlockPos at) { level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0); }

    static boolean counts(ServerPlayer p, BlockPos at) {
        LongLinkedOpenHashSet seen = todo(p).counted;
        if (!seen.add(at.asLong())) return false;
        if (seen.size() > 4000) seen.removeFirstLong();
        return true;
    }

    private static void copy(ServerPlayer p, MirrorState m, Broken broken) {
        ServerLevel level = p.level();
        if (level.getBlockState(broken.at).is(broken.was.getBlock())) return; // it wasn't broken after all
        for (MirrorState.Flip flip : m.flips()) {
            BlockPos t = flip.pos(m, broken.at);
            if (!level.hasChunkAt(t) || !level.mayInteract(p, t)) continue;
            BlockState there = level.getBlockState(t);
            if (!there.is(broken.was.getBlock()) || there.getDestroySpeed(level, t) < 0) continue;
            BlockEntity inside = level.getBlockEntity(t);
            List<ItemStack> drops = p.hasInfiniteMaterials() || there.requiresCorrectToolForDrops() && !broken.tool.isCorrectToolForDrops(there) ? List.of()
                    : Block.getDrops(there, level, t, inside, p, broken.tool);
            level.destroyBlock(t, false, p, 512);
            for (ItemStack d : drops) Block.popResource(level, broken.at, d);
            if (!p.hasInfiniteMaterials() && there.getDestroySpeed(level, t) > 0 && p.getMainHandItem().isDamageableItem()) p.getMainHandItem().hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
        }
    }

    // ---------- every tick ----------
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        MirrorState s = state(p);
        int e = -1;
        Todo t = TODO.get(p);
        if (t != null && !(t.placed.isEmpty() && t.broken.isEmpty())) {
            e = evolution(p);
            for (Placed x : List.copyOf(t.placed)) copy(p, s, x, e);
            for (Broken x : List.copyOf(t.broken)) copy(p, s, x);
            t.placed.clear();
            t.broken.clear();
        }
        Workshop.tick(p);
        if (p.tickCount % 5 != 0) return;
        // the glowing frame: around while the mirror is on, or while an area is being chosen
        boolean holding = p.getMainHandItem().getItem() instanceof EarthMirrorItem || p.getOffhandItem().getItem() instanceof EarthMirrorItem;
        boolean near = s.on() && s.dim().equals(dim(p)) && Math.abs(p.getBlockX() - s.minX() - s.width() / 2) < 96 && Math.abs(p.getBlockZ() - s.minZ() - s.width() / 2) < 96;
        boolean show = evolution(p) >= 0 && (near || holding && (s.a().isPresent() || s.picking() != MirrorState.NOTHING));
        if (!show) {
            if (t != null && t.frame != null) {
                t.frame.discard();
                t.frame = null;
            }
            return;
        }
        t = todo(p);
        if (t.frame == null || t.frame.isRemoved() || t.frame.level() != p.level()) t.frame = MirrorFrame.spawn(p);
        t.frame.follow(p, s, near);
    }

    /** Peaceful: no monsters appear by themselves where the mirror shines. */
    public static void spawns(MobSpawnEvent.PositionCheck e) {
        if (e.getEntity() instanceof Enemy && e.getSpawnType() == EntitySpawnReason.NATURAL && MirrorFrame.shines(e.getEntity().level(), e.getEntity().blockPosition()))
            e.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }

    private EarthMirror() {}
}
