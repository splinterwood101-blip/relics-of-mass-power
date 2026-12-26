package com.massrelics.mirror;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The reflection's work: flatten, clear, fill, or build something from memory, block by block and paid for from your inventory. */
public final class Workshop {
    /** How far up Flatten digs, and how deep a hole it fills. */
    private static final int UP = 24, DOWN = 8;

    /** Dig when there's no state, otherwise put that there. */
    private record Task(BlockPos at, BlockState put) {}

    private static final class Site {
        final ArrayDeque<Task> tasks = new ArrayDeque<>();
        final List<Reflection> workers = new ArrayList<>();
        double ready;
        int done, stuck, rounds, digs;
        String needs = "";
        boolean listed;
    }
    private static final Map<ServerPlayer, Site> SITES = new WeakHashMap<>();

    static void start(ServerPlayer p, Job job) {
        stop(p);
        p.setData(MassRelics.JOB, job);
        p.sendSystemMessage(Component.translatable("relic.massrelics.earth_mirror.job." + job.type()).withStyle(ChatFormatting.GREEN));
    }

    static void stop(ServerPlayer p) {
        Site s = SITES.remove(p);
        if (s != null) for (Reflection r : s.workers) if (!r.isRemoved()) {
            r.shimmer(p.level());
            r.discard();
        }
        if (p.getData(MassRelics.JOB).active()) p.setData(MassRelics.JOB, Job.NO_JOB);
    }

    static void tick(ServerPlayer p) {
        Job job = p.getData(MassRelics.JOB);
        if (!job.active()) return;
        int e = EarthMirror.evolution(p);
        if (!p.isAlive() || e < EarthMirrorItem.REFLECTION || !job.dim().equals(EarthMirror.dim(p))) return; // it waits for you
        ServerLevel level = p.level();
        if (!level.hasChunkAt(job.a()) || !level.hasChunkAt(job.b())) return;
        Site s = SITES.computeIfAbsent(p, k -> new Site());
        if (!s.listed) {
            s.listed = true;
            s.done = job.done();
            s.tasks.addAll(list(p, level, job));
        }
        s.workers.removeIf(r -> r.isRemoved() || r.level() != level);
        while (s.workers.size() < EarthMirrorItem.reflections(e)) s.workers.add(Reflection.spawn(p, s.workers.size()));

        if (s.tasks.isEmpty()) {
            // look again: something may have fallen down, or been in the way
            List<Task> more = ++s.rounds > 3 ? List.of() : list(p, level, job);
            if (more.isEmpty()) {
                int done = s.done;
                stop(p);
                p.sendSystemMessage(Component.translatable("relic.massrelics.earth_mirror.finished", done).withStyle(ChatFormatting.GREEN));
                EarthMirror.sound(p, SoundEvents.PLAYER_LEVELUP, 1.4f);
                return;
            }
            s.tasks.addAll(more);
            s.stuck = 0;
        }
        // one after another, each at its own block
        s.ready = Math.min(s.workers.size(), s.ready + EarthMirrorItem.speed(e) * s.workers.size() / 20.0);
        int turn = 0;
        for (Task t : s.tasks) {
            if (turn >= s.workers.size()) break;
            s.workers.get(turn++).at(t.at);
        }
        for (Reflection r : s.workers) r.rest();
        if (s.stuck > s.tasks.size() + 4 && p.tickCount % 20 != 0) return; // nothing can go on: try again once a second
        for (int i = 0; i < s.workers.size() && s.ready >= 1 && !s.tasks.isEmpty(); i++) {
            Reflection r = s.workers.get(i);
            Task t = s.tasks.peek();
            if (!r.at(t.at)) break;
            s.tasks.poll();
            int did = work(p, level, job, t, e, s);
            if (did == LATER) {
                s.tasks.add(t);
                // the rest is only blocked by something that isn't missing items: give up on it
                if (++s.stuck > s.tasks.size() * 2 + 8 && s.needs.isEmpty()) s.tasks.clear();
                continue;
            }
            if (did == SKIP) continue;
            s.ready--;
            s.stuck = 0;
            s.needs = "";
            s.done++;
            r.swing();
            boolean dug = t.put == null;
            if ((!dug || ++s.digs % 4 == 0) && EarthMirror.counts(p, t.at)) RelicItem.gainXp(p, EarthMirrorItem.find(p), 1);
        }
        if (p.tickCount % 10 == 0) p.setData(MassRelics.JOB, job.progress(s.done, s.done + s.tasks.size(), s.stuck > s.tasks.size() ? s.needs : ""));
    }

    private static final int DONE = 0, SKIP = 1, LATER = 2;

