package com.massrelics.client;

import com.massrelics.relic.RelicItem;
import com.massrelics.sneeze.DragonPepperItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** While you hold a sneeze: how full it is, under the crosshair. Red means it's about to come out by itself. */
final class SneezeHud {
    static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isUsingItem() || !(mc.player.getUseItem().getItem() instanceof DragonPepperItem)) return;
        ItemStack stack = mc.player.getUseItem();
        float used = mc.player.getTicksUsingItem() + delta.getGameTimeDeltaPartialTick(false), max = DragonPepperItem.maxCharge(RelicItem.data(stack).evolution());
        float charge = Math.min(1, used / max);
        boolean over = used >= max;
        int w = 62, x = (g.guiWidth() - w) / 2, y = g.guiHeight() / 2 + 14;
        if (over) x += (int) (used * 3) % 3 - 1;
        g.fill(x - 1, y - 1, x + w + 1, y + 6, 0xC0101820);
        int fill = Math.round(w * charge);
        for (int i = 0; i < fill; i++) {
            float k = i / (float) w;
            g.fill(x + i, y, x + i + 1, y + 5, over ? (int) used / 2 % 2 == 0 ? 0xFFFF4B3E : 0xFFFFFFFF : 0xFF000000 | (int) (235 - 150 * k) << 16 | (int) (248 - 60 * k) << 8 | 255);
        }
        String ah = over ? "AHHH!!" : "Ah" + "h".repeat((int) (charge * 4)) + "...";
        g.text(mc.font, ah, x + (w - mc.font.width(ah)) / 2, y + 9, over ? 0xFFFF6A5E : 0xFFDFF4FF, true);
    }

    private SneezeHud() {}
}
