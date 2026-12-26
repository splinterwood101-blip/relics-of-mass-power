package com.massrelics.mirror;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Optional;

/**
 * A player's Earth Mirror: whether it's on, the chunk in its middle, and what has been chosen in its menu.
 * mode: which way it mirrors. picking: what the next right-click chooses. a and b: the corners of the chosen area. size: of the build that's being placed.
 */
public record MirrorState(boolean on, String dim, int cx, int cz, int mode, boolean big, boolean breaks, int picking, int slot, Optional<BlockPos> a, Optional<BlockPos> b, BlockPos size) {
    public static final int EAST_WEST = 0, NORTH_SOUTH = 1, CORNERS = 2;
    public static final int NOTHING = 0, FIRST = 1, SECOND = 2, SPOT = 3;
    public static final MirrorState NEW = new MirrorState(false, "", 0, 0, 0, false, true, 0, 0, Optional.empty(), Optional.empty(), BlockPos.ZERO);

    public static final MapCodec<MirrorState> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.BOOL.fieldOf("on").forGetter(MirrorState::on), Codec.STRING.fieldOf("dim").forGetter(MirrorState::dim), Codec.INT.fieldOf("cx").forGetter(MirrorState::cx),
            Codec.INT.fieldOf("cz").forGetter(MirrorState::cz), Codec.INT.fieldOf("mode").forGetter(MirrorState::mode), Codec.BOOL.fieldOf("big").forGetter(MirrorState::big),
            Codec.BOOL.fieldOf("breaks").forGetter(MirrorState::breaks), Codec.INT.fieldOf("picking").forGetter(MirrorState::picking), Codec.INT.fieldOf("slot").forGetter(MirrorState::slot),
            BlockPos.CODEC.optionalFieldOf("a").forGetter(MirrorState::a), BlockPos.CODEC.optionalFieldOf("b").forGetter(MirrorState::b),
            BlockPos.CODEC.fieldOf("size").forGetter(MirrorState::size)).apply(i, MirrorState::new));

    public MirrorState at(boolean on, String dim, int cx, int cz, int mode) { return new MirrorState(on, dim, cx, cz, mode, big, breaks, picking, slot, a, b, size); }
    public MirrorState set(int mode, boolean big, boolean breaks) { return new MirrorState(on, dim, cx, cz, mode, big, breaks, picking, slot, a, b, size); }
    public MirrorState pick(int picking, int slot, BlockPos size) { return new MirrorState(on, dim, cx, cz, mode, big, breaks, picking, slot, a, b, size); }
    public MirrorState area(Optional<BlockPos> a, Optional<BlockPos> b) { return new MirrorState(on, dim, cx, cz, mode, big, breaks, picking, slot, a, b, size); }

    // ---------- the mirroring itself ----------
    public int width() { return big ? 48 : 16; }
    public int minX() { return (cx - (big ? 1 : 0)) * 16; }
    public int minZ() { return (cz - (big ? 1 : 0)) * 16; }
    public boolean covers(BlockPos p) { return p.getX() >= minX() && p.getX() < minX() + width() && p.getZ() >= minZ() && p.getZ() < minZ() + width(); }

    /** One way to flip a block over. */
    public record Flip(boolean x, boolean z) {
        public BlockPos pos(MirrorState m, BlockPos p) {
            return new BlockPos(x ? 2 * m.minX() + m.width() - 1 - p.getX() : p.getX(), p.getY(), z ? 2 * m.minZ() + m.width() - 1 - p.getZ() : p.getZ());
        }
        public BlockState state(BlockState s) {
            if (x) s = s.mirror(Mirror.FRONT_BACK);
            return z ? s.mirror(Mirror.LEFT_RIGHT) : s;
        }
    }

    public List<Flip> flips() {
        return switch (mode) {
            case EAST_WEST -> List.of(new Flip(true, false));
            case NORTH_SOUTH -> List.of(new Flip(false, true));
            default -> List.of(new Flip(true, false), new Flip(false, true), new Flip(true, true));
        };
    }

    /** Where a build of this size starts when it's put down around this block. */
    public static BlockPos corner(BlockPos middle, BlockPos size, int turns) {
        int sx = turns % 2 == 0 ? size.getX() : size.getZ(), sz = turns % 2 == 0 ? size.getZ() : size.getX();
        return middle.offset(-sx / 2, 0, -sz / 2);
    }
}
