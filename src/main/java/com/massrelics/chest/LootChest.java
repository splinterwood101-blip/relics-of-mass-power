package com.massrelics.chest;

import com.massrelics.MassRelics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.DamageTypeTags;

import java.util.ArrayList;
import java.util.List;

/** A chest that was dug up. Right-click it and it shoots its loot out, then it's gone. */
public class LootChest extends Entity {
    /** Which of the five chest pictures it wears. */
    public enum Look { NORMAL("loot_chest"), BETTER("loot_chest_better"), NETHER("loot_chest_nether"), SCULK("loot_chest_sculk"), CREAKING("loot_chest_creaking");
        public final String texture;
        Look(String texture) { this.texture = texture; }
    }

    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(LootChest.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> OPEN = SynchedEntityData.defineId(LootChest.class, EntityDataSerializers.BOOLEAN);
    /** The lid takes half a second to open; the whole animation is a second and a half. */
    private static final int LID = 10, DONE = 30;

    private List<ItemStack> loot = new ArrayList<>();
    private int total;
    /** ticks since it was opened, on both sides; -1 while closed */
    public int openTicks = -1;

    public LootChest(EntityType<? extends LootChest> type, Level level) { super(type, level); }

    public static LootChest spawn(ServerLevel level, Vec3 at, float yaw, Look look, List<ItemStack> loot) {
        LootChest c = new LootChest(MassRelics.LOOT_CHEST.get(), level);
        c.snapTo(at, yaw, 0);
        c.entityData.set(LOOK, look.ordinal());
        c.loot = new ArrayList<>(loot);
        level.addFreshEntity(c);
        return c;
    }

    public Look look() { return Look.values()[Math.floorMod(entityData.get(LOOK), Look.values().length)]; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(LOOK, 0).define(OPEN, false); }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
        if (entityData.get(OPEN)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer) open();
        return InteractionResult.SUCCESS;
    }

    public void open() {
        entityData.set(OPEN, true);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.8f, 1.1f);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) { // only the server may move it (since 26.3)
            applyGravity();
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().multiply(0.6, 0.98, 0.6));
        }
        if (!entityData.get(OPEN)) return;
        openTicks++;
        if (!(level() instanceof ServerLevel server)) return;
        if (openTicks == 0) total = loot.size();
        // spread evenly over the second the lid is open
        int due = openTicks < LID ? 0 : Math.min(total, 1 + (openTicks - LID) * total / Math.max(1, DONE - LID - 4));
        while (total - loot.size() < due) shoot(server, loot.removeFirst());
        if (openTicks >= DONE) {
            while (!loot.isEmpty()) shoot(server, loot.removeFirst());
            server.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.3, getZ(), 12, 0.2, 0.2, 0.2, 0.02);
            discard();
        }
    }

    private void shoot(ServerLevel level, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, getX(), getY() + 0.55, getZ(), stack);
        double a = random.nextDouble() * Math.PI * 2, out = 0.06 + random.nextDouble() * 0.08;
        item.setDeltaMovement(Math.cos(a) * out, 0.34 + random.nextDouble() * 0.12, Math.sin(a) * out);
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.TRIAL_SPAWNER_EJECT_ITEM, SoundSource.BLOCKS, 0.6f, 0.9f + random.nextFloat() * 0.3f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.7, getZ(), 4, 0.15, 0.1, 0.15, 0);
    }

    @Override protected double getDefaultGravity() { return 0.04; }
    @Override public boolean isPickable() { return !isRemoved(); }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) discard();
        return false;
    }

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput in) {
        entityData.set(LOOK, in.getIntOr("look", 0));
        loot = new ArrayList<>(in.read("loot", ItemStack.CODEC.listOf()).orElse(List.of()));
        if (in.getBooleanOr("open", false)) entityData.set(OPEN, true); // saved halfway: opens again and gives the rest
    }

    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput out) {
        out.putInt("look", entityData.get(LOOK));
        out.store("loot", ItemStack.CODEC.listOf(), List.copyOf(loot));
        out.putBoolean("open", entityData.get(OPEN));
    }
}