    private static int work(ServerPlayer p, ServerLevel level, Job job, Task t, int e, Site s) {
        if (!level.hasChunkAt(t.at) || !level.mayInteract(p, t.at)) return SKIP;
        BlockState now = level.getBlockState(t.at);
        if (t.put == null) {
            if (!digs(level, t.at, now)) return SKIP;
            List<ItemStack> drops = p.hasInfiniteMaterials() ? List.of() : Block.getDrops(now, level, t.at, null, p, new ItemStack(Items.DIAMOND_PICKAXE));
            for (ItemStack d : drops) if (!Materials.fits(p, d)) {
                s.needs = "full";
                return LATER;
            }
            level.destroyBlock(t.at, false);
            for (ItemStack d : drops) if (!p.getInventory().add(d)) Block.popResource(level, p.blockPosition(), d);
            return DONE;
        }
        if (!now.canBeReplaced()) return SKIP;
        BlockState put = t.put;
        boolean chests = e >= EarthMirrorItem.CHESTS;
        if (Materials.secondHalf(put)) { // comes for free with its first half, which is lower or before it
            BlockPos first = put.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF) ? t.at.below()
                    : t.at.relative(put.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getOpposite());
            if (!level.getBlockState(first).is(put.getBlock())) return LATER;
        } else {
            if (!put.canSurvive(level, t.at) || !level.isUnobstructed(put, t.at, CollisionContext.empty())) return LATER;
            Item paid = null;
            for (Item i : job.type() == Job.FLATTEN ? fillers(put) : put.is(Blocks.GRASS_BLOCK) ? List.of(Items.GRASS_BLOCK, Items.DIRT) : List.of(put.getBlock().asItem()))
                if (Materials.take(p, i, Materials.cost(put), chests, t.at)) {
                    paid = i;
                    break;
                }
            if (paid == null) {
                s.needs = BuiltInRegistries.ITEM.getKey(put.getBlock().asItem()).toString();
                return LATER;
            }
            if (paid != put.getBlock().asItem() && paid instanceof BlockItem b) put = b.getBlock().defaultBlockState();
        }
        EarthMirror.put(level, t.at, put);
        EarthMirror.glint(level, t.at);
        return DONE;
    }

    private static List<Item> fillers(BlockState like) {
        return List.of(like.getBlock().asItem(), Items.DIRT, Items.COBBLESTONE, Items.STONE, Items.COBBLED_DEEPSLATE, Items.SAND, Items.NETHERRACK, Items.END_STONE);
    }

    /** Never chests or anything else with something inside, and nothing that can't be broken. */
    private static boolean digs(ServerLevel level, BlockPos at, BlockState s) { return !s.isAir() && !s.liquid() && !s.hasBlockEntity() && s.getDestroySpeed(level, at) >= 0; }

    /** Everything that's still to be done, in a good order. */
    private static List<Task> list(ServerPlayer p, ServerLevel level, Job job) {
        List<Task> out = new ArrayList<>();
        BlockPos min = BlockPos.min(job.a(), job.b()), max = BlockPos.max(job.a(), job.b());
        switch (job.type()) {
            case Job.CLEAR -> {
                for (int y = max.getY(); y >= min.getY(); y--) for (BlockPos b : layer(min, max, y)) if (digs(level, b, level.getBlockState(b))) out.add(new Task(b, null));
            }
            case Job.FILL -> {
                Identifier id = Identifier.tryParse(job.item());
                if (id == null || !(BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR) instanceof BlockItem item)) return out;
                BlockState put = Materials.clean(item.getBlock().defaultBlockState());
                if (Materials.twoHalves(put) || !Materials.buildable(put)) return out;
                for (int y = min.getY(); y <= max.getY(); y++) for (BlockPos b : layer(min, max, y)) if (level.getBlockState(b).canBeReplaced()) out.add(new Task(b, put));
            }
            case Job.FLATTEN -> {
                int floor = job.a().getY();
                BlockState top = level.getBlockState(job.a());
                BlockState put = top.is(Blocks.GRASS_BLOCK) || !Materials.buildable(top) || top.hasBlockEntity() ? Blocks.DIRT.defaultBlockState() : top.getBlock().defaultBlockState();
                for (int y = floor + UP; y > floor; y--) for (BlockPos b : layer(min, max, y)) if (digs(level, b, level.getBlockState(b))) out.add(new Task(b, null));
                for (int y = floor - DOWN; y <= floor; y++)
                    for (BlockPos b : layer(min, max, y)) {
                        if (!level.getBlockState(b).canBeReplaced()) continue;
                        boolean hole = false; // only where there's ground not too far below
                        for (int d = 1; d <= DOWN + 1 && !hole; d++) hole = !level.getBlockState(b.below(d)).canBeReplaced();
                        if (hole) out.add(new Task(b, put));
                    }
            }
            case Job.BUILD -> {
                List<Blueprint> known = p.getData(MassRelics.BLUEPRINTS);
                if (job.slot() >= known.size()) return out;
                List<Task> last = new ArrayList<>(); // torches, doors and such, once there's something to put them on
                for (Blueprint.Part part : known.get(job.slot()).parts(job.a(), job.turns())) {
                    BlockState now = level.getBlockState(part.pos());
                    if (now.is(part.state().getBlock()) || !now.canBeReplaced()) continue;
                    (part.state().isCollisionShapeFullBlock(level, part.pos()) ? out : last).add(new Task(part.pos(), part.state()));
                }
                out.addAll(last);
            }
            default -> {}
        }
        return out;
    }

    /** One layer, row by row and back again like someone walking. */
    private static List<BlockPos> layer(BlockPos min, BlockPos max, int y) {
        List<BlockPos> out = new ArrayList<>();
        for (int x = min.getX(); x <= max.getX(); x++)
            for (int i = 0; i <= max.getZ() - min.getZ(); i++) out.add(new BlockPos(x, y, (x - min.getX()) % 2 == 0 ? min.getZ() + i : max.getZ() - i));
        return out;
    }

    private Workshop() {}
}
