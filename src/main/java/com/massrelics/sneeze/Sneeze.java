package com.massrelics.sneeze;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Everything a sneeze does: the push, the cone of snow, and the powers from the evolutions. */
public final class Sneeze {
    public static final ResourceKey<DamageType> SNEEZE = ResourceKey.create(Registries.DAMAGE_TYPE, MassRelics.id("sneeze"));
    private static final int COLD_TICKS = 160, STORM_TICKS = 160;

    /** What the server remembers about a player who uses the pepper. Nothing here needs to be saved. */
    private static final class Cold {
        long at = -1000;
        boolean flying, boating, soft, second, air;
        int rest, ground;
        double moved;
        Vec3 last = Vec3.ZERO, speed = Vec3.ZERO;
        final Map<Mob, int[]> sick = new HashMap<>(); // {ticks left, ticks until it sneezes}
        final List<Storm> storms = new ArrayList<>();
    }
    private record Storm(ServerLevel level, Vec3 at, long until) {}

    private static final Map<ServerPlayer, Cold> COLDS = new WeakHashMap<>();
    private static Cold cold(ServerPlayer p) { return COLDS.computeIfAbsent(p, k -> new Cold()); }

    /** How strong this charge is: 1 is a full one at the start, 5.9 a full one at evolution 8. Evolutions also charge faster. */
    public static float power(int evolution, int used) { return Math.min(used, DragonPepperItem.maxCharge(evolution)) / 20f * (1 + 0.12f * evolution); }
    /** The push, in blocks per tick. */
    public static double push(float power) { return 1.2 * Math.sqrt(power); }

