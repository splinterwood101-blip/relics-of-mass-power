package com.massrelics.mirror;

import com.massrelics.MassRelics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** You, from the other side of the mirror. It floats to where the work is; what it does there is decided in Workshop. */
public class Reflection extends Mob {
    private static final EntityDataAccessor<ResolvableProfile> PROFILE = SynchedEntityData.defineId(Reflection.class, EntityDataSerializers.RESOLVABLE_PROFILE);
    /** Goes up by one with every block, for the swing of its arm. */
    private static final EntityDataAccessor<Integer> SWINGS = SynchedEntityData.defineId(Reflection.class, EntityDataSerializers.INT);

    private UUID owner;
    private BlockPos work;
    private int number, alone;
    /** Only on the player's side: when its arm last moved. */
    public int swungAt = -100;

    public Reflection(EntityType<? extends Reflection> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static Reflection spawn(ServerPlayer p, int number) {
        ServerLevel level = p.level();
        Reflection r = new Reflection(MassRelics.REFLECTION.get(), level);
        r.owner = p.getUUID();
        r.number = number;
        r.entityData.set(PROFILE, ResolvableProfile.createResolved(p.getGameProfile()));
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        r.snapTo(p.position().add(look.scale(1.5)), p.getYRot() + 180, 0);
        level.addFreshEntity(r);
        r.shimmer(level);
        return r;
    }

    void shimmer(ServerLevel level) {
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1, getZ(), 25, 0.3, 0.6, 0.3, 0.03);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1, 1.1f);
    }

    /** Sends it to this block. True when it's close enough to work on it. */
    boolean at(BlockPos block) {
        alone = 0;
        work = block;
        return position().distanceToSqr(Vec3.atCenterOf(block)) < 4.5 * 4.5;
    }

    void rest() { alone = 0; }
    void swing() { entityData.set(SWINGS, entityData.get(SWINGS) + 1); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel)) return;
        setDeltaMovement(Vec3.ZERO);
        if (++alone > 100 || owner == null) {
            discard();
            return;
        }
        if (work == null) return;
        // beside the block, on its own side of it, bobbing a little
        double side = Math.toRadians(number * 120 + 45);
        Vec3 spot = Vec3.atBottomCenterOf(work).add(Math.cos(side) * 1.9, 0.4 + Math.sin(tickCount * 0.15) * 0.1, Math.sin(side) * 1.9), way = spot.subtract(position());
        double far = way.length();
        setPos(far > 24 ? spot : position().add(way.scale(Math.min(0.3, 0.7 / Math.max(far, 0.01)))));
        Vec3 look = Vec3.atCenterOf(work).subtract(position());
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SWINGS.equals(key)) swungAt = tickCount;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p && p.getUUID().equals(owner)) EarthMirror.open(p);
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) discard();
        return false;
    }

    @Override protected void registerGoals() {}
    @Override public boolean isPushable() { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canBeLeashed() { return false; }
    public ResolvableProfile profile() { return entityData.get(PROFILE); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PROFILE, net.minecraft.world.entity.decoration.Mannequin.DEFAULT_PROFILE).define(SWINGS, 0);
    }
}
