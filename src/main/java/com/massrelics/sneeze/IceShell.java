package com.massrelics.sneeze;

import com.massrelics.MassRelics;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;

/** The block of ice around a frozen mob. As long as it's there the mob can't move or attack. Never saved with the world. */
public class IceShell extends Entity {
    private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(IceShell.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(IceShell.class, EntityDataSerializers.FLOAT);
    private static final Map<Mob, IceShell> SHELLS = new WeakHashMap<>();

    private Mob mob;
    private int left;
    private Goal still;

    public IceShell(EntityType<? extends IceShell> type, Level level) { super(type, level); }

    public static IceShell of(Mob m) {
        IceShell s = SHELLS.get(m);
        return s == null || s.isRemoved() ? null : s;
    }

    static void freeze(ServerLevel level, Mob mob, int ticks) {
        IceShell s = of(mob);
        if (s != null) {
            s.left = Math.max(s.left, ticks);
            return;
        }
        s = new IceShell(MassRelics.ICE_SHELL.get(), level);
        s.mob = mob;
        s.left = ticks;
        s.entityData.set(WIDTH, mob.getBbWidth() + 0.3f);
        s.entityData.set(HEIGHT, mob.getBbHeight() + 0.2f);
        s.snapTo(mob.position());
        SHELLS.put(mob, s);
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(MassRelics.id("frozen"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        IceShell shell = s;
        s.still = new Goal() {
            { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
            @Override public boolean canUse() { return !shell.isRemoved(); }
            @Override public boolean isInterruptable() { return false; }
            @Override public boolean requiresUpdateEveryTick() { return true; }
            @Override public void start() { mob.getNavigation().stop(); }
            @Override public void tick() { if (mob instanceof Creeper c) c.setSwellDir(-1); }
        };
        mob.goalSelector.addGoal(-2, s.still);
        level.addFreshEntity(s);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 1, 0.7f);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (mob == null || mob.isRemoved()) discard();
        else if (!mob.isAlive() || --left <= 0) shatter(level);
        else {
            setPos(mob.position());
            mob.setTicksFrozen(mob.getTicksRequiredToFreeze() + 10);
        }
    }

    void shatter(ServerLevel level) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), getX(), getY() + height() / 2, getZ(), 35, width() / 3, height() / 4, width() / 3, 0.1);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1, 1.1f);
        discard();
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (mob == null || level().isClientSide()) return;
        SHELLS.remove(mob, this);
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(MassRelics.id("frozen"));
        Mob m = mob;
        Goal g = still;
        if (level() instanceof ServerLevel l) l.getServer().execute(() -> m.goalSelector.removeGoal(g));
    }

    public float width() { return entityData.get(WIDTH); }
    public float height() { return entityData.get(HEIGHT); }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(WIDTH, 1f).define(HEIGHT, 2f); }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
