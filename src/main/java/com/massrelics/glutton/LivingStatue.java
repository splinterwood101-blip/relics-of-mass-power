package com.massrelics.glutton;

import com.massrelics.MassRelics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Evolution 5's risk: a statue that came to life. It hops after you like a chess piece, and holds twice as much ore. */
public class LivingStatue extends Monster implements Statue {
    private static final EntityDataAccessor<String> SHAPE = SynchedEntityData.defineId(LivingStatue.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(LivingStatue.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ORE = SynchedEntityData.defineId(LivingStatue.class, EntityDataSerializers.INT);
    private int pieces = 4;

    public LivingStatue(EntityType<? extends LivingStatue> type, Level level) {
        super(type, level);
        xpReward = 10;
    }

    public static AttributeSupplier.Builder attributes() {
        return createMonsterAttributes().add(Attributes.MAX_HEALTH, 36).add(Attributes.ARMOR, 8).add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.21).add(Attributes.KNOCKBACK_RESISTANCE, 0.8).add(Attributes.FOLLOW_RANGE, 32);
    }

    public static LivingStatue spawn(ServerLevel level, Mob from, float scale, Ore ore, int pieces, ServerPlayer target) {
        LivingStatue s = new LivingStatue(MassRelics.LIVING_STATUE.get(), level);
        s.entityData.set(SHAPE, EntityType.getKey(from.getType()).toString());
        s.entityData.set(SCALE, scale);
        s.entityData.set(ORE, Statue.pack(ore, from.getY() < 0 && !ore.nether));
        s.pieces = pieces;
        s.refreshDimensions();
        s.snapTo(from.position(), from.getYRot(), 0);
        s.setPersistenceRequired();
        if (target != null) s.setTarget(target);
        level.addFreshEntity(s);
        return s;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override public String shape() { return entityData.get(SHAPE); }
    @Override public float shapeScale() { return entityData.get(SCALE); }
    @Override public Ore ore() { return Ore.byId(entityData.get(ORE) / 2); }
    @Override public boolean deepslate() { return entityData.get(ORE) % 2 == 1; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(SHAPE, "minecraft:zombie").define(SCALE, 1f).define(ORE, 2);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SHAPE.equals(key) || SCALE.equals(key)) refreshDimensions();
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        EntityType<?> t = Statue.type(shape());
        return t == null ? super.getDefaultDimensions(pose) : t.getDimensions().scale(shapeScale());
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level && !isRemoved() && !dead) {
            BlockState ore = ore().block(deepslate()).defaultBlockState();
            ItemStack pick = new ItemStack(Items.NETHERITE_PICKAXE);
            for (int i = 0; i < pieces; i++) for (ItemStack drop : Block.getDrops(ore, level, blockPosition(), null, this, pick)) spawnAtLocation(level, drop);
        }
        super.die(source);
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.STONE_HIT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.DEEPSLATE_BREAK; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(SoundEvents.STONE_HIT, 0.5f, 0.6f); }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(SHAPE, in.getStringOr("shape", "minecraft:zombie"));
        entityData.set(SCALE, in.getFloatOr("shape_scale", 1));
        entityData.set(ORE, in.getIntOr("ore", 2));
        pieces = in.getIntOr("pieces", 4);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putString("shape", shape());
        out.putFloat("shape_scale", shapeScale());
        out.putInt("ore", entityData.get(ORE));
        out.putInt("pieces", pieces);
    }
}
