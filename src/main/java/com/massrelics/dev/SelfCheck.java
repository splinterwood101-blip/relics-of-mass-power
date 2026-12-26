package com.massrelics.dev;

import com.massrelics.MassRelics;
import com.massrelics.chest.LootChest;
import com.massrelics.glutton.Glutton;
import com.massrelics.glutton.Hunger;
import com.massrelics.glutton.LivingStatue;
import com.massrelics.glutton.Ore;
import com.massrelics.glutton.OreStatue;
import com.massrelics.glutton.StoneGluttonItem;
import com.massrelics.hector.Hector;
import com.massrelics.mirror.EarthMirror;
import com.massrelics.mirror.EarthMirrorItem;
import com.massrelics.mirror.Job;
import com.massrelics.mirror.Reflection;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import com.massrelics.relic.Relics;
import com.massrelics.sneeze.DragonPepperItem;
import com.massrelics.sneeze.IceShell;
import com.massrelics.sneeze.Sneeze;
import com.massrelics.stage.GreatDistractionItem;
import com.massrelics.stage.Performer;
import com.massrelics.tongue.Digs;
import com.massrelics.tongue.Kind;
import com.massrelics.tongue.LooseTongueItem;
import com.massrelics.tongue.RumorBook;
import com.massrelics.tongue.RumorShop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** GitHub's in-game test: plays through Hector's shop and the relic and takes pictures. Not in the released .jar. */
public final class SelfCheck {
    private interface Server { boolean run(MinecraftServer s, ServerPlayer p) throws Exception; }
    /** tries: how often a step may answer "not yet" (one second apart) before it counts as failed */
    private record Step(String name, int pause, int tries, Server server, Runnable client) {}

    private static final List<Step> steps = new ArrayList<>();
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static volatile boolean again;
    private static int wait = 100, at, tried;
    private static Villager villager;
    private static BlockPos stage;
    private static ItemStack oldCopy = ItemStack.EMPTY;

