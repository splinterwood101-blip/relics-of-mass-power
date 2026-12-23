package com.massrelics.hector;

import com.massrelics.MassRelics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Every night Hector appears close to each player's bed (or the world spawn, for players without one). */
public final class NightVisits {
    private static final int NEAR_HOME = 96;

    /** From when you can sleep until sunrise. */
    public static boolean isNight(ServerLevel level) {
        long t = Math.floorMod(level.getDefaultClockTime(), 24000L);
        return t >= 13000 && t < 23000;
    }

    public static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) visit(server, p);
    }

    private static void visit(MinecraftServer server, ServerPlayer player) {
        ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
        LevelData.RespawnData spawn = bed != null ? bed.respawnData() : server.getRespawnData();
        ServerLevel level = server.getLevel(spawn.dimension());
        BlockPos home = spawn.pos();
        if (level == null || player.level() != level || !level.dimensionType().hasSkyLight() || !isNight(level)) return;
        // only near the bed, going by sideways distance so a mine under your house still counts
        double dx = player.getX() - home.getX(), dz = player.getZ() - home.getZ();
        if (dx * dx + dz * dz > NEAR_HOME * NEAR_HOME) return;
        if (!level.hasChunksAt(home.offset(-20, 0, -20), home.offset(20, 0, 20)) || !level.isPositionEntityTicking(home)) return;
        if (!level.getEntities(MassRelics.HECTOR.get(), AABB.ofSize(Vec3.atCenterOf(home), 64, 96, 64), h -> true).isEmpty()) return;

        BlockPos spot = findSpot(level, home);
        if (spot == null) return; // nowhere to stand right now: tries again in 2 seconds
        Hector hector = MassRelics.HECTOR.get().create(level, EntitySpawnReason.EVENT);
        if (hector == null) return;
        float yaw = (float) Math.toDegrees(Math.atan2(home.getZ() - spot.getZ(), home.getX() - spot.getX())) - 90; // faces the bed
        hector.snapTo(Vec3.atBottomCenterOf(spot), yaw, 0);
        hector.yBodyRot = hector.yBodyRotO = hector.yHeadRot = hector.yHeadRotO = yaw;
        hector.home = home;
        level.addFreshEntity(hector);
        hector.puff(level);
        for (ServerPlayer p : level.players())
            if (p.distanceToSqr(hector) < 64 * 64) p.sendOverlayMessage(Component.translatable("entity.massrelics.hector.arrives"));
    }

    /** Close to the bed and outside if possible, then anywhere close, then a bit further out. */
    static BlockPos findSpot(ServerLevel level, BlockPos home) {
        RandomSource rnd = level.getRandom();
        for (int pass = 0; pass < 4; pass++) {
            int min = pass < 2 ? 2 : 7, max = pass < 2 ? 8 : 20;
            for (int i = 0; i < 80; i++) {
                double a = rnd.nextDouble() * Math.PI * 2, r = min + rnd.nextDouble() * (max - min);
                int x = home.getX() + (int) Math.round(Math.cos(a) * r), z = home.getZ() + (int) Math.round(Math.sin(a) * r);
                for (int k = 0; k <= 16; k++) { // same height first, then a little up and down
                    BlockPos p = new BlockPos(x, home.getY() + (k % 2 == 0 ? k / 2 : -(k / 2 + 1)), z);
                    if (fits(level, p) && (pass % 2 == 1 || level.canSeeSky(p))) return p;
                }
            }
        }
        return null;
    }

    private static boolean fits(ServerLevel level, BlockPos p) {
        if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return false;
        for (int y = 0; y < 3; y++) {
            var s = level.getBlockState(p.above(y));
            if (!s.getCollisionShape(level, p.above(y)).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return level.players().stream().noneMatch(q -> q.distanceToSqr(Vec3.atBottomCenterOf(p)) < 2.5);
    }

    private NightVisits() {}
}
