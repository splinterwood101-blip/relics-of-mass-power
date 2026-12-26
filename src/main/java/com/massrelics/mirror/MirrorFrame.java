package com.massrelics.mirror;

import com.massrelics.MassRelics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** The glow in the middle of the chunk. It only shows what the mirror does (drawn in client/MirrorFrameRenderer); never saved with the world. */
public class MirrorFrame extends Entity {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(MirrorFrame.class, EntityDataSerializers.INT);
    /** the way it mirrors, or -1 when it's off, plus 4 when it's the big one */
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(MirrorFrame.class, EntityDataSerializers.INT);
    private static final Set<MirrorFrame> ALL = Collections.newSetFromMap(new WeakHashMap<>());

    private UUID owner;
    private MirrorState state = MirrorState.NEW;
    private int alone;

    public MirrorFrame(EntityType<? extends MirrorFrame> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static MirrorFrame spawn(ServerPlayer p) {
        MirrorFrame f = new MirrorFrame(MassRelics.MIRROR_FRAME.get(), p.level());
        f.owner = p.getUUID();
        f.entityData.set(OWNER, p.getId());
        f.snapTo(p.position());
        p.level().addFreshEntity(f);
        ALL.add(f);
        return f;
    }

    void follow(ServerPlayer p, MirrorState s, boolean on) {
        alone = 0;
        state = on ? s : MirrorState.NEW;
        entityData.set(LOOK, on ? s.mode() + (s.big() ? 4 : 0) : -1);
        if (on) setPos(s.minX() + s.width() / 2.0, p.getBlockY(), s.minZ() + s.width() / 2.0);
        else setPos(p.position());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && ++alone > 40) discard(); // its player is gone
    }

    static boolean shines(Level level, BlockPos at) {
        for (MirrorFrame f : ALL) if (!f.isRemoved() && f.level() == level && f.state.on() && f.state.covers(at)) return true;
        return false;
    }

    public int owner() { return entityData.get(OWNER); }
    public boolean on() { return entityData.get(LOOK) >= 0; }
    public int mode() { return entityData.get(LOOK) & 3; }
    public boolean big() { return on() && entityData.get(LOOK) >= 4; }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(OWNER, -1).define(LOOK, -1); }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
