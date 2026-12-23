package com.massrelics.dev;

import com.massrelics.MassRelics;
import com.massrelics.hector.Hector;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import com.massrelics.relic.Relics;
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
    private static void cmd(MinecraftServer s, String c) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), c); }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || busy.get() || --wait > 0) return;
        int now = step++;
        wait = 40;
        switch (now) {
            case 3, 5, 7, 14 -> Screenshot.grab(mc.gameDirectory, "check_" + now + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            case 11 -> { if (mc.player.isDeadOrDying()) mc.player.respawn(); }
            case 16 -> { System.out.println("SELFCHECK done"); mc.stop(); }
            default -> {
                busy.set(true);
                server.execute(() -> {
                    try { server(server, server.getPlayerList().getPlayers().getFirst(), now); }
                    catch (Throwable t) { t.printStackTrace(); check("step " + now + " crashed: " + t, false); }
                    busy.set(false);
                });
            }
        }
        if (now == 0 || now == 12) wait = 120;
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
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack st = p.getInventory().getItem(i);
                    if (st.getItem() instanceof RelicItem) {
                        int uses = 0;
                        while (RelicItem.data(st).evolution() < 1) { RelicItem.gainXp(p, st, 1); uses++; }
                        check("evolves after level 10, back to level 1 (" + uses + " xp)", RelicItem.data(st).level() == 1);
                        RelicItem.gainXp(p, st, 1_000_000);
                        check("stops at evolution 8", RelicItem.data(st).equals(new RelicData(8, 1, 0)));
                    }
                }
            }
            case 10 -> cmd(s, "kill @a");
            case 12 -> {
                check("relic kept after dying, with its evolutions", relics(p) == 1 && Hector.gold(p.getInventory()) == 0);
                cmd(s, "gamemode creative @a");
                cmd(s, "time set 1000");
            }
            case 13 -> check("gone after sunrise", hectors(p).isEmpty());
            default -> {}
        }
    }
}
