package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.glutton.Glutton;
import com.massrelics.glutton.Hunger;
import com.massrelics.glutton.StoneGluttonItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** The countdown while the Stone Glutton is awake: the time left, and one tooth for every soul it wants. */
final class HungerHud {
    static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Hunger h = mc.player.getData(MassRelics.HUNGER);
        boolean holding = mc.player.getMainHandItem().getItem() instanceof StoneGluttonItem || mc.player.getOffhandItem().getItem() instanceof StoneGluttonItem;
        int mid = g.guiWidth() / 2;
        if (h.phase() == Hunger.RESTING && holding) {
            Component t = Component.translatable("relic.massrelics.stone_glutton.resting", Glutton.clock(h.ticks()));
            int w = mc.font.width(t);
            g.fill(mid - w / 2 - 6, 4, mid + w / 2 + 6, 18, 0xC0202022);
            g.text(mc.font, t, mid - w / 2, 7, 0xFFB9B9BE, true);
            return;
        }
        if (!h.awake()) return;
        int teeth = h.need(), w = Math.max(76, teeth * 7 + 13), x = mid - w / 2;
        boolean soon = h.ticks() < 20 * 20 && !h.full();
        g.fill(x - 1, 3, x + w + 1, 35, 0xFF0C0C0D);
        g.fill(x, 4, x + w, 34, 0xE62B2B2E);
        g.fill(x, 4, x + w, 6, 0xFFE09A2F); // its golden stripe
        String time = Glutton.clock(h.ticks());
        int colour = h.full() ? 0xFF7CE08A : soon && h.ticks() / 10 % 2 == 0 ? 0xFFFFFFFF : soon ? 0xFFFF2A2A : 0xFFFFE3E3;
        g.text(mc.font, time, mid - mc.font.width(time) / 2, 9, colour, true);
        // the mouth
        int mx = mid - teeth * 7 / 2;
        g.fill(mx - 3, 19, mx + teeth * 7 + 2, 32, 0xFF6E0000);
        for (int i = 0; i < teeth; i++) {
            boolean fed = i < h.fed();
            g.fill(mx + i * 7, 20, mx + i * 7 + 6, fed ? 31 : 24, fed ? 0xFFF4F4F4 : 0xFF8F8F93);
        }
        if (h.fed() > h.need()) {
            String more = "+" + (h.fed() - h.need());
            g.text(mc.font, more, x + w + 5, 21, 0xFFFFD24A, true);
        }
    }

    private HungerHud() {}
}
