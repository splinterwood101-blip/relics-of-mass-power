package com.massrelics.sneeze;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Ice from a sneeze: as slippery as blue ice, and water again after about 30 seconds. */
public class SneezeIce extends IceBlock {
    private static final int SECONDS = 30;

    public SneezeIce(Properties p) { super(p); }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        level.scheduleTick(pos, this, SECONDS * 20 + level.getRandom().nextInt(60));
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { melt(state, level, pos); }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {}
}
