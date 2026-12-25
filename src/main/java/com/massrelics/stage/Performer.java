package com.massrelics.stage;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicItem;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** The clone on stage. It runs the whole show: the jokes, the crowd, the tomatoes and the blast. It's never saved with the world. */
public class Performer extends Mob {
    public static final ResourceKey<DamageType> PUNCHLINE = ResourceKey.create(Registries.DAMAGE_TYPE, MassRelics.id("punchline"));
    /** Before an encore it lies on the floor for a moment. */
    public static final int DOWN = 40;
    public static final int TALKING = 0, PUNCHLINE_POSE = 1, DANCING = 2, LYING = 3, FUSE = 4;
    private static final int JOKES = 14, WARDEN_CROWD = 10;
    private static final byte FIREWORKS = 101;
    private static final int[] CONFETTI = {0xFF3B3B, 0xFFA02E, 0xFFF04A, 0x3BE05A, 0x35D6FF, 0xD66BFF};
    /** The dance: one note every 4 ticks, in semitones; -1 is a rest. */
    private static final int[] TUNE = {5, 9, 12, 9, 14, 12, 9, -1, 7, 10, 14, 10, 17, 14, 12, -1, 5, 12, 9, 12, 17};

    private static final EntityDataAccessor<ResolvableProfile> PROFILE = SynchedEntityData.defineId(Performer.class, EntityDataSerializers.RESOLVABLE_PROFILE);
    private static final EntityDataAccessor<Component> LINE = SynchedEntityData.defineId(Performer.class, EntityDataSerializers.COMPONENT);
    private static final EntityDataAccessor<Integer> MOOD = SynchedEntityData.defineId(Performer.class, EntityDataSerializers.INT);

    private static final Map<UUID, Performer> STARS = new HashMap<>();
    private static final Map<Mob, Performer> SEATS = new WeakHashMap<>();

    private UUID owner;
    private Performer star = this;
    private final List<Performer> backups = new ArrayList<>();
    private final Map<Mob, WatchShow> crowd = new HashMap<>();
    private final Set<UUID> rowdy = new HashSet<>();
    private int evolution, time, act, tomatoes, joke;
    private float strength = 60;
    private boolean smashed;

    public Performer(EntityType<? extends Performer> type, Level level) { super(type, level); }

    /** How long a show lasts, in ticks: 10 seconds, and 1.5 more for every evolution (22 at the last one). */
    public static int length(int evolution) { return 200 + 30 * evolution; }
    private int length() { return length(evolution); }

