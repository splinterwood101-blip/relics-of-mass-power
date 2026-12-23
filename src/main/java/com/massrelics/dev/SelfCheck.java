package com.massrelics.dev;

import com.massrelics.MassRelics;
import com.massrelics.hector.Hector;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import com.massrelics.relic.Relics;
import com.massrelics.tongue.LooseTongueItem;
import com.massrelics.tongue.RumorBook;
import com.massrelics.tongue.RumorShop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** GitHub's in-game test: plays through a night with Hector and takes pictures. Not in the released .jar. */
public final class SelfCheck {
    private static int wait = 100, step;
    private static final AtomicBoolean busy = new AtomicBoolean();

    public static void start() { NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick()); }

    private static void check(String what, boolean ok) { System.out.println("SELFCHECK " + (ok ? "pass" : "FAIL") + " " + what); }

    private static List<? extends Hector> hectors(ServerPlayer p) {
        return p.level().getEntities(MassRelics.HECTOR.get(), new AABB(p.blockPosition()).inflate(100), h -> true);
    }
    private static int relics(ServerPlayer p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).getItem() instanceof RelicItem) n++;
        return n;
    }
    private static net.minecraft.world.entity.npc.villager.Villager villager;
    private static RumorBook book(ServerPlayer p) { return p.getData(MassRelics.RUMORS); }
    private static int maps(ServerPlayer p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).get(MassRelics.DIG_ID.get()) != null) n++;
        return n;
    }
    private static void cmd(MinecraftServer s, String c) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c); }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || busy.get() || --wait > 0) return;
        int now = step++;
        wait = 40;
        switch (now) {
            case 3, 5, 7, 9, 11, 14, 16, 21 -> Screenshot.grab(mc.gameDirectory, "check_" + now + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            case 19 -> { if (mc.player.isDeadOrDying()) mc.player.respawn(); }
            case 22 -> { System.out.println("SELFCHECK done"); mc.stop(); }
            default -> {
                busy.set(true);
                server.execute(() -> {
                    try { server(server, server.getPlayerList().getPlayers().getFirst(), now); }
                    catch (Throwable t) { t.printStackTrace(); check("step " + now + " crashed: " + t, false); }
                    busy.set(false);
                });
            }
        }
        if (now == 0 || now == 10 || now == 20) wait = 120;
    }

    private static void server(MinecraftServer s, ServerPlayer p, int now) {
        switch (now) {
            case 0 -> {
                check("no Hector by day", hectors(p).isEmpty());
                cmd(s, "gamemode survival @a");
                cmd(s, "weather clear");
                cmd(s, "time set 14000");
            }
            case 1 -> {
                check("Hector came at night (" + hectors(p).size() + ")", hectors(p).size() == 1);
                if (hectors(p).isEmpty()) return;
                Hector h = hectors(p).getFirst();
                check("near the spawn point", h.home != null && Math.sqrt(h.blockPosition().distSqr(h.home)) < 24);
                cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
                cmd(s, "effect give @a minecraft:resistance infinite 4 true");
                double a = Math.toRadians(h.getYRot());
                p.teleportTo(p.level(), h.getX() - Math.sin(a) * 3.2, h.getY(), h.getZ() + Math.cos(a) * 3.2, java.util.Set.of(), h.getYRot() + 180, 5, true);
            }
            case 2 -> {
                Hector h = hectors(p).getFirst();
                Zombie z = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(p.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                check("mobs can't target him", !z.canAttack(h));
                h.hurtServer(p.level(), p.damageSources().playerAttack(p), 1000);
                h.hurtServer(p.level(), p.damageSources().lava(), 1000);
                check("can't be killed", h.isAlive() && h.getHealth() == h.getMaxHealth());
            }
            case 4 -> {
                Hector h = hectors(p).getFirst();
                h.sell(p, Relics.ALL.getFirst().id());
                check("no gold, no relic", relics(p) == 0);
                p.getInventory().add(new ItemStack(Items.GOLD_INGOT, 40));
                h.interact(p, InteractionHand.MAIN_HAND, h.position());
            }
            case 6 -> {
                Hector h = hectors(p).getFirst();
                h.sell(p, Relics.ALL.getFirst().id());
                check("bought for 32 gold", relics(p) == 1 && Hector.gold(p.getInventory()) == 8);
                p.getInventory().add(new ItemStack(Items.GOLD_INGOT, 40));
                h.sell(p, Relics.ALL.getFirst().id());
                check("can't buy it twice", relics(p) == 1 && Hector.gold(p.getInventory()) == 48);
            }
            case 8 -> {
                villager = net.minecraft.world.entity.EntityTypes.VILLAGER.spawn(p.level(), p.blockPosition().offset(2, 0, 0), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                villager.setNoAi(true);
                RumorShop.open(p, villager);
                check("one more rumor than deals", book(p).offers().size() == 3);
            }
            case 10 -> {
                RumorShop.buy(p, villager.getId(), 0);
                check("no emeralds, no map", book(p).digs().isEmpty());
                p.getInventory().add(new ItemStack(Items.EMERALD, 64));
                RumorShop.buy(p, villager.getId(), 0);
                check("bought a map for 5 emeralds", maps(p) == 1 && Hector.count(p.getInventory(), Items.EMERALD) == 59);
                RumorShop.buy(p, villager.getId(), 0);
                check("the same rumor sells once", maps(p) == 1);
                RumorShop.buy(p, villager.getId(), 1);
                RumorShop.buy(p, villager.getId(), 2);
                check("2 deals a day", maps(p) == 2 && book(p).bought() == 2);
                var dig = book(p).digs().getFirst();
                double far = Math.sqrt(dig.pos().distToCenterSqr(p.getX(), dig.pos().getY(), p.getZ()));
                check("a short trip (" + (int) far + " blocks)", far > 75 && far < 205);
                for (int i = 0; i < p.getInventory().getContainerSize(); i++)
                    if (p.getInventory().getItem(i).get(MassRelics.DIG_ID.get()) != null) { p.getInventory().setSelectedSlot(Math.min(i, 8)); break; }
                p.teleportTo(p.level(), dig.pos().getX() + 0.5, p.getY(), dig.pos().getZ() + 4.5, java.util.Set.of(), 180, 25, true);
            }
            case 12 -> {
                var dig = book(p).digs().getFirst();
                check("the spot is in the ground", dig.placed() && p.level().getBlockState(dig.pos()).getBlock() instanceof net.minecraft.world.level.block.BrushableBlock);
                var be = (net.minecraft.world.level.block.entity.BrushableBlockEntity) p.level().getBlockEntity(dig.pos());
                boolean done = false;
                for (int i = 0; i < 40 && !done; i++) done = be.brush(p.level().getGameTime() + i * 10L, p.level(), p, net.minecraft.core.Direction.UP, new ItemStack(Items.BRUSH));
                check("can be brushed", done);
            }
            case 13 -> {
                int xp = RelicItem.data(LooseTongueItem.find(p)).xp(), lvl = RelicItem.data(LooseTongueItem.find(p)).level();
                check("the dig is finished, its map used up, and it gave xp (level " + lvl + ", " + xp + " xp)", book(p).digs().size() == 1 && maps(p) == 1 && lvl > 1);
                int won = 0, undead = 0, chests = 0;
                for (int i = 0; i < 400; i++) {
                    var pos = new net.minecraft.core.BlockPos(p.blockPosition().getX() - 3 + i % 7, p.blockPosition().getY() - 1, p.blockPosition().getZ() - 4);
                    boolean early = i < 200;
                    p.level().setBlock(pos, net.minecraft.world.level.block.Blocks.GRAVEL.defaultBlockState(), 3);
                    var f = com.massrelics.tongue.Digs.payOut(p, new RelicData(early ? 0 : 2, 1, 0), pos, i % 3);
                    boolean chest = p.level().getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity;
                    if (early && (f.undead() || chest)) check("no chests or undead before evolution 2", false);
                    if (early && f.treasure()) won++;
                    if (!early && f.undead()) undead++;
                    if (!early && chest) chests++;
                    if (chest != (!early && f.treasure())) check("chest matches treasure", false);
                    if (i < 393) {
                        if (chest) ((net.minecraft.world.level.block.entity.ChestBlockEntity) p.level().getBlockEntity(pos)).clearContent();
                        p.level().setBlock(pos, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                    }
                }
                check("about 40% true at the start (" + won / 2 + "%)", won > 55 && won < 105);
                check("evolution 2: chests " + chests / 2 + "%, undead " + undead / 2 + "%", chests > 75 && undead > 25 && undead < 75);
                cmd(s, "kill @e[type=item]");
                cmd(s, "execute as @a at @s run tp @s ~ ~ ~3 180 20");
            }
            case 15 -> {
                cmd(s, "kill @e[type=!player]");
                ItemStack st = LooseTongueItem.find(p);
                st.set(MassRelics.RELIC_DATA.get(), RelicData.NEW);
                int uses = 0;
                while (RelicItem.data(st).evolution() < 1) { RelicItem.gainXp(p, st, 1); uses++; }
                check("evolves after level 10, back to level 1 (" + uses + " xp)", RelicItem.data(st).level() == 1);
                RelicItem.gainXp(p, st, 1_000_000);
                check("stops at evolution 8", RelicItem.data(st).equals(new RelicData(8, 1, 0)));
                cmd(s, "effect give @a minecraft:night_vision infinite 0 true");
                p.setData(MassRelics.RUMORS, book(p).newDay(-1));
                villager = net.minecraft.world.entity.EntityTypes.VILLAGER.spawn(p.level(), p.blockPosition().offset(2, 0, 0), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                villager.setNoAi(true);
                RumorShop.open(p, villager);
                for (int i = 0; i < 6; i++) RumorShop.buy(p, villager.getId(), i);
                check("5 deals a day when fully evolved (" + book(p).bought() + ")", book(p).offers().size() == 6 && book(p).bought() >= 4);
            }
            case 18 -> cmd(s, "kill @a");
            case 20 -> {
                check("relic kept after dying, with its evolutions", relics(p) == 1 && Hector.gold(p.getInventory()) == 0
                        && RelicItem.data(LooseTongueItem.find(p)).maxed());
                cmd(s, "gamemode creative @a");
                cmd(s, "time set 1000");
            }
            case 17 -> { cmd(s, "time set 1000"); }
            default -> {}
        }
    }
}
