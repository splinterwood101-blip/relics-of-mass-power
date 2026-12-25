package com.massrelics.stage;

import com.massrelics.MassRelics;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Things that fly around during a show: banana peels that wait on the floor for a mob, and tomatoes from the crowd. */
public class StageProp extends ThrowableItemProjectile {
    private static final int PEEL_TICKS = 300;

    public StageProp(EntityType<? extends StageProp> type, Level level) { super(type, level); }

    static void peel(ServerLevel level, Performer from, double angle) {
        StageProp s = make(level, MassRelics.BANANA_PEEL.get(), from.position().add(0, 1.4, 0));
        double far = 0.22 + level.getRandom().nextDouble() * 0.16;
        s.setDeltaMovement(-Math.sin(angle) * far, 0.3, Math.cos(angle) * far);
        level.addFreshEntity(s);
    }

    static void tomato(ServerLevel level, Mob from, Performer at) {
        StageProp s = make(level, MassRelics.TOMATO.get(), from.getEyePosition());
        Vec3 way = at.position().add(0, 1.2, 0).subtract(s.position());
        s.shoot(way.x, way.y + way.horizontalDistance() * 0.18, way.z, 0.9f, 4);
        level.addFreshEntity(s);
        level.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.SPLASH_POTION_THROW, SoundSource.HOSTILE, 0.4f, 0.7f);
    }

    private static StageProp make(ServerLevel level, Item item, Vec3 at) {
        StageProp s = new StageProp(MassRelics.STAGE_PROP.get(), level);
        s.setItem(new ItemStack(item));
        s.snapTo(at);
        return s;
    }

    private boolean isPeel() { return getItem().is(MassRelics.BANANA_PEEL.get()); }
    @Override protected Item getDefaultItem() { return MassRelics.TOMATO.get(); }

    @Override
    public void tick() {
        if (!isPeel() || !isNoGravity()) {
            super.tick();
            if (tickCount > PEEL_TICKS && !level().isClientSide()) discard();
            return;
        }
        baseTick();
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount > PEEL_TICKS) {
            discard();
            return;
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(0.35, 0.3, 0.35), m -> m instanceof Enemy && m.isAlive() && m.onGround())) {
            Vec3 way = m.getDeltaMovement().multiply(1, 0, 1);
            way = way.lengthSqr() < 1e-4 ? m.getLookAngle().multiply(1, 0, 1).normalize() : way.normalize();
            m.setDeltaMovement(way.x * 0.45, 0.42, way.z * 0.45);
            m.needsSync = true;
            m.hurtServer(level, damageSources().fall(), 3);
            m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 5, false, false));
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1, 1.6f);
            bits(level, 8);
            discard();
            return;
        }
    }

    @Override protected boolean canHitEntity(Entity e) { return !isPeel() && e instanceof Performer; }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel level && hit.getEntity() instanceof Performer c) {
            c.splat();
            splat(level);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!(level() instanceof ServerLevel level)) return;
        if (!isPeel()) splat(level);
        else if (hit.getDirection() == net.minecraft.core.Direction.UP) {
            setPos(hit.getLocation().add(0, 0.02, 0));
            setDeltaMovement(Vec3.ZERO);
            setNoGravity(true); // it lies there now
        } else setDeltaMovement(0, -0.1, 0);
    }

    private void splat(ServerLevel level) {
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_ATTACK, SoundSource.HOSTILE, 0.6f, 1.3f);
        bits(level, 10);
        discard();
    }

    private void bits(ServerLevel level, int n) { level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, getItem().getItem()), getX(), getY(), getZ(), n, 0.1, 0.1, 0.1, 0.08); }
}