    public static void choo(ServerPlayer p, ItemStack stack, int used) {
        if (used < 4) return;
        ServerLevel level = p.level();
        RelicData d = RelicItem.data(stack);
        int e = d.evolution();
        float power = power(e, used);
        boolean full = used >= DragonPepperItem.maxCharge(e), dragon = full && e >= 8;
        Vec3 look = p.getLookAngle();
        Cold c = cold(p);

        int hit = blow(p, look, power, e, used / (float) DragonPepperItem.maxCharge(e), dragon, c);
        if (p.getControlledVehicle() instanceof AbstractBoat boat) pushBoat(p, boat, power, e, c);
        else {
            Vec3 old = p.getDeltaMovement(), go = look.scale(-push(power));
            if (p.onGround() && go.y < 0.3) go = go.add(0, 0.3, 0); // off the ground, or it would drag
            p.setDeltaMovement(old.x * 0.3 + go.x, go.y, old.z * 0.3 + go.z);
            p.syncVelocity = true;
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
            c.boating = false;
        }
        p.resetFallDistance();
        p.clearFire();
        c.soft = e >= 1 && look.y < -0.35;
        c.flying = true;
        c.air = !p.onGround();
        c.at = level.getGameTime();
        c.last = p.getControlledVehicle() instanceof AbstractBoat b ? b.position() : p.position();
        if (e >= 6 && !c.boating) p.setData(MassRelics.WINGS, 1);

        // evolution 3: the first one leaves a second one for in the air
        boolean first = e >= 3 && !c.second && !c.boating;
        c.second = first;
        c.rest = DragonPepperItem.rest(e);
        p.getCooldowns().addCooldown(stack, first ? 6 : c.rest);
        DragonPepperItem.sniff(stack, 0, level.getGameTime());
        if (hit > 0) RelicItem.gainXp(p, stack, Math.min(40, hit * 5));

        float low = Math.max(0.45f, 1.25f - power * 0.13f);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PANDA_SNEEZE, SoundSource.PLAYERS, 2, low);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.5f, low);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.7f, low);
        if (dragon) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 1.2f, 1.2f);
    }

    // ---------- the snow ----------
    private static boolean hostile(Mob m) { return m instanceof Enemy && m.isAlive() && !(m instanceof NeutralMob && m.getTarget() == null); }
    private static boolean tooBig(Mob m) { return m.typeHolder().is(Tags.EntityTypes.BOSSES) || m.getMaxHealth() > 150; }
    private static DamageSource source(ServerPlayer p) { return p.damageSources().source(SNEEZE, p); }
    private static int frozenTicks(int e) { return 40 + 15 * e; }

    private static int blow(ServerPlayer p, Vec3 look, float power, int e, float charge, boolean dragon, Cold c) {
        ServerLevel level = p.level();
        RandomSource rnd = level.getRandom();
        double range = dragon ? 16 : 5 + 1.2 * power, narrow = dragon ? 0.45 : 0.78;
        Vec3 nose = p.getEyePosition().subtract(0, 0.15, 0);
        int hit = 0;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(range), Sneeze::hostile)) {
            Vec3 to = m.getBoundingBox().getCenter().subtract(nose);
            if (to.length() > range + m.getBbWidth() || to.length() > 1.5 && to.normalize().dot(look) < narrow || !p.hasLineOfSight(m)) continue;
            hit++;
            if (charge >= 0.6f && !tooBig(m)) IceShell.freeze(level, m, frozenTicks(e));
            else m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, 2), p);
            if (e >= 5) c.sick.put(m, new int[]{COLD_TICKS, 20 + rnd.nextInt(20)});
            m.hurtServer(level, source(p), 2 + 3 * power);
            shove(m, look, 0.35 + 0.12 * power);
        }
        // water turns to ice and fire goes out
        int r = (int) Math.ceil(range);
        BlockPos middle = BlockPos.containing(nose);
        AABB self = p.getBoundingBox().inflate(0.1);
        for (BlockPos b : BlockPos.betweenClosed(middle.offset(-r, -r, -r), middle.offset(r, r, r))) {
            Vec3 to = Vec3.atCenterOf(b).subtract(nose);
            if (to.length() > range || to.length() > 2 && to.normalize().dot(look) < narrow - 0.06) continue;
            BlockState s = level.getBlockState(b);
            if (s.is(BlockTags.FIRE)) level.removeBlock(b, false);
            else if (!self.intersects(new AABB(b))) ice(level, b);
        }
        Vec3 side = look.cross(new Vec3(0, 1, 0)), across = side.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : side.normalize(), up = across.cross(look);
        double wide = dragon ? 0.9 : 0.5;
        int n = (int) Math.min(260, 60 + 45 * power);
        for (int i = 0; i < n; i++) {
            Vec3 way = look.add(across.scale((rnd.nextDouble() - 0.5) * 2 * wide)).add(up.scale((rnd.nextDouble() - 0.5) * 2 * wide)).normalize();
            Vec3 at = nose.add(way.scale(0.6 + rnd.nextDouble() * range * 0.45));
            ParticleOptions what = i % 6 == 0 ? ParticleTypes.CLOUD : i % 6 == 1 ? ParticleTypes.ITEM_SNOWBALL : ParticleTypes.SNOWFLAKE;
            level.sendParticles(what, at.x, at.y, at.z, 0, way.x, way.y, way.z, 0.25 + rnd.nextDouble() * 0.08 * range);
        }
        if (e >= 7 && charge >= 1) {
            HitResult far = p.pick(8, 1, false);
            c.storms.add(new Storm(level, far.getLocation(), level.getGameTime() + STORM_TICKS));
        }
        return hit;
    }

    private static void shove(LivingEntity m, Vec3 way, double how) {
        m.push(way.x * how, 0.15 + Math.max(0, way.y) * how, way.z * how);
        m.needsSync = true;
    }

    /** Freezes this block if it's still water with nothing on top. */
    private static boolean ice(ServerLevel level, BlockPos b) {
        BlockState s = level.getBlockState(b);
        if (!s.is(Blocks.WATER) || !s.getFluidState().isSource() || !level.getBlockState(b.above()).isAir()) return false;
        return level.setBlockAndUpdate(b.immutable(), MassRelics.SNEEZE_ICE.get().defaultBlockState());
    }

    // ---------- boats ----------
    /** A boat always goes forward, wherever you look. From evolution 2 it first gets up on the ice. */
    private static void pushBoat(ServerPlayer p, AbstractBoat boat, float power, int e, Cold c) {
        ServerLevel level = p.level();
        Vec3 way = Vec3.directionFromRotation(0, boat.getYRot());
        if (e >= 2 && boat.isInWater()) {
            BlockPos b = boat.blockPosition();
            while (level.getFluidState(b.above()).is(FluidTags.WATER)) b = b.above();
            if (level.getFluidState(b).is(FluidTags.WATER)) {
                boat.setPos(boat.getX(), b.getY() + 1.02, boat.getZ());
                road(level, boat.position(), way, 14);
                p.connection.send(ClientboundMoveVehiclePacket.fromEntity(boat));
            }
        }
        double now = c.boating ? Math.max(0, c.speed.dot(way)) : 0;
        // Only told to the player's game, which steers the boat. On the server a boat's own speed is always 0, and changing it there would stop it again.
        p.connection.send(new ClientboundSetEntityMotionPacket(boat.getId(), way.scale(Math.min(3.2, now * 0.7 + push(power) * 0.9)).add(0, 0.02, 0)));
        c.boating = true;
    }

    /** Five blocks wide, right under the boat and ahead of it. */
    private static void road(ServerLevel level, Vec3 boat, Vec3 way, int far) {
        int y = (int) Math.floor(boat.y - 0.3);
        for (int k = -1; k <= far; k++) for (int s = -2; s <= 2; s++) ice(level, BlockPos.containing(boat.x + way.x * k - way.z * s, y, boat.z + way.z * k + way.x * s));
    }

    // ---------- every tick ----------
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Cold c = COLDS.get(p);
        if (c == null) return;
        ServerLevel level = p.level();
        long now = level.getGameTime();
        ItemStack stack = DragonPepperItem.held(p);
        int e = stack.isEmpty() ? 0 : RelicItem.data(stack).evolution();

        AbstractBoat boat = p.getControlledVehicle() instanceof AbstractBoat b ? b : null;
        if (boat != null && c.boating && e >= 2 && !boat.isInWater()) {
            Vec3 speed = c.last.equals(Vec3.ZERO) ? Vec3.ZERO : boat.position().subtract(c.last).multiply(1, 0, 1);
            if (speed.length() > 0.08 && speed.length() < 10) road(level, boat.position(), speed.normalize(), 5 + (int) (speed.length() * 10));
        }
        if (c.flying) {
            double step = (boat != null ? boat.position() : p.position()).distanceTo(c.last);
            if (step < 10) c.moved += step / (c.boating ? 30 : 10); // XP for the distance: slower in a boat, which goes much further
            if (c.moved >= 1 && !stack.isEmpty()) {
                RelicItem.gainXp(p, stack, (int) c.moved);
                c.moved -= (int) c.moved;
            }
        }
        Vec3 here = boat != null ? boat.position() : p.position();
        c.speed = here.distanceTo(c.last) < 10 ? here.subtract(c.last) : Vec3.ZERO;
        c.last = here;

        // with some lag the player is still on the ground for a moment after the sneeze: that isn't landing yet
        boolean down = p.onGround() || p.isInWater() || p.isPassenger();
        if (!down) c.air = true;
        boolean landed = down && now - c.at > (c.air ? 4 : 30);
        if (c.boating ? boat == null || now - c.at > 200 : landed) c.flying = c.boating = false;
        c.ground = down ? c.ground + 1 : 0;
        if (landed) {
            if (c.ground > 10) c.soft = false; // the fall itself may only be counted after this
            if (c.second) { // the one for in the air wasn't used
                c.second = false;
                int left = c.rest - (int) (now - c.at);
                if (left > 0 && !stack.isEmpty()) p.getCooldowns().addCooldown(stack, left);
            }
        }
        wings(p, c, landed);
        c.sick.entrySet().removeIf(s -> !sniffle(p, level, s.getKey(), s.getValue()));
        for (Iterator<Storm> i = c.storms.iterator(); i.hasNext(); ) {
            Storm s = i.next();
            if (s.until < now || s.level != level) i.remove();
            else storm(p, s, now, e);
        }
    }

    /** Evolution 6: hold jump in the air to glide. The gliding itself happens in the player's own game (client/Gliding). */
    private static void wings(ServerPlayer p, Cold c, boolean landed) {
        int was = p.getData(MassRelics.WINGS);
        if (was == 0) return;
        int is = landed ? 0 : p.getLastClientInput().jump() && p.getY() < p.yOld + 0.12 ? 2 : 1;
        if (is == 2) {
            p.resetFallDistance();
            if (p.tickCount % 3 == 0) p.level().sendParticles(ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 1, p.getZ(), 2, 0.8, 0.2, 0.8, 0.01);
            if (p.tickCount % 20 == 0) p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.5f, 1.2f);
        }
        if (is != was) p.setData(MassRelics.WINGS, is);
    }

    /** Evolution 5: a mob with a cold. Every now and then it sneezes itself backwards, and whatever is in front of it away. */
    private static boolean sniffle(ServerPlayer p, ServerLevel level, Mob m, int[] cold) {
        if (!m.isAlive() || m.isRemoved() || m.level() != level || --cold[0] <= 0) return false;
        if (IceShell.of(m) != null || --cold[1] > 0) return true;
        cold[1] = 25 + level.getRandom().nextInt(25);
        Vec3 way = Vec3.directionFromRotation(0, m.getYHeadRot());
        Vec3 nose = m.getEyePosition().add(way.scale(m.getBbWidth() / 2 + 0.2));
        level.sendParticles(ParticleTypes.SNOWFLAKE, nose.x, nose.y, nose.z, 12, 0.15, 0.15, 0.15, 0.12);
        level.sendParticles(ParticleTypes.SNEEZE, nose.x, nose.y, nose.z, 0, way.x, 0, way.z, 0.4);
        level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.PANDA_SNEEZE, SoundSource.HOSTILE, 1, 1.1f + level.getRandom().nextFloat() * 0.4f);
        shove(m, way.scale(-1), 0.7);
        for (Mob other : level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(3), o -> o != m && hostile(o))) {
            if (other.position().subtract(m.position()).normalize().dot(way) < 0.3) continue;
            other.hurtServer(level, source(p), 3);
            shove(other, way, 0.9);
        }
        return true;
    }

    /** Evolution 7: snow keeps falling where a full sneeze ended. */
    private static void storm(ServerPlayer p, Storm s, long now, int e) {
        if (now % 2 == 0) s.level.sendParticles(ParticleTypes.SNOWFLAKE, s.at.x, s.at.y + 2, s.at.z, 14, 2.2, 1.3, 2.2, 0.06);
        if (now % 20 != 0) return;
        s.level.playSound(null, s.at.x, s.at.y, s.at.z, SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 1.2f, 0.6f);
        for (Mob m : s.level.getEntitiesOfClass(Mob.class, AABB.ofSize(s.at.add(0, 1, 0), 9, 6, 9), Sneeze::hostile)) {
            m.hurtServer(s.level, source(p), 2);
            if (!tooBig(m) && s.level.getRandom().nextInt(3) == 0) IceShell.freeze(s.level, m, frozenTicks(e) / 2);
            else m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 2), p);
        }
    }

    // ---------- frozen mobs and soft landings ----------
    public static void damage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof Mob by && !by.level().isClientSide() && IceShell.of(by) != null) {
            event.setCanceled(true); // frozen mobs can't hurt anyone
            return;
        }
        if (!(event.getEntity() instanceof Mob m) || !(event.getSource().getDirectEntity() instanceof ServerPlayer p) || event.getSource().is(SNEEZE)) return;
        IceShell shell = IceShell.of(m);
        if (shell == null) return;
        ItemStack stack = find(p);
        int e = stack.isEmpty() ? 0 : RelicItem.data(stack).evolution();
        if (e < 4) return;
        // evolution 4: it breaks, and the pieces fly at whatever is near
        event.setAmount(event.getAmount() + 6 + e);
        ServerLevel level = p.level();
        shell.shatter(level);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState()), m.getX(), m.getY() + 1, m.getZ(), 60, 1.2, 0.6, 1.2, 0.3);
        for (Mob other : level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(4), o -> o != m && hostile(o))) {
            other.hurtServer(level, source(p), 4 + e / 2f);
            other.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), p);
        }
        RelicItem.gainXp(p, stack, 3);
    }

    private static ItemStack find(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).getItem() instanceof DragonPepperItem) return p.getInventory().getItem(i);
        return ItemStack.EMPTY;
    }

    /** Evolution 1: sneeze at the ground and you land softly. */
    public static void fall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Cold c = COLDS.get(p);
        if (Boolean.getBoolean("massrelics.selfcheck")) System.out.println("SELFCHECK info fall " + event.getDistance() + " soft " + (c == null ? "-" : c.soft + " since " + (p.level().getGameTime() - c.at)));
        if (c == null || !c.soft) return;
        event.setCanceled(true);
        p.level().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 14, 0.4, 0.05, 0.4, 0.03);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.POWDER_SNOW_FALL, SoundSource.PLAYERS, 1, 1);
    }

    private Sneeze() {}
}
