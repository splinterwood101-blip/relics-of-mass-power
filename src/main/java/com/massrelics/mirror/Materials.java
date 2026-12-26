package com.massrelics.mirror;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** What a block costs and where it's taken from. Everything the mirror builds is paid for here, so nothing can be duplicated. */
final class Materials {
    /** Numbers on a block that are its shape. Every other number (a crop's age, a composter's filling) starts from zero again. */
    private static final Set<String> SHAPE = Set.of("rotation", "candles", "pickles", "eggs", "layers", "flower_amount", "segment_amount", "delay", "note");
    /** Things that are in or on a block and would have to be paid for. */
    private static final Set<String> EXTRAS = Set.of("waterlogged", "has_book", "has_record", "eye", "extended", "powered", "triggered", "occupied", "can_summon", "shrieking", "bloom");

    /** The block as it looks when someone has just placed it. */
    static BlockState clean(BlockState s) {
        for (Property<?> q : s.getProperties()) {
            if (q instanceof IntegerProperty && !SHAPE.contains(q.getName()) || q instanceof BooleanProperty && (EXTRAS.contains(q.getName()) || q.getName().startsWith("slot_"))) s = reset(s, q);
        }
        return s.trySetValue(BlockStateProperties.PERSISTENT, true); // leaves that were placed don't wither
    }

    private static <T extends Comparable<T>> BlockState reset(BlockState s, Property<T> q) { return s.setValue(q, s.getBlock().defaultBlockState().getValue(q)); }

    static boolean buildable(BlockState s) {
        Block b = s.getBlock();
        return !s.liquid() && b.asItem() != Items.AIR && !(b instanceof AbstractCauldronBlock && b != Blocks.CAULDRON);
    }

    /** The other half of something that's already paid for: the top of a door, the head of a bed. */
    static boolean secondHalf(BlockState s) {
        return s.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER || s.getValueOrElse(BlockStateProperties.BED_PART, BedPart.FOOT) == BedPart.HEAD;
    }
    static boolean twoHalves(BlockState s) { return s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || s.hasProperty(BlockStateProperties.BED_PART); }

    static int cost(BlockState s) {
        if (s.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE) return 2;
        for (IntegerProperty q : List.of(BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.LAYERS, BlockStateProperties.FLOWER_AMOUNT,
                BlockStateProperties.SEGMENT_AMOUNT)) if (s.hasProperty(q)) return s.getValue(q);
        return 1;
    }

    /** Only plain ones: a shulker box with things in it, or something with a name, is never used up. */
    private static boolean plain(ItemStack s, Item item) { return s.is(item) && ItemStack.isSameItemSameComponents(s, new ItemStack(item)); }

    /** Takes this many from the player, and from evolution 5 also from chests and barrels nearby. All or nothing. */
    static boolean take(ServerPlayer p, Item item, int amount, boolean chests, BlockPos near) {
        if (p.hasInfiniteMaterials()) return true;
        List<Container> from = new ArrayList<>();
        from.add(p.getInventory());
        if (chests) from.addAll(chests(p, near));
        int have = 0;
        for (Container c : from) for (int i = 0; i < c.getContainerSize() && have < amount; i++) if (plain(c.getItem(i), item)) have += c.getItem(i).getCount();
        if (have < amount) return false;
        for (Container c : from) for (int i = 0; i < c.getContainerSize() && amount > 0; i++) {
            ItemStack s = c.getItem(i);
            if (!plain(s, item)) continue;
            int n = Math.min(amount, s.getCount());
            s.shrink(n);
            amount -= n;
            c.setChanged();
        }
        return true;
    }

    private static List<Container> chests(ServerPlayer p, BlockPos near) {
        ServerLevel level = p.level();
        List<Container> out = new ArrayList<>();
        for (BlockPos middle : List.of(p.blockPosition(), near))
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                BlockPos in = middle.offset(x * 16, 0, z * 16);
                if (!level.hasChunkAt(in)) continue;
                for (BlockEntity e : level.getChunkAt(in).getBlockEntities().values())
                    if ((e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity) && e instanceof RandomizableContainerBlockEntity c && c.getLootTable() == null && c.canOpen(p)
                            && e.getBlockPos().closerThan(middle, 12) && !out.contains(c)) out.add(c);
            }
        return out;
    }

    /** Room for this in the player's inventory? */
    static boolean fits(ServerPlayer p, ItemStack s) { return p.hasInfiniteMaterials() || p.getInventory().getFreeSlot() >= 0 || p.getInventory().getSlotWithRemainingSpace(s) >= 0; }

    private Materials() {}
}
