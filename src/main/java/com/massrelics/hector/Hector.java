package com.massrelics.hector;

import com.massrelics.MassRelics;
import com.massrelics.net.Packets;
import com.massrelics.relic.RelicCopies;
import com.massrelics.relic.Relics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Hector the Collector: stands still, can't be hurt or pushed, mobs ignore him, and right-clicking opens his catalog. */
public class Hector extends Mob {
    private static final byte DEAL = 77;

    /** the bed (or world spawn) he came to; null when he was summoned by a command, and then he stays */
    public BlockPos home;

    // client only: where his head points, and when the last deal was made
    public float lookYaw, lookYawO, lookPitch, lookPitchO;
    public int dealTick = -1000;

    public Hector(EntityType<? extends Hector> type, Level level) { super(type, level); }

    // ---------- the shop ----------
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) {
            Packets.openCatalog(sp, this);
            say(SoundEvents.ILLUSIONER_AMBIENT, 0.8f);
        }
        return InteractionResult.SUCCESS;
    }

    /** Checks everything again on the server, so a deal can't be faked. */
    public void sell(ServerPlayer player, Identifier relicId) {
        Relics.Relic relic = Relics.get(relicId);
        List<Identifier> owned = player.getData(MassRelics.OWNED);
        if (relic == null || !isAlive() || !player.isAlive() || player.level() != level() || distanceToSqr(player) > 64) return;
        boolean lost = owned.contains(relicId);
        if (lost && RelicCopies.carries(player, relic)) return;
        if (!lost && !player.hasInfiniteMaterials() && !pay(player.getInventory(), Items.GOLD_INGOT, Relics.PRICE)) {
            say(SoundEvents.VILLAGER_NO, 0.6f);
            return;
        }
        if (!lost) {
            List<Identifier> now = new ArrayList<>(owned);
            now.add(relicId);
            player.setData(MassRelics.OWNED, List.copyOf(now));
        }
        ItemStack stack = RelicCopies.give(player, relic, lost); // a lost relic comes back for free, levels and all
        if (!player.addItem(stack)) player.spawnAtLocation(player.level(), stack);
        level().broadcastEntityEvent(this, DEAL);
        say(SoundEvents.WANDERING_TRADER_YES, 0.6f);
        Packets.openCatalog(player, this); // refreshes the open catalog
    }

    public static int gold(Inventory inv) { return count(inv, Items.GOLD_INGOT); }

    public static int count(Inventory inv, Item money) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() == money) n += inv.getItem(i).getCount();
        return n;
    }

    /** Takes the price out of the inventory, or takes nothing and says no. */
    public static boolean pay(Inventory inv, Item money, int price) {
        if (count(inv, money) < price) return false;
        for (int i = 0; i < inv.getContainerSize() && price > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() != money) continue;
            int take = Math.min(price, s.getCount());
            inv.removeItem(i, take);
            price -= take;
        }
        return true;
    }

    // ---------- coming and going ----------
    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel server) {
            if (home != null && tickCount % 20 == 0 && !NightVisits.isNight(server)) leave(server);
        } else look();
    }

    /** Smoke and soul fire, for when he appears and disappears. */
    public void puff(ServerLevel level) {
        level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.4, getZ(), 30, 0.35, 0.8, 0.35, 0.02);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.0, getZ(), 20, 0.4, 0.8, 0.4, 0.02);
        say(SoundEvents.ILLUSIONER_MIRROR_MOVE, 0.7f);
    }

    private void leave(ServerLevel level) {
        puff(level);
        for (ServerPlayer p : level.players())
            if (p.distanceToSqr(this) < 64 * 64) p.sendOverlayMessage(Component.translatable("entity.massrelics.hector.leaves"));
        discard();
    }

    private void say(SoundEvent sound, float pitch) { level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, 0.9f, pitch); }

    /** His head follows the nearest player; his body stays put. */
    private void look() {
        lookYawO = lookYaw;
        lookPitchO = lookPitch;
        float yaw = 0, pitch = 0;
        Player p = level().getNearestPlayer(this, 10);
        if (p != null) {
            double dx = p.getX() - getX(), dz = p.getZ() - getZ(), dy = p.getEyeY() - getEyeY();
            float want = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90) - getYRot());
            if (Math.abs(want) < 120) {
                yaw = Mth.clamp(want, -70, 70);
                pitch = Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -30, 35);
            }
        }
        lookYaw += (yaw - lookYaw) * 0.25f;
        lookPitch += (pitch - lookPitch) * 0.25f;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == DEAL) dealTick = tickCount;
        else super.handleEntityEvent(id);
    }

    // ---------- nothing touches him ----------
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) discard(); // only /kill and falling out of the world
        return false;
    }
    @Override public boolean canBeSeenAsEnemy() { return false; }
    @Override public boolean attackable() { return false; }
    @Override public boolean canBeAffected(MobEffectInstance effect) { return false; }
    @Override public boolean ignoreExplosion(Explosion explosion) { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public void push(Entity other) {}
    @Override public void push(double x, double y, double z) {}
    @Override protected void pushEntities() {}
    @Override public void knockback(double power, double x, double z, DamageSource source, float amount, boolean b) {}
    @Override public boolean canBeLeashed() { return false; }
    @Override public boolean startRiding(Entity vehicle, boolean force, boolean event) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public void checkDespawn() {}
}
