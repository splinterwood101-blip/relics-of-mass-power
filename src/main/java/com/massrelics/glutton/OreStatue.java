package com.massrelics.glutton;

import com.massrelics.MassRelics;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** A mob (or player) that turned to ore. Every hit with a good enough pickaxe breaks off a piece, just like mining that ore. */
public class OreStatue extends Entity implements Statue {
    private static final EntityDataAccessor<String> SHAPE = SynchedEntityData.defineId(OreStatue.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(OreStatue.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ORE = SynchedEntityData.defineId(OreStatue.class, EntityDataSerializers.INT);

    private int pieces = 1, lastHit = -100;

    public OreStatue(EntityType<? extends OreStatue> type, Level level) { super(type, level); }

    public static OreStatue spawn(ServerLevel level, Vec3 at, float yaw, EntityType<?> shape, float scale, Ore ore, int pieces) {
        OreStatue s = new OreStatue(MassRelics.ORE_STATUE.get(), level);
        s.entityData.set(SHAPE, EntityType.getKey(shape).toString());
        s.entityData.set(SCALE, scale);
        s.entityData.set(ORE, Statue.pack(ore, at.y < 0 && !ore.nether));
        s.pieces = pieces;
        s.refreshDimensions();
        s.snapTo(at, yaw, 0);
        level.addFreshEntity(s);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1, 0.6f);
        s.chips(level, 25);
        return s;
    }

    @Override public String shape() { return entityData.get(SHAPE); }
    @Override public float shapeScale() { return entityData.get(SCALE); }
    @Override public Ore ore() { return Ore.byId(entityData.get(ORE) / 2); }
    @Override public boolean deepslate() { return entityData.get(ORE) % 2 == 1; }
    public int pieces() { return pieces; }
    private BlockState block() { return ore().block(deepslate()).defaultBlockState(); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SHAPE, "minecraft:zombie").define(SCALE, 1f).define(ORE, 2); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SHAPE.equals(key) || SCALE.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        EntityType<?> t = Statue.type(shape());
        return t == null ? super.getDimensions(pose) : t.getDimensions().scale(shapeScale());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) return;
        applyGravity();
        move(MoverType.SELF, getDeltaMovement());
        setDeltaMovement(getDeltaMovement().multiply(0.5, 0.98, 0.5));
    }

    @Override protected double getDefaultGravity() { return 0.06; }
    @Override public boolean isPickable() { return !isRemoved(); }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return false;
        }
        if (!(source.getDirectEntity() instanceof ServerPlayer p) || tickCount - lastHit < 5) return false;
        lastHit = tickCount;
        if (p.isCreative()) {
            chips(level, 20);
            discard();
            return true;
        }
        ItemStack tool = p.getMainHandItem();
        if (!tool.isCorrectToolForDrops(block())) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1, 0.7f);
            p.sendOverlayMessage(Component.translatable("entity.massrelics.ore_statue.pickaxe", ore().block(deepslate()).getName()));
            return false;
        }
        for (ItemStack drop : Block.getDrops(block(), level, blockPosition(), null, p, tool)) spawnAtLocation(level, drop); // fortune and silk touch count
        tool.hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
        pieces--;
        chips(level, 12);
        level.playSound(null, getX(), getY(), getZ(), deepslate() ? SoundEvents.DEEPSLATE_BREAK : SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1, pieces > 0 ? 1 : 0.6f);
        if (pieces <= 0) {
            chips(level, 40);
            discard();
        }
        return true;
    }

    private void chips(ServerLevel level, int n) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block()), getX(), getY() + getBbHeight() / 2, getZ(), n, getBbWidth() / 3, getBbHeight() / 4, getBbWidth() / 3, 0.05);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(SHAPE, in.getStringOr("shape", "minecraft:zombie"));
        entityData.set(SCALE, in.getFloatOr("scale", 1));
        entityData.set(ORE, in.getIntOr("ore", 2));
        pieces = in.getIntOr("pieces", 1);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putString("shape", shape());
        out.putFloat("scale", shapeScale());
        out.putInt("ore", entityData.get(ORE));
        out.putInt("pieces", pieces);
    }
}
