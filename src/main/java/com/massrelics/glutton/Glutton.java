package com.massrelics.glutton;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/** Everything the Stone Glutton does while it's awake: the countdown, eating souls, and the powers it has evolved. */
public final class Glutton {
    public static final ResourceKey<DamageType> PETRIFIED = ResourceKey.create(Registries.DAMAGE_TYPE, MassRelics.id("petrified"));
    /** Blocks below the surface that count as a cave, and from where it warns that you're getting close to the surface. */
    private static final int DEEP = 10, WARN = 18;
    private static final int STEP = 10;

    public static Hunger state(ServerPlayer p) { return p.getData(MassRelics.HUNGER); }
    public static void set(ServerPlayer p, Hunger h) { p.setData(MassRelics.HUNGER, h); }

    public static String clock(int ticks) {
        int s = (ticks + 19) / 20;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    // ---------- where it wakes ----------
    /** How far below the surface, or 0 when the sky can shine in. The Nether counts as deep from evolution 7. */
    private static int depth(ServerPlayer p, RelicData d) {
        ServerLevel level = p.level();
        if (level.dimension() == Level.NETHER) return d.evolution() >= 7 ? 99 : 0;
        if (!level.dimensionType().hasSkyLight()) return 0;
        BlockPos eyes = BlockPos.containing(p.getEyePosition());
        if (level.getBrightness(LightLayer.SKY, eyes) > 0) return 0;
        return Math.max(0, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, eyes).getY() - eyes.getY());
    }

    public static boolean inCave(ServerPlayer p, RelicData d) { return depth(p, d) >= DEEP; }

    // ---------- waking and resting ----------
    static void use(ServerPlayer p, ItemStack stack) {
        Hunger h = state(p);
        RelicData d = RelicItem.data(stack);
        if (h.awake()) {
            if (h.full()) rest(p, true);
            else tell(p, "awake", ChatFormatting.RED);
        } else if (h.phase() == Hunger.RESTING) {
            p.sendOverlayMessage(Component.translatable("relic.massrelics.stone_glutton.resting", clock(h.ticks())).withStyle(ChatFormatting.GRAY));
        } else if (!inCave(p, d)) {
            tell(p, p.level().dimension() == Level.NETHER ? "not_nether" : "not_cave", ChatFormatting.GRAY);
        } else {
            set(p, new Hunger(Hunger.AWAKE, StoneGluttonItem.seconds(d) * 20, 0, StoneGluttonItem.souls(d), d.evolution() >= 8));
            StoneGluttonItem.mouth(stack, new Mouth(true, p.level().getGameTime(), 0));
            sound(p, SoundEvents.RAVAGER_ROAR, 0.7f);
            p.sendSystemMessage(Component.translatable("relic.massrelics.stone_glutton.wakes", StoneGluttonItem.souls(d)).withStyle(ChatFormatting.RED));
        }
    }

    private static void rest(ServerPlayer p, boolean fed) {
        set(p, new Hunger(Hunger.RESTING, StoneGluttonItem.REST_SECONDS * 20, 0, 0, false));
        mouths(p);
        if (!fed) return;
        sound(p, SoundEvents.PLAYER_BURP, 0.5f);
        p.sendSystemMessage(Component.translatable("relic.massrelics.stone_glutton.fed").withStyle(ChatFormatting.GREEN));
    }