    // ---------- setting up ----------
    static void start(ServerPlayer p, Vec3 at, int evolution) {
        ServerLevel level = p.level();
        float yaw = (float) Math.toDegrees(Math.atan2(at.x - p.getX(), p.getZ() - at.z)); // looks at you
        if (at.distanceToSqr(p.position()) < 0.01) yaw = p.getYRot();
        Performer star = place(p, level, at, yaw, evolution);
        STARS.put(p.getUUID(), star);
        if (evolution >= 6) {
            double side = Math.toRadians(yaw);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 beside = standing(level, at.add(Math.cos(side) * 2.2 * s, 0.6, Math.sin(side) * 2.2 * s), 3);
                Performer b = place(p, level, beside == null ? at : beside, yaw, evolution);
                b.star = star;
                star.backups.add(b);
            }
        }
        long now = level.getGameTime();
        p.setData(MassRelics.SHOW, new Show(now + length(evolution), 0, now + length(evolution) + GreatDistractionItem.REST_TICKS));
    }

    private static Performer place(ServerPlayer p, ServerLevel level, Vec3 at, float yaw, int evolution) {
        Performer c = new Performer(MassRelics.PERFORMER.get(), level);
        c.owner = p.getUUID();
        c.evolution = evolution;
        c.entityData.set(PROFILE, ResolvableProfile.createResolved(p.getGameProfile()));
        c.snapTo(at, yaw, 0);
        c.setYBodyRot(yaw);
        c.setYHeadRot(yaw);
        c.joke = level.getRandom().nextInt(JOKES);
        level.addFreshEntity(c);
        level.sendParticles(ParticleTypes.POOF, at.x, at.y + 1, at.z, 25, 0.3, 0.6, 0.3, 0.05);
        return c;
    }

    /** The floor under this point where a person fits, or null. */
    static Vec3 standing(ServerLevel level, Vec3 at, int down) {
        if (!level.noCollision(AABB.ofSize(at.add(0, 0.95, 0), 0.6, 1.8, 0.6))) {
            at = new Vec3(at.x, Math.floor(at.y) + 1, at.z);
            if (!level.noCollision(AABB.ofSize(at.add(0, 0.95, 0), 0.6, 1.8, 0.6))) return null;
        }
        for (double y = 0; y < down; y += 0.25)
            if (!level.noCollision(AABB.ofSize(at.add(0, 0.7 - y, 0), 0.6, 1.8, 0.6))) return at.add(0, 0.05 - y, 0);
        return null;
    }

    /** The show this player has on stage right now, or null. */
    public static Performer of(ServerPlayer p) {
        Performer c = STARS.get(p.getUUID());
        if (c == null || !c.isRemoved() && c.level().getServer() == p.level().getServer()) return c;
        STARS.remove(p.getUUID());
        return null;
    }

    public int crowd() { return crowd.keySet().stream().filter(Mob::isAlive).toList().size(); }
    public int tomatoes() { return tomatoes; }
    public int act() { return act; }
    public List<Performer> backups() { return backups; }
    boolean ending() { return time > length() - 15; }
    boolean watches(Mob m) { return !isRemoved() && crowd.containsKey(m) && !rowdy.contains(m.getUUID()); }
    boolean dancing() { return mood() == DANCING && evolution >= 2; }
    private ServerPlayer owner() { return level().getServer() == null || owner == null ? null : level().getServer().getPlayerList().getPlayer(owner); }
    private double range() { return evolution >= 4 ? 40 : 18; }

    // ---------- the show ----------
    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (owner == null) { // made with /summon: nobody's show
            discard();
            return;
        }
        time++;
        if (star != this) {
            if (star.isRemoved() && time < 100000) time = 100000; // left behind
            if (time >= 100000 + 40) discard();
            setYRot(star.getYRot());
            entityData.set(MOOD, star.mood());
            return;
        }
        script(level);
        if (time % 5 == 0) gather(level);
        if (evolution >= 5 && time > 30 && time % 8 == 0) tomatoTime(level);
        if (time == 12 && evolution >= 1 && act == 0) for (int i = 0; i < 7; i++) StageProp.peel(level, this, i * Math.PI * 2 / 7);
        ServerPlayer p = owner();
        if (p != null && time % 5 == 0 && time > 0) {
            long now = level.getGameTime();
            p.setData(MassRelics.SHOW, new Show(now + Math.max(0, length() - time), crowd(), now + length() - time + GreatDistractionItem.REST_TICKS));
        }
        if (time >= length()) finale(level);
    }

    private void script(ServerLevel level) {
        if (time == -DOWN + 1) say(null, LYING);
        if (time == 1) {
            say(Component.translatable(act == 0 ? "line.massrelics.hello" : "line.massrelics.encore"), TALKING);
            sound(SoundEvents.NOTE_BLOCK_TRUMPET, 1);
            sound(SoundEvents.NOTE_BLOCK_TRUMPET, 1.26f);
        }
        int bye = length() - 16, told = time - jokeAt, danced = danceAt < 0 ? -1 : time - danceAt;
        if (time == 30) joke();
        // after a joke comes a dance, or before evolution 2 another joke, for as long as there's time left
        else if (jokeAt > 0 && danceAt < 0 && told == 70 && evolution >= 2) {
            danceAt = time;
            danced = 0;
            say(Component.translatable("line.massrelics.dance"), DANCING);
        } else if (jokeAt > 0 && (danceAt < 0 ? told == 75 && time + 70 <= bye : danced == 90 && time + 110 <= bye)) joke();
        if (danceAt >= 0 && time < bye) {
            if (danced % 4 == 0) {
                int beat = danced / 4, note = TUNE[beat % TUNE.length];
                if (note >= 0) sound(SoundEvents.NOTE_BLOCK_PLING, (float) Math.pow(2, (note - 12) / 12.0));
                sound(beat % 2 == 0 ? SoundEvents.NOTE_BLOCK_BASEDRUM : SoundEvents.NOTE_BLOCK_HAT, 1);
                if (beat % 4 == 0) sound(SoundEvents.NOTE_BLOCK_BASS, beat % 8 == 0 ? 0.67f : 0.75f);
                level.sendParticles(ParticleTypes.NOTE, getX(), getY() + 2.2, getZ(), 2, 0.6, 0.2, 0.6, 1);
            }
        }
        told = danceAt >= 0 || jokeAt < 0 ? -1 : time - jokeAt; // since this joke began
        if (told == 40) {
            say(Component.translatable("line.massrelics.joke." + joke + ".b").withStyle(ChatFormatting.YELLOW), PUNCHLINE_POSE);
            joke = (joke + 1) % JOKES;
        }
        if (told == 46 || told == 50) sound(SoundEvents.NOTE_BLOCK_SNARE, told == 46 ? 1.2f : 0.8f);
        if (told == 56) {
            sound(SoundEvents.NOTE_BLOCK_HAT, 0.6f);
            sound(SoundEvents.NOTE_BLOCK_BASEDRUM, 1);
        }
        if (told >= 58 && told < 72 && told % 3 == 0) // some of them laugh
            for (Mob m : crowd.keySet())
                if (m.isAlive() && getRandom().nextInt(4) == 0)
                    level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.WITCH_CELEBRATE, SoundSource.HOSTILE, 0.5f, 0.6f + getRandom().nextFloat());
        if (time == bye) {
            jokeAt = danceAt = -1;
            say(Component.translatable("line.massrelics.bye").withStyle(ChatFormatting.RED), FUSE);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 1.5f, 1);
        }
    }

    private int jokeAt = -1, danceAt = -1;

    private void joke() {
        jokeAt = time;
        danceAt = -1;
        say(Component.translatable("line.massrelics.joke." + joke + ".a"), TALKING);
    }

    private void say(Component line, int mood) {
        entityData.set(LINE, line == null ? Component.empty() : line);
        entityData.set(MOOD, mood);
    }

    private void sound(Holder<SoundEvent> s, float pitch) { level().playSound(null, getX(), getY(), getZ(), s, SoundSource.PLAYERS, evolution >= 4 ? 3 : 1.5f, pitch); }

    // ---------- the crowd ----------
    /** Hostile, and not a neutral mob minding its own business. */
    private static boolean hostile(Mob m) { return m instanceof Enemy && m.isAlive() && !(m instanceof NeutralMob && m.getTarget() == null && !SEATS.containsKey(m)); }

    private void gather(ServerLevel level) {
        ServerPlayer p = owner();
        double r = range();
        for (Mob m : level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(evolution >= 4 ? 64 : r), Performer::hostile)) {
            if (m.distanceToSqr(this) > (evolution >= 4 && m instanceof Raider ? 64 * 64 : r * r)) continue;
            if (m instanceof Warden w) { // hates noise
                if (p != null) w.clearAnger(p);
                w.increaseAngerAt(this, 150, false);
                if (w.getTarget() != this) w.setAttackTarget(this);
                continue;
            }
            if (m.typeHolder().is(Tags.EntityTypes.BOSSES)) continue;
            // before evolution 2, a mob that you hit stops watching and comes after you
            if (evolution < 2 && p != null && crowd.containsKey(m) && m.getLastHurtByMob() == p && m.tickCount - m.getLastHurtByMobTimestamp() < 10) rowdy.add(m.getUUID());
            if (rowdy.contains(m.getUUID())) continue;
            Performer other = SEATS.get(m);
            if (other != null && other != this && !other.isRemoved()) continue;
            if (!crowd.containsKey(m)) {
                WatchShow goal = new WatchShow(m, this);
                crowd.put(m, goal);
                SEATS.put(m, this);
                m.setTarget(null);
                m.goalSelector.addGoal(-1, goal);
            }
            WatchShow.herd(m, this);
        }
    }

    private void emptySeats() {
        crowd.forEach((m, goal) -> {
            m.goalSelector.removeGoal(goal);
            SEATS.remove(m, this);
        });
        crowd.clear();
    }

    /** While they watch they don't pick a target. */
    public static void noTargets(LivingChangeTargetEvent e) {
        if (e.getNewAboutToBeSetTarget() == null || !(e.getEntity() instanceof Mob m) || m.level().isClientSide()) return;
        Performer c = SEATS.get(m);
        if (c != null && c.watches(m)) e.setCanceled(true);
    }

    // ---------- tomatoes ----------
    private void tomatoTime(ServerLevel level) {
        List<Performer> targets = new ArrayList<>(backups);
        targets.add(this);
        for (Mob m : crowd.keySet())
            if (m.isAlive() && m.distanceToSqr(this) < 100 && getRandom().nextInt(4) == 0) StageProp.tomato(level, m, targets.get(getRandom().nextInt(targets.size())));
    }

    void splat() { star.tomatoes++; }

    // ---------- the end ----------
    public static int baseDamage(int evolution) { return 10 + 2 * evolution; }

    private void finale(ServerLevel level) {
        List<Mob> near = level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(reach()), m -> hostile(m) && m.distanceToSqr(this) < reach() * reach());
        int size = 0;
        for (Mob m : near) size += m instanceof Warden ? WARDEN_CROWD : crowd.containsKey(m) ? 1 : 0;
        float damage = Math.min(100, baseDamage(evolution) + 2.5f * size + Math.min(20, tomatoes));
        blast(level, damage);
        for (int i = 0; i < backups.size(); i++) {
            Performer b = backups.get(i);
            b.fuse(6 * (i + 1), damage / 2);
        }
        backups.clear();
        ServerPlayer p = owner();
        if (p != null) {
            int xp = Math.min(150, size * 4 + size * (size - 1) / 2) / (act == 0 ? 1 : 2);
            var stack = GreatDistractionItem.find(p);
            if (xp > 0 && !stack.isEmpty()) RelicItem.gainXp(p, stack, xp);
            GreatDistractionItem.tell(p, Component.translatable(size == 0 ? "relic.massrelics.great_distraction.nobody" : "relic.massrelics.great_distraction.crowd", size, Math.round(damage)));
        }
        if (evolution >= 7 && act == 0 && !smashed) {
            act = 1;
            time = -DOWN;
            tomatoes = 0;
            return;
        }
        long now = level.getGameTime();
        if (p != null) p.setData(MassRelics.SHOW, new Show(0, 0, now + GreatDistractionItem.REST_TICKS));
        discard();
    }

    private int fuseLeft = -1;
    private float fuseDamage;

    private void fuse(int ticks, float damage) {
        fuseLeft = ticks;
        fuseDamage = damage;
        time = 100000 - 100;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (fuseLeft >= 0 && level() instanceof ServerLevel level && --fuseLeft < 0) {
            blast(level, fuseDamage);
            discard();
        }
    }

    private double reach() { return 7 + evolution * 0.25; }

    /** Hurts only hostile mobs: no blocks, no players, no pets. */
    private void blast(ServerLevel level, float damage) {
        double r = reach();
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3, 1.1f);
        confetti(level, position().add(0, 1, 0), 12, 1.5);
        if (evolution >= 8) level.broadcastEntityEvent(this, FIREWORKS);
        DamageSource source = damageSources().source(PUNCHLINE, this, owner());
        for (Mob m : level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(r), m -> hostile(m) && m.distanceToSqr(this) < r * r)) {
            Vec3 away = m.position().subtract(position()).multiply(1, 0, 1).normalize();
            m.hurtServer(level, source, m instanceof Warden ? damage * 3 : damage);
            m.push(away.x * 0.6, 0.35, away.z * 0.6);
            m.needsSync = true;
        }
    }

    static void confetti(ServerLevel level, Vec3 at, int each, double spread) {
        for (int c : CONFETTI) level.sendParticles(new DustParticleOptions(c, 1.3f), at.x, at.y, at.z, each, spread * 0.4, spread * 0.4, spread * 0.4, 0.1);
    }

    /** Evolution 8: whatever the show kills pops into confetti and drops its loot twice. */
    public static void loot(LivingDropsEvent e) {
        if (!e.getSource().is(PUNCHLINE) || !(e.getSource().getDirectEntity() instanceof Performer c) || c.evolution < 8) return;
        if (!(e.getEntity() instanceof Mob m) || !(m.level() instanceof ServerLevel level)) return;
        m.getLootTable().ifPresent(table -> m.dropFromLootTable(level, e.getSource(), e.isRecentlyHit(), table,
                stack -> e.getDrops().add(new ItemEntity(level, m.getX(), m.getY() + 0.3, m.getZ(), stack))));
        confetti(level, m.position().add(0, m.getBbHeight() / 2, 0), 6, 0.8);
        level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 0.6f, 1.4f);
        m.setInvisible(true);
        level.getServer().execute(m::discard);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id != FIREWORKS) {
            super.handleEntityEvent(id);
            return;
        }
        FireworkExplosion.Shape[] shapes = {FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};
        for (int i = 0; i < 3; i++) {
            IntList colours = IntList.of(CONFETTI[getRandom().nextInt(6)], CONFETTI[getRandom().nextInt(6)]);
            level().createFireworks(getX() + (i - 1) * 2, getY() + 3 + i % 2, getZ(), 0, 0, 0, List.of(new FireworkExplosion(shapes[i], colours, IntList.of(0xFFFFFF), true, true)), true);
        }
    }

    // ---------- only a warden can touch it ----------
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return true;
        }
        if (!(source.getEntity() instanceof Warden) || time < 0 || fuseLeft >= 0) return false;
        if (star != this) return star.hurtServer(level, source, amount);
        strength -= amount;
        level.broadcastDamageEvent(this, source);
        if (strength <= 0 && !smashed) {
            smashed = true; // the show is over early
            time = length() - 1;
        }
        return true;
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level().isClientSide()) return;
        emptySeats();
        STARS.remove(owner, this);
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canBeLeashed() { return false; }

    // ---------- what everyone sees ----------
    public ResolvableProfile profile() { return entityData.get(PROFILE); }
    public Component line() { return entityData.get(LINE); }
    public int mood() { return entityData.get(MOOD); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PROFILE, net.minecraft.world.entity.decoration.Mannequin.DEFAULT_PROFILE).define(LINE, Component.empty()).define(MOOD, TALKING);
    }
}
