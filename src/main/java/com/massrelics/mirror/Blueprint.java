package com.massrelics.mirror;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** A build the mirror remembers. blocks: x, y, z (6 bits each) and the place in the palette, in one number. Never what's inside chests. */
public record Blueprint(BlockPos size, Direction facing, List<BlockState> palette, List<Integer> blocks) {
    public static final Codec<Blueprint> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("size").forGetter(Blueprint::size),
            Direction.CODEC.fieldOf("facing").forGetter(Blueprint::facing), BlockState.CODEC.listOf().fieldOf("palette").forGetter(Blueprint::palette),
            Codec.INT.listOf().fieldOf("blocks").forGetter(Blueprint::blocks)).apply(i, Blueprint::new));

    public record Part(BlockPos pos, BlockState state) {}

    static Blueprint of(ServerLevel level, BlockPos min, BlockPos max, Direction facing) {
        List<BlockState> palette = new ArrayList<>();
        List<Integer> blocks = new ArrayList<>();
        for (int y = min.getY(); y <= max.getY(); y++) for (int x = min.getX(); x <= max.getX(); x++) for (int z = min.getZ(); z <= max.getZ(); z++) {
            BlockState s = Materials.clean(level.getBlockState(new BlockPos(x, y, z)));
            if (s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)) s = Blocks.DIRT.defaultBlockState();
            if (s.isAir() || !Materials.buildable(s)) continue;
            int at = palette.indexOf(s);
            if (at < 0) {
                at = palette.size();
                palette.add(s);
            }
            blocks.add(x - min.getX() | y - min.getY() << 6 | z - min.getZ() << 12 | at << 18);
        }
        return new Blueprint(max.subtract(min).offset(1, 1, 1), facing, palette, blocks);
    }

    /** How often this has to turn clockwise to face the other way. */
    public int turns(Direction to) { return Math.floorMod(to.get2DDataValue() - facing.get2DDataValue(), 4); }

    /** The blocks where they'd stand in the world, from the bottom up. */
    List<Part> parts(BlockPos corner, int turns) {
        Rotation turn = Rotation.values()[turns];
        List<Part> out = new ArrayList<>(blocks.size());
        int w = size.getX() - 1, d = size.getZ() - 1;
        for (int b : blocks) {
            int x = b & 63, y = b >> 6 & 63, z = b >> 12 & 63;
            int nx = switch (turns) { case 1 -> d - z; case 2 -> w - x; case 3 -> z; default -> x; };
            int nz = switch (turns) { case 1 -> x; case 2 -> d - z; case 3 -> w - x; default -> z; };
            out.add(new Part(corner.offset(nx, y, nz), palette.get(b >>> 18).rotate(turn)));
        }
        return out;
    }

    String label() { return size.getX() + " x " + size.getY() + " x " + size.getZ() + ", " + blocks.size(); }
}