    /** Makes sure every glutton the player carries has its mouth the right way. */
    private static void mouths(ServerPlayer p) {
        boolean open = state(p).awake();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.getItem() instanceof StoneGluttonItem && s.getOrDefault(MassRelics.MOUTH.get(), Mouth.SHUT).open() != open)
                StoneGluttonItem.mouth(s, new Mouth(open, p.level().getGameTime(), 0));
        }
    }

    // ---------- the countdown ----------
    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % STEP != 0 || !p.isAlive()) return;
        mouths(p);
        Hunger h = state(p);
        if (h.phase() == Hunger.RESTING) {
            if (h.ticks() > STEP) set(p, h.ticks(h.ticks() - STEP));
            else {
                set(p, Hunger.NONE);
                if (!StoneGluttonItem.find(p).isEmpty()) tell(p, "hungry", ChatFormatting.GOLD);
            }
            return;
        }
        if (!h.awake()) return;
        RelicData d = RelicItem.data(StoneGluttonItem.find(p));
        int depth = depth(p, d);
        boolean outside = depth < DEEP;
        if (p.tickCount % 40 == 0) {
            if (outside) {
                tell(p, "outside", ChatFormatting.DARK_RED);
                sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.4f);
            } else if (depth < WARN) {
                tell(p, "surface", ChatFormatting.GOLD);
                sound(p, SoundEvents.RAVAGER_AMBIENT, 0.6f);
            }
        }
        int left = h.ticks() - (outside ? 2 * STEP : STEP); // twice as fast on an empty stomach outside
        if (left <= 0) {
            starve(p, d);
            return;
        }
        if (left / 20 <= 10 && left % 20 < STEP) sound(p, SoundEvents.WARDEN_HEARTBEAT, 1);
        set(p, h.ticks(left));
        powers(p, d);
    }

    /** Time's up: the player becomes a statue. A totem still saves them. */
    private static void starve(ServerPlayer p, RelicData d) {
        rest(p, false);
        if (p.isCreative() || p.isSpectator()) return;
        ServerLevel level = p.level();
        Vec3 at = p.position();
        float yaw = p.getYRot();
        p.hurtServer(level, p.damageSources().source(PETRIFIED), Float.MAX_VALUE);
        if (p.isAlive()) return;
        Ore ore = Ore.roll(p.getRandom(), Math.max(d.evolution(), 0), level.dimension() == Level.NETHER, 0);
        OreStatue.spawn(level, at, yaw, EntityTypes.MANNEQUIN, 1, ore, Math.min(5, ore.most));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.5f, 0.5f);
    }

    // ---------- eating ----------
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer dead) {
            if (state(dead).awake()) rest(dead, false); // died some other way
            return;
        }
        if (!(e.getEntity() instanceof Mob mob) || !(mob instanceof Enemy) || !(mob.level() instanceof ServerLevel level)) return;
        if (!(mob.getKillCredit() instanceof ServerPlayer p) || !state(p).awake()) return;
        ItemStack stack = StoneGluttonItem.find(p);
        if (stack.isEmpty()) return;
        eat(p, stack, mob, level);
    }

    private static void eat(ServerPlayer p, ItemStack stack, Mob mob, ServerLevel level) {
        RelicData d = RelicItem.data(stack);
        Hunger h = state(p);
        int greed = Math.max(0, h.fed() + 1 - h.need());
        if (!(mob instanceof LivingStatue)) { // a living statue drops its ore by itself
            boolean spawner = mob.getSpawnType() == EntitySpawnReason.SPAWNER || mob.getSpawnType() == EntitySpawnReason.TRIAL_SPAWNER;
            Ore ore = spawner ? Ore.STONE : Ore.roll(level.getRandom(), d.evolution(), level.dimension() == Level.NETHER, greed);
            int pieces = pieces(mob, ore, d);
            float scale = mob.getBbHeight() / mob.getType().getDimensions().height();
            if (!spawner && d.evolution() >= 5 && level.getRandom().nextFloat() < StoneGluttonItem.LIVING_CHANCE) {
                LivingStatue.spawn(level, mob, scale, ore, pieces * 2, p);
                p.sendSystemMessage(Component.translatable("relic.massrelics.stone_glutton.living").withStyle(ChatFormatting.RED));
            } else OreStatue.spawn(level, mob.position(), mob.yBodyRot, mob.getType(), scale, ore, pieces);
            if (spawner) tell(p, "spawner", ChatFormatting.GRAY);
            mob.setInvisible(true);
            level.getServer().execute(mob::discard); // once its drops are out, only the statue is left
        }
        for (int i = 0; i <= 8; i++) { // the soul flies to the player
            Vec3 at = mob.getEyePosition().lerp(p.getEyePosition().subtract(0, 0.4, 0), i / 8.0);
            level.sendParticles(i % 2 == 0 ? ParticleTypes.SOUL : ParticleTypes.SCULK_SOUL, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0.01);
        }
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.5f, 0.8f);
        StoneGluttonItem.mouth(stack, new Mouth(true, stack.getOrDefault(MassRelics.MOUTH.get(), Mouth.SHUT).since(), level.getGameTime()));

        Hunger now = new Hunger(Hunger.AWAKE, h.ticks() + (greed > 0 && h.greedy() ? StoneGluttonItem.GREED_SECONDS * 20 : 0), h.fed() + 1, h.need(), h.greedy());
        set(p, now);
        RelicItem.gainXp(p, stack, xp(mob));
        if (!now.full()) return;
        if (!now.greedy()) rest(p, true);
        else if (now.fed() == now.need()) p.sendSystemMessage(Component.translatable("relic.massrelics.stone_glutton.greed").withStyle(ChatFormatting.GOLD));
    }

    /** Stronger mobs have bigger souls: a zombie gives 6, an enderman 12. */
    public static int xp(LivingEntity mob) { return Math.clamp(Math.round(mob.getMaxHealth() * 0.3f), 3, 40); }

    /** Bigger mobs make bigger statues, and evolution 6 makes them bigger still. */
    static int pieces(Mob mob, Ore ore, RelicData d) {
        float n = Math.clamp(mob.getMaxHealth() / 7, 2, 10);
        int most = ore.most;
        if (d.evolution() >= 6) {
            n *= mob.getMaxHealth() >= 30 ? 2 : 1.5f;
            if (ore != Ore.DEBRIS && ore != Ore.STONE) most += most / 2;
        }
        return Math.clamp(Math.round(n), 1, most);
    }

    // ---------- the powers ----------
    private static void powers(ServerPlayer p, RelicData d) {
        ServerLevel level = p.level();
        int e = d.evolution();
        if (e >= 2 && p.tickCount % 20 == 0) // seen through walls
            for (Mob m : near(p, 24)) m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 50, 0, false, false));
        if (e >= 4)
            for (Mob m : near(p, 5)) {
                if (m instanceof LivingStatue || m.getMaxHealth() > 60) continue;
                int stone = m.getData(MassRelics.TURNING) + STEP;
                m.setData(MassRelics.TURNING, stone);
                m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, Math.min(5, stone / 30), false, false));
                level.sendParticles(ParticleTypes.ASH, m.getX(), m.getY() + m.getBbHeight() / 2, m.getZ(), 6, 0.3, 0.5, 0.3, 0);
                if (stone >= 160) m.hurtServer(level, p.damageSources().playerAttack(p), Float.MAX_VALUE);
            }
        if (e >= 3 && p.tickCount % 200 == 0 && near(p, 24).size() < 5) call(p, 1 + level.getRandom().nextInt(2));
    }

    private static List<Mob> near(ServerPlayer p, double r) {
        return p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), m -> m instanceof Enemy && m.isAlive() && m.distanceToSqr(p) < r * r);
    }

    /** Brings mobs to the dark places around the player. */
    static int call(ServerPlayer p, int count) {
        ServerLevel level = p.level();
        if (level.getDifficulty() == Difficulty.PEACEFUL) return 0;
        RandomSource rnd = level.getRandom();
        List<EntityType<? extends Mob>> kinds = level.dimension() == Level.NETHER ? List.of(EntityTypes.MAGMA_CUBE, EntityTypes.SKELETON, EntityTypes.WITHER_SKELETON)
                : List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER, EntityTypes.CREEPER);
        int came = 0;
        for (int i = 0; i < 80 && came < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 9 + rnd.nextDouble() * 12;
            BlockPos at = BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY() + rnd.nextInt(11) - 5, p.getZ() + Math.sin(a) * r);
            EntityType<? extends Mob> type = kinds.get(rnd.nextInt(kinds.size()));
            if (!SpawnPlacements.isSpawnPositionOk(type, level, at) || level.dimension() != Level.NETHER && !Monster.isDarkEnoughToSpawn(level, at, rnd)) continue;
            if (!level.noCollision(AABB.ofSize(Vec3.atBottomCenterOf(at).add(0, 1, 0), 1.2, 1.9, 1.2))) continue;
            Mob m = type.spawn(level, at, EntitySpawnReason.EVENT);
            if (m == null) continue;
            m.setTarget(p);
            came++;
        }
        if (came > 0) sound(p, SoundEvents.WARDEN_SNIFF, 0.7f);
        return came;
    }

    /** Evolution 1: your hits carry its venom. Undead don't mind poison, so for them it withers. */
    public static void hit(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || e.getEntity() == p || !state(p).awake() || !(e.getEntity() instanceof Enemy)) return;
        if (e.getSource().is(PETRIFIED) || RelicItem.data(StoneGluttonItem.find(p)).evolution() < 1) return;
        LivingEntity m = e.getEntity();
        boolean immune = m.typeHolder().is(EntityTypeTags.IGNORES_POISON_AND_REGEN) || m.getType() == EntityTypes.SPIDER || m.getType() == EntityTypes.CAVE_SPIDER;
        m.addEffect(new MobEffectInstance(immune ? MobEffects.WITHER : MobEffects.POISON, 100, 1), p);
    }

    private static void tell(ServerPlayer p, String key, ChatFormatting colour) { p.sendOverlayMessage(Component.translatable("relic.massrelics.stone_glutton." + key).withStyle(colour)); }
    private static void sound(ServerPlayer p, SoundEvent s, float pitch) { p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 0.7f, pitch); }

    private Glutton() {}
}