    public static void start() {
        script();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static void check(String what, boolean ok) { System.out.println("SELFCHECK " + (ok ? "pass" : "FAIL") + " " + what); }
    private static void once(String name, Server s) { steps.add(new Step(name, 20, 0, s, null)); }
    private static void until(String name, int tries, Server s) { steps.add(new Step(name, 20, tries, s, null)); }
    private static void pause(int ticks) { steps.add(new Step("pause", ticks, 0, null, () -> {})); }
    private static void shot(String name) {
        pause(30);
        steps.add(new Step(name, 3, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }));
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || busy.get() || --wait > 0) return;
        if (again) {
            again = false;
            if (++tried > steps.get(at - 1).tries) check(steps.get(at - 1).name + " (gave up waiting)", false);
            else at--;
        } else tried = 0;
        if (at >= steps.size()) {
            System.out.println("SELFCHECK done");
            mc.stop();
            return;
        }
        Step step = steps.get(at++);
        wait = step.pause;
        if (step.client != null) { step.client.run(); return; }
        busy.set(true);
        server.execute(() -> {
            try {
                if (!step.server.run(server, server.getPlayerList().getPlayers().getFirst())) again = true;
                else if (step.tries > 0) check(step.name, true);
            } catch (Throwable t) {
                t.printStackTrace();
                check(step.name + " crashed: " + t, false);
            }
            busy.set(false);
        });
    }

    // ---------- helpers ----------
    private static void cmd(MinecraftServer s, String c) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c); }
    private static List<? extends Hector> hectors(ServerPlayer p) { return p.level().getEntities(MassRelics.HECTOR.get(), new AABB(p.blockPosition()).inflate(120), h -> true); }
    private static RumorBook book(ServerPlayer p) { return p.getData(MassRelics.RUMORS); }
    private static int count(ServerPlayer p, java.util.function.Predicate<ItemStack> which) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (which.test(p.getInventory().getItem(i))) n++;
        return n;
    }
    private static int relics(ServerPlayer p) { return count(p, s -> s.getItem() instanceof RelicItem); }
    private static int maps(ServerPlayer p) { return count(p, s -> s.get(MassRelics.DIG_ID.get()) != null); }
    private static void evolve(ServerPlayer p, int evolution) { LooseTongueItem.find(p).set(MassRelics.RELIC_DATA.get(), new RelicData(evolution, 1, 0)); }
    private static void go(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) { p.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true); }
    private static void clean(ServerPlayer p) {
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(40), e -> !(e instanceof Player) && !(e instanceof Hector))) e.discard();
    }
    private static void hold(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).getItem() instanceof LooseTongueItem) {
                ItemStack relic = p.getInventory().getItem(i);
                p.getInventory().setItem(i, p.getMainHandItem().copy());
                p.setItemInHand(InteractionHand.MAIN_HAND, relic);
                return;
            }
    }
    /** A flat stone stage high in the air, so trees and hills don't get in the way. */
    private static void stage(ServerPlayer p) {
        stage = new BlockPos(p.getBlockX(), 220, p.getBlockZ());
        for (BlockPos b : BlockPos.betweenClosed(stage.offset(-8, 0, -8), stage.offset(8, 0, 8))) p.level().setBlock(b, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        go(p, p.level(), stage.getX() + 0.5, 221, stage.getZ() + 4.5, 180, 15);
    }

    /** Buys a map for this kind of place, travels there, brushes the spot and waits for what comes up. */
    private static void trip(Kind kind) {
        RumorBook.Dig[] dig = new RumorBook.Dig[1];
        once("a " + kind.name + " rumor", (s, p) -> {
            evolve(p, 8);
            p.setData(MassRelics.RUMORS, RumorBook.EMPTY);
            long t = System.nanoTime();
            RumorBook.Offer offer = RumorShop.offer(p, new RelicData(8, 1, 0), kind);
            check(kind.name + ": found a place in " + (System.nanoTime() - t) / 1_000_000 + " ms", offer != null);
            if (offer == null) return true;
            dig[0] = RumorShop.deal(p, offer);
            System.out.println("SELFCHECK info " + kind.name + " at " + dig[0].pos().toShortString() + ", " + (int) Math.sqrt(p.blockPosition().distSqr(dig[0].pos())) + " blocks away");
            cmd(s, "gamemode creative @a");
            hold(p);
            go(p, s.getLevel(dig[0].level()), dig[0].pos().getX() + 0.5, kind == Kind.DARK ? 40 : kind == Kind.NETHER ? 100 : 160, dig[0].pos().getZ() + 8.5, 180, 30);
            return true;
        });
        until(kind.name + ": the spot is in the ground", 90, (s, p) -> {
            if (dig[0] == null) return true;
            RumorBook.Dig now = book(p).digs().isEmpty() ? null : book(p).digs().getFirst();
            if (now == null) throw new IllegalStateException("no place to dig");
            if (!now.placed()) return false;
            dig[0] = now;
            System.out.println("SELFCHECK info " + kind.name + " spot " + now.pos().toShortString() + " in " + p.level().getBiome(now.pos()).unwrapKey().orElse(null));
            if (kind.biome != null) check(kind.name + ": right biome", p.level().getBiome(now.pos()).is(kind.biome));
            if (kind == Kind.NETHER) check("nether: an open place (" + Math.round(Digs.room(p.level(), now.pos()) * 100) + "% room)", Digs.room(p.level(), now.pos()) > 0.6f);
            BlockPos stand = now.pos().above();
            for (Direction d : Direction.Plane.HORIZONTAL) if (p.level().getBlockState(now.pos().above().relative(d, 2)).isAir() && p.level().getBlockState(now.pos().above().relative(d)).isAir()) { stand = now.pos().above().relative(d, 2); break; }
            double dx = now.pos().getX() - stand.getX(), dz = now.pos().getZ() - stand.getZ();
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            go(p, p.level(), stand.getX() + 0.5, stand.getY() + 0.2, stand.getZ() + 0.5, (float) Math.toDegrees(Math.atan2(-dx, dz)), 45);
            cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
            return true;
        });
        shot(kind.name + "_spot");
        once("brush " + kind.name, (s, p) -> {
            if (dig[0] == null) return true;
            var be = (BrushableBlockEntity) p.level().getBlockEntity(dig[0].pos());
            boolean done = false;
            for (int i = 0; i < 40 && !done; i++) done = be.brush(p.level().getGameTime() + i * 10L, p.level(), p, Direction.UP, new ItemStack(Items.BRUSH));
            check(kind.name + ": can be brushed", done);
            return true;
        });
        until(kind.name + ": dig finished, map used up", 10, (s, p) -> dig[0] == null || book(p).digs().isEmpty() && maps(p) == 0);
        shot(kind.name + "_found");
        once("home", (s, p) -> {
            clean(p);
            go(p, s.overworld(), stage.getX() + 0.5, 221, stage.getZ() + 4.5, 180, 15);
            return true;
        });
        pause(60);
    }

    // ---------- the Stone Glutton ----------
    private static BlockPos room;
    private static ItemStack glut(ServerPlayer p) { return StoneGluttonItem.find(p); }
    private static List<OreStatue> statues(ServerPlayer p) { return p.level().getEntitiesOfClass(OreStatue.class, new AABB(room).inflate(20), x -> true); }
    private static Mob mob(ServerPlayer p, net.minecraft.world.entity.EntityType<? extends Mob> t, int x, int z, EntitySpawnReason why) {
        Mob m = t.spawn(p.level(), room.offset(x, 1, z), why);
        m.setNoAi(true);
        m.setYBodyRot(0);
        return m;
    }
    private static void slay(ServerPlayer p, Mob m) { m.hurtServer(p.level(), p.damageSources().playerAttack(p), 10000); }
    private static void wake(ServerPlayer p, int evolution) {
        glut(p).set(MassRelics.RELIC_DATA.get(), new RelicData(evolution, 1, 0));
        Glutton.set(p, Hunger.NONE);
        glut(p).getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
    }
    private static void camera(net.minecraft.client.CameraType type) { steps.add(new Step("camera", 5, 0, null, () -> Minecraft.getInstance().options.setCameraType(type))); }

    private static void glutton() {
        once("glutton outside", (s, p) -> {
            for (int e = 0; e <= 8; e++) {
                java.util.Map<Ore, Integer> n = new java.util.TreeMap<>();
                for (int i = 0; i < 1000; i++) n.merge(Ore.roll(p.getRandom(), e, false, 0), 1, Integer::sum);
                System.out.println("SELFCHECK info ores at evolution " + e + " per 1000: " + n);
            }
            java.util.Map<Ore, Integer> n = new java.util.TreeMap<>();
            for (int i = 0; i < 1000; i++) n.merge(Ore.roll(p.getRandom(), 8, false, 8), 1, Integer::sum);
            System.out.println("SELFCHECK info ores with 8 extra greedy souls: " + n);
            clean(p);
            cmd(s, "gamemode survival @a");
            cmd(s, "difficulty normal");
            cmd(s, "effect clear @a minecraft:night_vision");
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(MassRelics.LOOSE_TONGUE.get()));
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MassRelics.STONE_GLUTTON.get()));
            p.getInventory().add(new ItemStack(MassRelics.LOOSE_TONGUE.get()));
            wake(p, 0);
            check("glutton: doesn't wake outside", !Glutton.state(p).awake());
            room = new BlockPos(p.getBlockX(), -20, p.getBlockZ());
            for (BlockPos b : BlockPos.betweenClosed(room.offset(-13, -1, -13), room.offset(13, 8, 13))) p.level().setBlock(b, Blocks.DEEPSLATE.defaultBlockState(), 2);
            for (BlockPos b : BlockPos.betweenClosed(room.offset(-12, 1, -12), room.offset(12, 6, 12))) p.level().setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 4.5, 180, 12);
            return true;
        });
        shot("glutton_asleep");
        once("glutton wakes", (s, p) -> {
            cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
            clean(p);
            wake(p, 0);
            check("glutton: wakes in a cave with 2:00 and 6 souls", Glutton.state(p).awake() && Glutton.state(p).need() == 6 && Glutton.state(p).ticks() > 2300);
            glut(p).getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            check("glutton: can't be turned off early", Glutton.state(p).awake());
            net.minecraft.world.entity.EntityType<?>[] t = {EntityTypes.ZOMBIE, EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.SKELETON, EntityTypes.ENDERMAN};
            for (int i = 0; i < 5; i++) mob(p, (net.minecraft.world.entity.EntityType<? extends Mob>) t[i], i * 2 - 4, -2, EntitySpawnReason.NATURAL);
            return true;
        });
        shot("glutton_mobs");
        once("feed", (s, p) -> {
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, new AABB(room).inflate(14))) slay(p, m);
            return true;
        });
        steps.add(new Step("glutton_statues", 18, 0, null, () -> {}));
        steps.add(new Step("glutton_statues", 3, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, "glutton_statues.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }));
        once("statues", (s, p) -> {
            check("glutton: 5 mobs, 5 ore statues, 5 of 6 souls (" + statues(p).stream().map(x -> x.ore() + " x" + x.pieces()).toList() + ")", statues(p).size() == 5 && Glutton.state(p).fed() == 5
                    && statues(p).stream().allMatch(x -> x.ore() == Ore.COAL || x.ore() == Ore.COPPER));
            check("glutton: xp from souls", RelicItem.data(glut(p)).xp() + RelicItem.data(glut(p)).level() * 100 > 100);
            ItemStack relic = p.getMainHandItem().copy();
            OreStatue one = statues(p).getFirst();
            int pieces = one.pieces();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_SWORD));
            one.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            check("glutton: a sword can't mine a statue", one.pieces() == pieces);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            one.tickCount += 20;
            one.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            check("glutton: a pickaxe breaks off ore", one.pieces() == pieces - 1 && !p.level().getEntitiesOfClass(ItemEntity.class, one.getBoundingBox().inflate(3), x -> x.getItem().getItem() == Items.COAL || x.getItem().getItem() == Items.RAW_COPPER).isEmpty());
            p.setItemInHand(InteractionHand.MAIN_HAND, relic);
            slay(p, mob(p, EntityTypes.ZOMBIE, 0, -6, EntitySpawnReason.SPAWNER));
            check("glutton: spawner mobs feed it but are plain stone", statues(p).stream().filter(x -> x.ore() == Ore.STONE).count() == 1);
            check("glutton: rests when it's full", Glutton.state(p).phase() == Hunger.RESTING);
            glut(p).getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            check("glutton: can't wake while resting", !Glutton.state(p).awake());
            return true;
        });
        shot("glutton_rests");
        camera(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        once("third person", (s, p) -> {
            for (OreStatue x : statues(p)) x.discard();
            wake(p, 0);
            return true;
        });
        shot("glutton_third_person");
        camera(net.minecraft.client.CameraType.FIRST_PERSON);
        int[] t = new int[2];
        steps.add(new Step("time inside", 60, 0, (s, p) -> { t[0] = Glutton.state(p).ticks(); return true; }, null));
        once("time outside", (s, p) -> {
            t[0] -= Glutton.state(p).ticks();
            go(p, p.level(), stage.getX() + 0.5, 221, stage.getZ() + 0.5, 180, 12);
            return true;
        });
        steps.add(new Step("time outside", 60, 0, (s, p) -> { t[1] = Glutton.state(p).ticks(); return true; }, null));
        once("time", (s, p) -> {
            t[1] -= Glutton.state(p).ticks();
            check("glutton: twice as fast outside (" + t[0] + " and " + t[1] + ")", t[1] > t[0] * 1.6 && t[1] < t[0] * 2.4);
            go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 4.5, 180, 12);
            // evolution 4 has the venom, the glow, the calling and the stone gaze
            wake(p, 4);
            Mob z = mob(p, EntityTypes.HUSK, 0, 2, EntitySpawnReason.NATURAL), far = mob(p, EntityTypes.CREEPER, 10, -10, EntitySpawnReason.NATURAL);
            far.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            z.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            check("glutton: venom, also on undead", far.hasEffect(net.minecraft.world.effect.MobEffects.POISON) && z.hasEffect(net.minecraft.world.effect.MobEffects.WITHER));
            return true;
        });
        until("glutton: mobs glow", 5, (s, p) -> p.level().getEntitiesOfClass(Mob.class, new AABB(room).inflate(14), m -> m.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING)).size() >= 1);
        until("glutton: a mob close to you turns to stone", 15, (s, p) -> !statues(p).isEmpty());
        until("glutton: it calls mobs", 15, (s, p) -> p.level().getEntitiesOfClass(Mob.class, new AABB(room).inflate(14)).size() >= 2);
        once("living statue", (s, p) -> {
            clean(p);
            cmd(s, "gamemode creative @a");
            for (int i = 0; i < 3; i++) {
                Mob m = mob(p, i == 0 ? EntityTypes.ZOMBIE : i == 1 ? EntityTypes.CREEPER : EntityTypes.SPIDER, i * 2 - 2, -2, EntitySpawnReason.NATURAL);
                LivingStatue.spawn(p.level(), m, 1, i == 0 ? Ore.DIAMOND : i == 1 ? Ore.GOLD : Ore.EMERALD, 4, null);
                m.discard();
            }
            OreStatue.spawn(p.level(), new Vec3(room.getX() + 5.5, room.getY() + 1, room.getZ() - 1.5), 0, EntityTypes.MANNEQUIN, 1, Ore.REDSTONE, 4);
            OreStatue.spawn(p.level(), new Vec3(room.getX() - 4.5, room.getY() + 1, room.getZ() - 1.5), 0, EntityTypes.WITHER_SKELETON, 1, Ore.DEBRIS, 1);
            return true;
        });
        shot("glutton_living");
        for (int row = 0; row < 2; row++) { // statues of mobs with odd models
            int r = row;
            once("odd statues", (s, p) -> {
                for (OreStatue x : statues(p)) x.discard();
                var kinds = r == 0 ? List.of(EntityTypes.WITCH, EntityTypes.ZOMBIE_VILLAGER, EntityTypes.PILLAGER, EntityTypes.DROWNED, EntityTypes.STRAY)
                        : List.of(EntityTypes.SLIME, EntityTypes.CAVE_SPIDER, EntityTypes.SILVERFISH, EntityTypes.BLAZE, EntityTypes.PIGLIN);
                for (int i = 0; i < 5; i++) OreStatue.spawn(p.level(), new Vec3(room.getX() - 3.5 + i * 1.6, room.getY() + 1, room.getZ() + 1), 20, kinds.get(i), 1, i % 2 == 0 ? Ore.COPPER : Ore.GOLD, 4);
                for (LivingStatue x : p.level().getEntitiesOfClass(LivingStatue.class, new AABB(room).inflate(14))) x.snapTo(x.getX(), x.getY(), room.getZ() - 10);
                return true;
            });
            shot("glutton_odd_" + row);
        }
        once("kill a living statue", (s, p) -> {
            LivingStatue l = p.level().getEntitiesOfClass(LivingStatue.class, new AABB(room).inflate(14), x -> x.ore() == Ore.DIAMOND).getFirst();
            slay(p, l);
            int n = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(room).inflate(14), x -> x.getItem().getItem() == Items.DIAMOND).stream().mapToInt(x -> x.getItem().getCount()).sum();
            check("glutton: a living diamond statue drops diamonds (" + n + ")", n >= 4);
            clean(p);
            cmd(s, "gamemode survival @a");
            cmd(s, "effect give @a minecraft:resistance infinite 4 true");
            wake(p, 8);
            for (int i = 0; i < 18; i++) {
                Glutton.set(p, new Hunger(Hunger.AWAKE, 1000, Glutton.state(p).fed(), 16, true));
                slay(p, mob(p, EntityTypes.ZOMBIE, 0, -4, EntitySpawnReason.NATURAL));
            }
            check("glutton: greedy after 16 souls (" + Glutton.state(p).fed() + ", " + Glutton.state(p).ticks() + ")", Glutton.state(p).full() && Glutton.state(p).fed() == 18 && Glutton.state(p).ticks() == 1200);
            glut(p).getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            check("glutton: a full one can be put to sleep", Glutton.state(p).phase() == Hunger.RESTING);
            clean(p);
            wake(p, 2);
            Glutton.set(p, new Hunger(Hunger.AWAKE, 30, 1, 8, false));
            return true;
        });
        until("glutton: time's up, the player is a statue", 8, (s, p) -> !p.isAlive() && statues(p).stream().anyMatch(x -> x.shape().equals("minecraft:mannequin")));
        shot("glutton_death");
        steps.add(new Step("respawn", 80, 0, null, () -> { if (Minecraft.getInstance().player.isDeadOrDying()) Minecraft.getInstance().player.respawn(); }));
        once("after the statue", (s, p) -> {
            check("glutton: relics kept, and it rests", !glut(p).isEmpty() && !LooseTongueItem.find(p).isEmpty() && Glutton.state(p).phase() == Hunger.RESTING);
            return true;
        });
    }

    // ---------- the Great Distraction ----------
    private static int seen;
    private static void show(ServerPlayer p, int evolution) {
        ItemStack relic = new ItemStack(MassRelics.GREAT_DISTRACTION.get());
        relic.set(MassRelics.RELIC_DATA.get(), new RelicData(evolution, 1, 0));
        p.setItemInHand(InteractionHand.MAIN_HAND, relic);
        GreatDistractionItem.ready(p);
        go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 9.5, 180, 18);
        p.setHealth(20);
        relic.getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
    }
    private static List<Mob> audience(ServerPlayer p, int each) {
        List<Mob> all = new ArrayList<>();
        for (var t : List.of(EntityTypes.HUSK, EntityTypes.CREEPER, EntityTypes.SKELETON, EntityTypes.SPIDER, EntityTypes.VINDICATOR, EntityTypes.PIGLIN_BRUTE))
            for (int i = 0; i < each; i++) {
                Mob m = t.spawn(p.level(), room.offset(p.getRandom().nextInt(17) - 8, 1, p.getRandom().nextInt(8) - 10), EntitySpawnReason.EVENT);
                m.setTarget(p);
                all.add(m);
            }
        return all;
    }
    private static List<Mob> mobs(ServerPlayer p) { return p.level().getEntitiesOfClass(Mob.class, new AABB(room).inflate(14), m -> m.isAlive() && !(m instanceof Performer)); }

    private static void theater() {
        once("curtain", (s, p) -> {
            cmd(s, "gamemode survival @a");
            cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
            go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 9.5, 180, 18);
            clean(p);
            p.getInventory().setItem(8, p.getMainHandItem().copy());
            audience(p, 1);
            show(p, 0);
            check("show: the clone is on stage", Performer.of(p) != null && Performer.of(p).distanceTo(p) > 3);
            System.out.println("SELFCHECK info clone " + Performer.of(p).position().subtract(p.position()));
            return true;
        });
        pause(50);
        shot("show_standup");
        once("crowd", (s, p) -> {
            Performer c = Performer.of(p);
            check("show: six mobs watch and nobody attacks (" + c.crowd() + ", health " + p.getHealth() + ")", c.crowd() == 6 && p.getHealth() == 20 && mobs(p).stream().allMatch(m -> m.getTarget() == null));
            c.hurtServer(p.level(), p.damageSources().playerAttack(p), 100);
            check("show: only a warden can hurt the clone", !c.isRemoved());
            glutOrTell(p);
            check("show: no second clone", p.level().getEntitiesOfClass(Performer.class, new AABB(room).inflate(14)).size() == 1);
            return true;
        });
        pause(20);
        shot("show_punchline");
        until("show: ends with a blast", 12, (s, p) -> {
            if (Performer.of(p) != null) { seen = (int) mobs(p).stream().filter(m -> m.distanceTo(Performer.of(p)) < 7).count(); return false; }
            return true;
        });
        once("after the blast", (s, p) -> {
            System.out.println("SELFCHECK info near before " + seen + ", left " + mobs(p).stream().map(m -> m.getType().toShortString() + " " + m.getHealth()).toList());
            check("show: the blast kills or hurts the crowd", seen >= 4 && mobs(p).stream().filter(m -> m.getHealth() < m.getMaxHealth()).count() + 6 - mobs(p).size() >= seen);
            check("show: the player isn't hurt by the blast", p.getHealth() > 0);
            check("show: xp for the crowd (" + RelicItem.data(p.getMainHandItem()) + ")", RelicItem.data(p.getMainHandItem()).xp() + RelicItem.data(p.getMainHandItem()).level() > 1);
            long wait = p.getData(MassRelics.SHOW).ready() - p.level().getGameTime();
            check("show: three minutes until the next (" + wait + ")", wait > 3400 && wait <= 3600);
            p.getMainHandItem().getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            check("show: can't start again yet", Performer.of(p) == null);
            cmd(s, "gamemode creative @a");
            clean(p);
            Mob rude = EntityTypes.HUSK.spawn(p.level(), room.offset(0, 1, 5), EntitySpawnReason.EVENT);
            show(p, 1);
            return true;
        });
        pause(20);
        shot("show_peels");
        once("heckler", (s, p) -> {
            check("show: watched by one", Performer.of(p).crowd() == 1);
            cmd(s, "gamemode survival @a");
            mobs(p).getFirst().hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            return true;
        });
        until("show: before evolution 2 a mob you hit comes after you", 5, (s, p) -> mobs(p).getFirst().getTarget() == p);
        once("dance", (s, p) -> {
            clean(p);
            audience(p, 2);
            show(p, 3);
            return true;
        });
        pause(120);
        shot("show_dance");
        once("vanishing act", (s, p) -> {
            Performer c = Performer.of(p);
            check("show: the crowd dances", c.crowd() >= 11 && c.mood() == Performer.DANCING);
            Vec3 a = c.position(), b = p.position();
            p.getMainHandItem().getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            check("show: swapped places", p.position().distanceTo(a) < 0.5 && c.position().distanceTo(b) < 0.5);
            cmd(s, "gamemode creative @a");
            return true;
        });
        until("show: over", 20, (s, p) -> Performer.of(p) == null);
        once("everything", (s, p) -> {
            clean(p);
            cmd(s, "gamemode creative @a");
            audience(p, 2);
            show(p, 8);
            long ticks = p.getData(MassRelics.SHOW).ends() - p.level().getGameTime();
            check("show: 22 seconds at evolution 8 (" + ticks + ")", ticks == 440);
            check("show: two backup dancers", Performer.of(p).backups().size() == 2);
            return true;
        });
        pause(130);
        shot("show_everything");
        once("tomatoes", (s, p) -> { check("show: tomatoes (" + Performer.of(p).tomatoes() + ")", Performer.of(p).tomatoes() > 2); return true; });
        until("show: an encore", 30, (s, p) -> Performer.of(p) != null && Performer.of(p).act() == 1);
        pause(6);
        steps.add(new Step("show_finale", 2, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, "show_finale.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }));
        once("after the finale", (s, p) -> {
            System.out.println("SELFCHECK info left after three blasts " + mobs(p).size() + ", loot " + p.level().getEntitiesOfClass(ItemEntity.class, new AABB(room).inflate(14)).size());
            check("show: three blasts beat a crowd of 12", mobs(p).size() <= 3);
            return true;
        });
        until("show: the encore ends too", 35, (s, p) -> Performer.of(p) == null);
        once("warden", (s, p) -> {
            clean(p);
            cmd(s, "gamemode survival @a");
            cmd(s, "effect give @a minecraft:resistance infinite 4 true");
            Mob w = EntityTypes.WARDEN.spawn(p.level(), room.offset(0, 1, -9), EntitySpawnReason.EVENT);
            show(p, 4);
            return true;
        });
        until("show: the warden goes for the clone", 5, (s, p) -> mobs(p).getFirst().getTarget() instanceof Performer);
        shot("show_warden");
        until("show: warden show over", 25, (s, p) -> Performer.of(p) == null);
        once("warden after", (s, p) -> {
            float hp = mobs(p).isEmpty() ? 0 : mobs(p).getFirst().getHealth();
            check("show: the player lived through all of it", p.isAlive() && !LooseTongueItem.find(p).isEmpty());
            check("show: the warden is hurt but alive (" + hp + " of 500)", hp > 100 && hp < 460);
            clean(p);
            p.getInventory().setItem(0, ItemStack.EMPTY);
            return true;
        });
    }
    private static void glutOrTell(ServerPlayer p) { p.getMainHandItem().getItem().use(p.level(), p, InteractionHand.MAIN_HAND); }

    // ---------- the Dragon Pepper ----------
    private static BlockPos pond;
    private static double from, top;
    private static ItemStack give(ServerPlayer p, int evolution) {
        ItemStack relic = new ItemStack(MassRelics.DRAGON_PEPPER.get());
        relic.set(MassRelics.RELIC_DATA.get(), new RelicData(evolution, 1, 0));
        p.setItemInHand(InteractionHand.MAIN_HAND, relic);
        p.getCooldowns().removeCooldown(p.getCooldowns().getCooldownGroup(relic));
        return relic;
    }
    private static void key(boolean use, boolean jump) {
        steps.add(new Step("keys", 1, 0, null, () -> {
            Minecraft.getInstance().options.keyUse.setDown(use);
            Minecraft.getInstance().options.keyJump.setDown(jump);
        }));
    }
    private static void snap(String name, int after) {
        pause(after);
        steps.add(new Step(name, 1, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }));
    }
    private static int ices(ServerPlayer p) {
        int n = 0;
        for (BlockPos b : BlockPos.betweenClosed(pond.offset(-4, 0, -90), pond.offset(4, 0, 6))) if (p.level().getBlockState(b).is(MassRelics.SNEEZE_ICE.get())) n++;
        return n;
    }

    /** true: skips the older relics' long checks, for quick rounds while working on a new one */
    private static final boolean ONLY_NEW = false;

    private static void pepper() {
        if (ONLY_NEW) once("room", (s, p) -> {
            room = new BlockPos(p.getBlockX(), -20, p.getBlockZ());
            for (BlockPos b : BlockPos.betweenClosed(room.offset(-13, -1, -13), room.offset(13, 8, 13))) p.level().setBlock(b, Blocks.DEEPSLATE.defaultBlockState(), 2);
            for (BlockPos b : BlockPos.betweenClosed(room.offset(-12, 1, -12), room.offset(12, 6, 12))) p.level().setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            return true;
        });
        once("pond", (s, p) -> {
            cmd(s, "gamemode survival @a");
            cmd(s, "effect clear @a");
            cmd(s, "time set 6000");
            cmd(s, "weather clear");
            if (ONLY_NEW) p.getInventory().setItem(8, p.getMainHandItem().copy());
            pond = new BlockPos(stage.getX() + 40, 220, stage.getZ());
            go(p, p.level(), pond.getX() + 0.5, 230, pond.getZ() + 0.5, 180, 0);
            for (BlockPos b : BlockPos.betweenClosed(pond.offset(-6, -1, -90), pond.offset(6, 0, 70))) {
                boolean water = b.getY() == 220 && Math.abs(b.getX() - pond.getX()) <= 4 && b.getZ() <= pond.getZ() + 4;
                p.level().setBlock(b, water ? Blocks.WATER.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState(), 2);
            }
            go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 7.5, 180, 25);
            give(p, 0);
            p.setHealth(20);
            return true;
        });
        pause(40);
        shot("pepper_hand");
        key(true, false);
        snap("pepper_crank", 8);
        snap("pepper_crank2", 4);
        once("cranking", (s, p) -> { check("pepper: holding the key cranks it", p.isUsingItem() && DragonPepperItem.sniff(p.getMainHandItem()).since() > 0); return true; });
        snap("pepper_choo", 2);
        until("pepper: held too long, it comes out by itself", 4, (s, p) -> !p.isUsingItem() && DragonPepperItem.sniff(p.getMainHandItem()).sneezed() > 0);
        key(false, false);
        once("froze", (s, p) -> {
            check("pepper: the water froze (" + ices(p) + ")", ices(p) > 5);
            check("pepper: pushed back (" + (p.getZ() - pond.getZ()) + ")", p.getZ() > pond.getZ() + 9.5);
            return true;
        });
        shot("pepper_ice");
        camera(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        once("again", (s, p) -> {
            go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 9.5, 180, 0);
            give(p, 4);
            return true;
        });
        pause(20);
        camera(net.minecraft.client.CameraType.FIRST_PERSON);
        steps.add(new Step("side camera", 5, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Entity eye = EntityTypes.ARMOR_STAND.create(mc.level, EntitySpawnReason.LOAD);
            eye.snapTo(mc.player.getX() + 2.1, mc.player.getY() - 0.1, mc.player.getZ() - 1.5, 55, 8);
            eye.setYHeadRot(55);
            ((net.minecraft.world.entity.LivingEntity) eye).yHeadRotO = 55;
            mc.setCameraEntity(eye);
        }));
        key(true, false);
        snap("pepper_nose", 14);
        snap("pepper_nose2", 6);
        key(false, false);
        snap("pepper_sneeze", 2);
        steps.add(new Step("own eyes", 2, 0, null, () -> Minecraft.getInstance().setCameraEntity(Minecraft.getInstance().player)));
        camera(net.minecraft.client.CameraType.FIRST_PERSON);
        pause(40);
        once("up", (s, p) -> {
            go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 9.5, 180, 90);
            top = 0;
            return true;
        });
        pause(20);
        once("up", (s, p) -> { ItemStack r = give(p, 0); Sneeze.choo(p, r, 20); return true; });
        for (int i = 0; i < 6; i++) steps.add(new Step("height", 5, 0, (s, p) -> { top = Math.max(top, p.getY() - 221); return true; }, null));
        pause(30);
        once("height", (s, p) -> {
            check("pepper: sneezing at the ground goes up (" + top + ")", top > 5 && top < 14);
            check("pepper: a hard landing at the start (" + p.getHealth() + ")", p.getHealth() < 20);
            p.setHealth(20);
            top = 0;
            ItemStack r = give(p, 8);
            Sneeze.choo(p, r, 60);
            return true;
        });
        for (int i = 0; i < 10; i++) steps.add(new Step("height", 5, 0, (s, p) -> { top = Math.max(top, p.getY() - 221); return true; }, null));
        until("pepper: down again", 12, (s, p) -> p.onGround());
        once("soft", (s, p) -> {
            check("pepper: much higher at evolution 8 (" + top + ")", top > 20);
            check("pepper: a soft landing (" + p.getHealth() + ")", p.getHealth() == 20);
            return true;
        });
        // gliding
        camera(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        once("fly", (s, p) -> { go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 9.5, 180, 90); return true; });
        pause(20);
        once("fly", (s, p) -> { Sneeze.choo(p, give(p, 6), 50); return true; });
        pause(20);
        once("fly", (s, p) -> { go(p, p.level(), p.getX(), p.getY(), p.getZ(), 180, 5); return true; });
        key(false, true);
        pause(12);
        once("fly", (s, p) -> { from = p.getZ(); top = p.getY(); check("pepper: wings out", p.getData(MassRelics.WINGS) == 2); return true; });
        snap("pepper_wings", 5);
        pause(25);
        once("fly", (s, p) -> {
            check("pepper: glides (" + (from - p.getZ()) + " ahead, " + (top - p.getY()) + " down)", from - p.getZ() > 15 && top - p.getY() < 12);
            return true;
        });
        key(false, false);
        camera(net.minecraft.client.CameraType.FIRST_PERSON);
        // boats
        once("boat", (s, p) -> {
            p.stopRiding();
            for (BlockPos b : BlockPos.betweenClosed(pond.offset(-4, 0, -90), pond.offset(4, 0, 4))) p.level().setBlock(b, Blocks.WATER.defaultBlockState(), 2);
            go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 6.5, 180, 12);
            Entity boat = EntityTypes.OAK_BOAT.create(p.level(), EntitySpawnReason.EVENT);
            boat.snapTo(pond.getX() + 0.5, 221, pond.getZ() + 1.5, 180, 0);
            p.level().addFreshEntity(boat);
            p.startRiding(boat);
            give(p, 2);
            return true;
        });
        pause(40);
        once("boat", (s, p) -> {
            check("pepper: in a boat", p.getControlledVehicle() != null);
            from = p.getZ();
            Sneeze.choo(p, p.getMainHandItem(), 30);
            return true;
        });
        snap("pepper_boat", 14);
        pause(30);
        once("boat", (s, p) -> {
            check("pepper: the boat flies over its own ice (" + (from - p.getZ()) + " blocks, " + ices(p) + " ice, y " + p.getVehicle().getY() + ")", from - p.getZ() > 25 && ices(p) > 80 && p.getVehicle().getY() > 220.9);
            check("pepper: still fast (level " + RelicItem.data(p.getMainHandItem()) + ")", from - p.getZ() > 40);
            Entity boat = p.getVehicle();
            p.stopRiding();
            boat.discard();
            return true;
        });
        // mobs, back in the cave room
        once("mobs", (s, p) -> {
            cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
            cmd(s, "difficulty normal");
            go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 6.5, 180, 8);
            return true;
        });
        pause(30);
        once("mobs", (s, p) -> {
            clean(p);
            p.setHealth(20);
            int i = 0;
            for (var t : List.of(EntityTypes.HUSK, EntityTypes.CREEPER, EntityTypes.SKELETON, EntityTypes.SPIDER)) t.spawn(p.level(), room.offset(i++ * 2 - 3, 1, 1), EntitySpawnReason.EVENT).setTarget(p);
            for (Mob m : mobs(p)) { m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100); m.setHealth(100); }
            Sneeze.choo(p, give(p, 5), 45);
            check("pepper: all four frozen", mobs(p).stream().filter(m -> IceShell.of(m) != null).count() == 4);
            check("pepper: xp", RelicItem.data(p.getMainHandItem()).xp() > 0);
            return true;
        });
        snap("pepper_frozen", 12);
        once("shatter", (s, p) -> {
            check("pepper: frozen mobs do nothing", p.getHealth() == 20);
            Mob husk = mobs(p).stream().filter(m -> m.getType() == EntityTypes.HUSK).findFirst().orElseThrow();
            float other = (float) mobs(p).stream().filter(m -> m != husk).mapToDouble(Mob::getHealth).sum(), was = husk.getHealth();
            husk.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            float now = (float) mobs(p).stream().filter(m -> m != husk).mapToDouble(Mob::getHealth).sum();
            check("pepper: a hit shatters it (" + was + " to " + husk.getHealth() + ", the others " + other + " to " + now + ")", IceShell.of(husk) == null && husk.getHealth() < was - 5 && now < other);
            top = husk.getHealth();
            cmd(s, "gamemode creative @a");
            return true;
        });
        until("pepper: thawed", 12, (s, p) -> mobs(p).stream().allMatch(m -> IceShell.of(m) == null));
        once("storm", (s, p) -> {
            check("pepper: thawed mobs can move again", mobs(p).stream().allMatch(m -> m.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0));
            clean(p);
            go(p, p.level(), room.getX() + 0.5, room.getY() + 1, room.getZ() + 9.5, 180, 8);
            for (int i = 0; i < 5; i++) {
                Mob m = EntityTypes.HUSK.spawn(p.level(), room.offset(i * 2 - 4, 1, -1), EntitySpawnReason.EVENT);
                m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(140);
                m.setHealth(140);
            }
            Sneeze.choo(p, give(p, 8), 60);
            check("pepper: the dragon sneeze freezes everything ahead", mobs(p).stream().allMatch(m -> IceShell.of(m) != null));
            top = mobs(p).stream().mapToDouble(Mob::getHealth).sum();
            return true;
        });
        snap("pepper_dragon", 6);
        pause(60);
        once("blizzard", (s, p) -> {
            double now = mobs(p).stream().mapToDouble(Mob::getHealth).sum();
            check("pepper: the blizzard keeps hurting (" + top + " to " + now + ")", now < top - 5);
            clean(p);
            go(p, p.level(), pond.getX() + 0.5, 221, pond.getZ() + 9.5, 180, 25);
            return true;
        });
        until("pepper: the ice melts again", 40, (s, p) -> ices(p) == 0);
        once("done", (s, p) -> { p.getInventory().setItem(p.getInventory().getSelectedSlot(), ItemStack.EMPTY); return true; });
    }

    // ---------- the Earth Mirror ----------
    private static BlockPos base; // the lowest corner of the chunk, one above the floor
    private static void reflect(ServerPlayer p, int evolution) {
        ItemStack relic = EarthMirrorItem.find(p);
        if (relic.isEmpty()) p.getInventory().setItem(7, relic = new ItemStack(MassRelics.EARTH_MIRROR.get()));
        EarthMirrorItem.find(p).set(MassRelics.RELIC_DATA.get(), new RelicData(evolution, 1, 0));
    }
    private static void place(ServerPlayer p, ItemStack stack, int x, int y, int z) {
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos on = base.offset(x, y - 1, z);
        p.gameMode.useItemOn(p, p.level(), stack, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false));
    }
    private static net.minecraft.world.level.block.state.BlockState block(ServerPlayer p, int x, int y, int z) { return p.level().getBlockState(base.offset(x, y, z)); }
    private static int have(ServerPlayer p, net.minecraft.world.item.Item i) {
        int n = 0;
        for (int k = 0; k < p.getInventory().getContainerSize(); k++) if (p.getInventory().getItem(k).is(i)) n += p.getInventory().getItem(k).getCount();
        return n;
    }

    private static void mirror() {
        once("garden", (s, p) -> {
            cmd(s, "gamemode survival @a");
            cmd(s, "effect clear @a");
            cmd(s, "time set 6000");
            if (ONLY_NEW) p.getInventory().setItem(8, p.getMainHandItem().copy());
            for (int i = 0; i < 8; i++) {
                if (p.getInventory().getItem(i).getItem() instanceof LooseTongueItem) p.getInventory().setItem(20, p.getInventory().getItem(i).copy()); // still needed later
                p.getInventory().setItem(i, ItemStack.EMPTY);
            }
            base = new BlockPos((stage.getX() - 60 >> 4) * 16, 221, (stage.getZ() >> 4) * 16);
            go(p, p.level(), base.getX() + 8, 230, base.getZ() + 8, 180, 0);
            for (BlockPos b : BlockPos.betweenClosed(base.offset(-20, -2, -20), base.offset(35, -1, 35))) p.level().setBlock(b, (b.getY() == 220 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
            go(p, p.level(), base.getX() + 8, 221, base.getZ() + 14.5, 180, 22);
            p.setHealth(20);
            reflect(p, 0);
            p.setItemInHand(InteractionHand.MAIN_HAND, EarthMirrorItem.find(p).copy());
            p.getInventory().setItem(7, ItemStack.EMPTY);
            p.getMainHandItem().getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            return true;
        });
        shot("mirror_hand");
        once("place", (s, p) -> {
            check("mirror: on, left to right", p.getData(MassRelics.MIRROR).on() && p.getData(MassRelics.MIRROR).mode() == 0);
            p.getInventory().setItem(7, p.getMainHandItem().copy());
            place(p, new ItemStack(Items.OAK_STAIRS, 3), 2, 0, 8);
            return true;
        });
        pause(5);
        once("stairs", (s, p) -> {
            var a = block(p, 2, 0, 8);
            check("mirror: stairs on both sides, two used (" + have(p, Items.OAK_STAIRS) + ")", a.is(Blocks.OAK_STAIRS) && block(p, 13, 0, 8) == a.mirror(net.minecraft.world.level.block.Mirror.FRONT_BACK) && have(p, Items.OAK_STAIRS) == 1);
            place(p, p.getMainHandItem(), 3, 0, 8);
            return true;
        });
        pause(5);
        once("last one", (s, p) -> {
            check("mirror: with one left only yours is placed", block(p, 3, 0, 8).is(Blocks.OAK_STAIRS) && block(p, 12, 0, 8).isAir() && have(p, Items.OAK_STAIRS) == 0);
            place(p, new ItemStack(Items.OAK_DOOR, 2), 5, 0, 6);
            return true;
        });
        pause(5);
        once("door", (s, p) -> {
            check("mirror: a whole door", block(p, 10, 0, 6).is(Blocks.OAK_DOOR) && block(p, 10, 1, 6).is(Blocks.OAK_DOOR) && have(p, Items.OAK_DOOR) == 0
                    && block(p, 10, 0, 6).getValue(net.minecraft.world.level.block.DoorBlock.HINGE) != block(p, 5, 0, 6).getValue(net.minecraft.world.level.block.DoorBlock.HINGE));
            ItemStack full = new ItemStack(Items.SHULKER_BOX);
            full.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND_BLOCK, 64))));
            p.getInventory().setItem(3, full.copy());
            place(p, full, 6, 0, 3);
            return true;
        });
        pause(5);
        once("no duping", (s, p) -> {
            check("mirror: a full shulker box is never copied or used up", block(p, 6, 0, 3).is(Blocks.SHULKER_BOX) && block(p, 9, 0, 3).isAir() && have(p, Items.SHULKER_BOX) == 1);
            p.getInventory().setItem(3, ItemStack.EMPTY);
            p.level().removeBlock(base.offset(6, 0, 3), false);
            reflect(p, 1);
            EarthMirror.action(p, EarthMirror.MODE, 2, "");
            check("mirror: four corners is still locked", p.getData(MassRelics.MIRROR).mode() == 0);
            reflect(p, 3);
            EarthMirror.action(p, EarthMirror.MODE, 2, "");
            place(p, new ItemStack(Items.STONE_BRICKS, 40), 4, 0, 5);
            return true;
        });
        pause(5);
        for (int i = 1; i < 4; i++) {
            int y = i;
            once("tower", (s, p) -> { place(p, p.getMainHandItem(), 4, y, 5); return true; });
            pause(3);
        }
        steps.add(new Step("aim", 2, 0, null, () -> {}));
        once("corners", (s, p) -> {
            boolean all = true;
            for (int y = 0; y < 4; y++) all &= block(p, 4, y, 5).is(Blocks.STONE_BRICKS) && block(p, 11, y, 5).is(Blocks.STONE_BRICKS) && block(p, 4, y, 10).is(Blocks.STONE_BRICKS) && block(p, 11, y, 10).is(Blocks.STONE_BRICKS);
            check("mirror: four towers at once, 16 used (" + have(p, Items.STONE_BRICKS) + ")", all && have(p, Items.STONE_BRICKS) == 24);
            go(p, p.level(), base.getX() + 8, 221, base.getZ() + 14.5, 160, 30);
            return true;
        });
        shot("mirror_corners");
        once("break", (s, p) -> {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            p.gameMode.destroyBlock(base.offset(4, 3, 5));
            return true;
        });
        pause(10);
        once("break", (s, p) -> {
            int n = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(base.offset(4, 2, 5)).inflate(4), x -> x.getItem().is(Items.STONE_BRICKS)).stream().mapToInt(x -> x.getItem().getCount()).sum();
            check("mirror: breaking one breaks all four and gives four (" + n + ")", block(p, 11, 3, 5).isAir() && block(p, 4, 3, 10).isAir() && block(p, 11, 3, 10).isAir() && n + have(p, Items.STONE_BRICKS) >= 28 - (have(p, Items.STONE_BRICKS) == 0 ? 24 : 0));
            clean(p);
            // the reflection
            reflect(p, 4);
            p.getInventory().setItem(0, new ItemStack(Items.STONE_BRICKS, 40));
            EarthMirror.toggle(p, 4);
            p.setData(MassRelics.MIRROR, p.getData(MassRelics.MIRROR).area(java.util.Optional.of(base.offset(6, 0, 1)), java.util.Optional.of(base.offset(9, 2, 3))));
            EarthMirror.action(p, EarthMirror.WORK, Job.FILL, "minecraft:stone_bricks");
            go(p, p.level(), base.getX() + 3.5, 221, base.getZ() - 3.5, -42, 0);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_BRICKS, 40));
            return true;
        });
        snap("mirror_reflection", 90);
        until("mirror: the reflection fills 4 x 3 x 3 with 36 blocks", 25, (s, p) -> {
            for (BlockPos b : BlockPos.betweenClosed(base.offset(6, 0, 1), base.offset(9, 2, 3))) if (!p.level().getBlockState(b).is(Blocks.STONE_BRICKS)) return false;
            return have(p, Items.STONE_BRICKS) == 4;
        });
        until("mirror: and goes home", 5, (s, p) -> !p.getData(MassRelics.JOB).active() && p.level().getEntitiesOfClass(Reflection.class, new AABB(base).inflate(40)).isEmpty());
        once("remember", (s, p) -> {
            // evolution 8: a chest, memory and three of them
            reflect(p, 8);
            p.level().setBlock(base.offset(7, 3, 2), Blocks.TORCH.defaultBlockState(), 3);
            p.level().setBlock(base.offset(8, 3, 2), Blocks.OAK_STAIRS.defaultBlockState(), 3);
            EarthMirror.action(p, EarthMirror.NO_AREA, 0, "");
            p.setData(MassRelics.MIRROR, p.getData(MassRelics.MIRROR).area(java.util.Optional.of(base.offset(6, 0, 1)), java.util.Optional.of(base.offset(9, 3, 3))));
            EarthMirror.action(p, EarthMirror.SAVE, 0, "");
            check("mirror: remembers 38 blocks", p.getData(MassRelics.BLUEPRINTS).size() == 1 && p.getData(MassRelics.BLUEPRINTS).getFirst().blocks().size() == 38);
            return true;
        });
        shot("mirror_menu");
        steps.add(new Step("close", 5, 0, null, () -> Minecraft.getInstance().gui.setScreen(null)));
        once("build", (s, p) -> {
            p.level().setBlock(base.offset(3, 0, 2), Blocks.CHEST.defaultBlockState(), 3);
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) p.level().getBlockEntity(base.offset(3, 0, 2));
            chest.setItem(0, new ItemStack(Items.STONE_BRICKS, 40));
            chest.setItem(1, new ItemStack(Items.TORCH, 1));
            p.getInventory().setItem(1, new ItemStack(Items.OAK_STAIRS, 1));
            EarthMirror.action(p, EarthMirror.BUILD, 0, "");
            check("mirror: asks where to build", p.getData(MassRelics.MIRROR).picking() == 3);
            // on the grass two chunks' width to the west, turned a quarter
            p.setItemInHand(InteractionHand.MAIN_HAND, EarthMirrorItem.find(p).copy());
            p.getInventory().setItem(7, ItemStack.EMPTY);
            go(p, p.level(), base.getX() + 1.5, 221, base.getZ() + 3.5, 90, 14);
            return true;
        });
        shot("mirror_spot");
        once("build", (s, p) -> { p.getMainHandItem().getItem().use(p.level(), p, InteractionHand.MAIN_HAND); check("mirror: building", p.getData(MassRelics.JOB).type() == Job.BUILD); return true; });
        snap("mirror_three", 24);
        until("mirror: built again, from the chest and the inventory", 25, (s, p) -> !p.getData(MassRelics.JOB).active());
        once("built", (s, p) -> {
            int bricks = 0, torches = 0, stairs = 0;
            for (BlockPos b : BlockPos.betweenClosed(base.offset(-14, 0, -6), base.offset(1, 5, 12))) {
                var x = p.level().getBlockState(b);
                if (x.is(Blocks.STONE_BRICKS)) bricks++;
                if (x.is(Blocks.TORCH)) torches++;
                if (x.is(Blocks.OAK_STAIRS)) stairs++;
            }
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) p.level().getBlockEntity(base.offset(3, 0, 2));
            int left = chest.getItem(0).getCount() + have(p, Items.STONE_BRICKS);
            check("mirror: the copy is complete and paid for (" + bricks + ", " + torches + ", " + stairs + ", bricks left " + left + ")", bricks == 36 && torches == 1 && stairs == 1 && have(p, Items.OAK_STAIRS) == 0 && chest.getItem(1).isEmpty());
            // clear it again: everything comes back
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            reflect(p, 8);
            for (int i = 0; i < 7; i++) p.getInventory().setItem(i, ItemStack.EMPTY);
            p.setData(MassRelics.MIRROR, p.getData(MassRelics.MIRROR).area(java.util.Optional.of(base.offset(6, 0, 1)), java.util.Optional.of(base.offset(9, 3, 3))));
            EarthMirror.action(p, EarthMirror.WORK, Job.CLEAR, "");
            return true;
        });
        until("mirror: cleared", 20, (s, p) -> !p.getData(MassRelics.JOB).active());
        once("cleared", (s, p) -> {
            check("mirror: what it digs up goes to your inventory (" + have(p, Items.STONE_BRICKS) + ")", have(p, Items.STONE_BRICKS) == 36 && block(p, 7, 1, 2).isAir());
            // flatten: a bump and a hole
            for (BlockPos b : BlockPos.betweenClosed(base.offset(6, 0, 1), base.offset(7, 1, 2))) p.level().setBlock(b, Blocks.DIRT.defaultBlockState(), 3);
            for (BlockPos b : BlockPos.betweenClosed(base.offset(8, -1, 3), base.offset(9, -1, 4))) p.level().setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            p.setData(MassRelics.MIRROR, p.getData(MassRelics.MIRROR).area(java.util.Optional.of(base.offset(6, -1, 1)), java.util.Optional.of(base.offset(9, -1, 4))));
            EarthMirror.action(p, EarthMirror.WORK, Job.FLATTEN, "");
            return true;
        });
        until("mirror: flattened", 20, (s, p) -> !p.getData(MassRelics.JOB).active());
        once("flat", (s, p) -> {
            check("mirror: the bump is gone and the hole is filled (dirt left " + have(p, Items.DIRT) + ")", block(p, 6, 0, 1).isAir() && block(p, 7, 1, 2).isAir() && block(p, 8, -1, 3).is(Blocks.DIRT) && have(p, Items.DIRT) == 4);
            for (int i = 0; i < 8; i++) p.getInventory().setItem(i, ItemStack.EMPTY);
            return true;
        });
    }

    // ---------- the script ----------
    private static void script() {
        once("day", (s, p) -> {
            check("no Hector by day", hectors(p).isEmpty());
            cmd(s, "gamemode survival @a");
            cmd(s, "weather clear");
            cmd(s, "effect give @a minecraft:resistance infinite 4 true");
            cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
            cmd(s, "time set 14000");
            return true;
        });
        until("Hector came at night", 60, (s, p) -> hectors(p).size() == 1);
        once("meet him", (s, p) -> {
            Hector h = hectors(p).getFirst();
            double a = Math.toRadians(h.getYRot());
            go(p, p.level(), h.getX() - Math.sin(a) * 2.5, h.getY(), h.getZ() + Math.cos(a) * 2.5, h.getYRot() + 180, 5);
            h.hurtServer(p.level(), p.damageSources().playerAttack(p), 1000);
            check("can't be killed", h.isAlive());
            h.sell(p, Relics.ALL.getFirst().id());
            check("no gold, no relic", relics(p) == 0);
            p.getInventory().add(new ItemStack(Items.GOLD_INGOT, 40));
            h.sell(p, Relics.ALL.getFirst().id());
            h.sell(p, Relics.ALL.getFirst().id());
            check("bought once for 32 gold", relics(p) == 1 && Hector.gold(p.getInventory()) == 8);
            RelicItem.gainXp(p, LooseTongueItem.find(p), 300);
            oldCopy = LooseTongueItem.find(p).copy();
            LooseTongueItem.find(p).setCount(0);
            h.interact(p, InteractionHand.MAIN_HAND, h.position());
            return true;
        });
        shot("lost_relic");
        once("lost relic", (s, p) -> {
            hectors(p).getFirst().sell(p, Relics.ALL.getFirst().id());
            ItemStack back = LooseTongueItem.find(p);
            check("a lost relic comes back free with its levels", relics(p) == 1 && Hector.gold(p.getInventory()) == 8 && RelicItem.data(back).equals(RelicItem.data(oldCopy)) && RelicItem.data(back).evolution() == 1);
            p.getInventory().add(oldCopy.copy());
            return true;
        });
        until("the old copy crumbles", 10, (s, p) -> relics(p) == 1);

        once("villager", (s, p) -> {
            stage(p);
            evolve(p, 0);
            villager = EntityTypes.VILLAGER.spawn(p.level(), stage.offset(2, 1, 1), EntitySpawnReason.COMMAND);
            villager.setNoAi(true);
            Villager other = EntityTypes.VILLAGER.spawn(p.level(), stage.offset(-2, 1, 1), EntitySpawnReason.COMMAND);
            other.setNoAi(true);
            RumorShop.open(p, villager);
            RumorShop.open(p, other);
            List<RumorBook.Offer> one = book(p).offers(villager.getUUID()), two = book(p).offers(other.getUUID());
            check("each villager has their own 2 to 4 rumors, all normal", !one.equals(two) && one.size() >= 2 && one.size() <= 4 && two.size() >= 2 && two.size() <= 4 && one.stream().allMatch(o -> o.kind() == Kind.NORMAL));
            RumorShop.open(p, villager);
            check("a villager keeps their rumors all day", book(p).offers(villager.getUUID()).equals(one));
            p.getInventory().add(new ItemStack(Items.EMERALD, 64));
            RumorShop.buy(p, villager.getId(), 0);
            RumorShop.buy(p, villager.getId(), 0);
            for (int i = 0; i < 4; i++) RumorShop.buy(p, other.getId(), i);
            check("2 deals a day over all villagers, 5 emeralds each", maps(p) == 2 && Hector.count(p.getInventory(), Items.EMERALD) == 54);
            RumorBook.CODEC.codec().encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, book(p)).flatMap(t -> RumorBook.CODEC.codec().parse(net.minecraft.nbt.NbtOps.INSTANCE, t))
                    .ifSuccess(b -> check("rumors are saved with the world", b.equals(book(p)))).ifError(e -> check("rumors are saved: " + e.message(), false));
            evolve(p, 8);
            p.setData(MassRelics.RUMORS, RumorBook.EMPTY);
            int[] kinds = new int[5];
            long slowest = 0;
            for (int day = 0; day < 20; day++) {
                p.setData(MassRelics.RUMORS, book(p).newDay(-1));
                long t = System.nanoTime();
                RumorShop.open(p, villager);
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1_000_000);
                for (RumorBook.Offer o : book(p).offers(villager.getUUID())) kinds[o.kind().ordinal()]++;
            }
            System.out.println("SELFCHECK info slowest shop: " + slowest + " ms");
            check("evolution 8 hears every kind of rumor " + java.util.Arrays.toString(kinds), kinds[0] > 20 && kinds[1] > 0 && kinds[2] > 0 && kinds[3] + kinds[4] > 0);
            // one of each for the picture
            List<RumorBook.Offer> show = new ArrayList<>();
            for (Kind k : Kind.values()) { RumorBook.Offer o = RumorShop.offer(p, new RelicData(8, 1, 0), k); if (o != null) show.add(o); }
            com.massrelics.net.Packets.openRumors(p, villager.getId(), show.subList(Math.max(0, show.size() - 4), show.size()), 5);
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).get(MassRelics.DIG_ID.get()) != null) p.getInventory().setItem(i, ItemStack.EMPTY);
            return true;
        });
        shot("rumors");
        once("400 digs", (s, p) -> {
            clean(p);
            BlockPos pos = stage.offset(0, 0, -2);
            int[] won = new int[9];
            for (int e : new int[]{0, 2, 8}) {
                int undead = 0, chests = 0, wins = 0;
                boolean right = true;
                for (int i = 0; i < 200; i++) {
                    Digs.Found f = Digs.payOut(p, new RelicData(e, 1, 0), pos, Kind.NORMAL, i % 3);
                    int there = p.level().getEntities(MassRelics.LOOT_CHEST.get(), new AABB(pos).inflate(6), c -> true).size();
                    right &= there == f.chests() && f.treasure() == (e == 0 ? !p.level().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6)).isEmpty() : there > 0);
                    if (f.treasure()) wins++;
                    if (f.undead()) undead++;
                    chests += f.chests();
                    clean(p);
                }
                System.out.println("SELFCHECK info evolution " + e + ": " + wins / 2 + "% true, " + undead / 2 + "% undead, " + chests + " chests");
                check("evolution " + e + " digs", right && (e == 0 ? undead == 0 && chests == 0 && wins > 55 && wins < 105 : undead > 28 && undead < 75) && (e != 2 || chests == wins) && (e != 8 || chests > wins * 1.2));
            }
            for (Kind k : new Kind[]{Kind.SPECIAL, Kind.NETHER, Kind.PALE, Kind.DARK}) {
                int boss = 0, chest = 0, nothing = 0, undead = 0;
                for (int i = 0; i < 100; i++) {
                    Digs.Found f = Digs.payOut(p, new RelicData(5, 1, 0), pos, k, 1);
                    if (f.boss()) boss++; else if (f.treasure()) chest++; else nothing++;
                    if (f.undead()) undead++;
                    clean(p);
                }
                check(k.name + ": " + chest + " chests, " + boss + " bosses, " + nothing + " empty", undead == 0 && chest > 40 && (k.guarded() ? nothing == 0 && boss > 15 : boss == 0 && nothing > 15));
            }
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(MassRelics.LOOSE_TONGUE.get()));
            int lies = 0;
            for (int i = 0; i < 12; i++) {
                evolve(p, 6);
                if (!Digs.finish(p, new RumorBook.Dig(i, p.level().dimension(), pos, true, 2, Kind.PALE, 28)).treasure()) lies++;
                clean(p);
            }
            check("evolution 6 gives the emeralds back (" + lies + " lies)", Hector.count(p.getInventory(), Items.EMERALD) == lies * 28);
            return true;
        });
        pause(260); // lets the chat fade for the picture
        once("five chests", (s, p) -> {
            clean(p);
            go(p, p.level(), stage.getX() + 0.5, 221, stage.getZ() + 1.8, 180, 25);
            LootChest.Look[] looks = LootChest.Look.values();
            for (int i = 0; i < 5; i++)
                LootChest.spawn(p.level(), new Vec3(stage.getX() - 1.5 + i, 221, stage.getZ() - 0.6), 0, looks[i], List.of(new ItemStack(Items.DIAMOND), new ItemStack(Items.EMERALD, 9), new ItemStack(Items.GOLD_INGOT, 7), new ItemStack(Items.GOLDEN_APPLE)));
            return true;
        });
        shot("chests");
        steps.add(new Step("open them", 24, 0, (s, p) -> {
            for (LootChest c : p.level().getEntities(MassRelics.LOOT_CHEST.get(), new AABB(stage).inflate(8), c -> true)) c.interact(p, InteractionHand.MAIN_HAND, c.position());
            return true;
        }, null));
        steps.add(new Step("chests_open", 3, 0, null, () -> {
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, "chests_open.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }));
        until("the chests are empty and gone", 6, (s, p) -> p.level().getEntities(MassRelics.LOOT_CHEST.get(), new AABB(stage).inflate(8), c -> true).isEmpty());
        once("bosses", (s, p) -> {
            clean(p);
            cmd(s, "gamemode creative @a");
            for (Kind k : new Kind[]{Kind.SPECIAL, Kind.NETHER})
                for (int i = 0; i < 60; i++) {
                    BlockPos at = stage.offset(k == Kind.SPECIAL ? -1 : 1, 0, -2);
                    if (Digs.payOut(p, new RelicData(4, 1, 0), at, k, 1).boss()) break;
                    for (LootChest c : p.level().getEntities(MassRelics.LOOT_CHEST.get(), new AABB(at).inflate(3), c -> true)) c.discard();
                }
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, new AABB(stage).inflate(8))) m.setNoAi(true);
            return true;
        });
        shot("bosses");
        once("kill the bosses", (s, p) -> {
            List<Mob> mobs = p.level().getEntitiesOfClass(Mob.class, new AABB(stage).inflate(8), m -> m.hasData(MassRelics.BOSS_LOOT));
            check("two bosses with loot", mobs.size() == 2 && mobs.stream().noneMatch(m -> m.getData(MassRelics.BOSS_LOOT).isEmpty()));
            int before = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(stage).inflate(8)).size();
            for (Mob m : mobs) m.hurtServer(p.level(), p.damageSources().playerAttack(p), 10000);
            check("bosses drop their loot", p.level().getEntitiesOfClass(ItemEntity.class, new AABB(stage).inflate(8)).size() - before >= 4);
            clean(p);
            return true;
        });
        if (!ONLY_NEW) {
            trip(Kind.NORMAL);
            trip(Kind.NETHER);
            trip(Kind.PALE);
            trip(Kind.DARK);
            glutton();
            theater();
            pepper();
        }
        mirror();
        once("die", (s, p) -> {
            cmd(s, "clear @a massrelics:stone_glutton");
            cmd(s, "clear @a massrelics:great_distraction");
            cmd(s, "clear @a massrelics:dragon_pepper");
            cmd(s, "clear @a massrelics:earth_mirror");
            evolve(p, 3);
            cmd(s, "gamemode survival @a");
            cmd(s, "kill @a");
            return true;
        });
        pause(40);
        steps.add(new Step("respawn", 80, 0, null, () -> { if (Minecraft.getInstance().player.isDeadOrDying()) Minecraft.getInstance().player.respawn(); }));
        once("after dying", (s, p) -> {
            check("relic kept after dying, with its evolutions", relics(p) == 1 && RelicItem.data(LooseTongueItem.find(p)).evolution() == 3);
            cmd(s, "time set 1000");
            return true;
        });
        until("Hector is gone after sunrise", 20, (s, p) -> hectors(p).isEmpty());
    }
}
