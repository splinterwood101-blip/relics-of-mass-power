package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.glutton.Glutton;
import com.massrelics.stage.GreatDistractionItem;
import com.massrelics.stage.Show;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** During a show: the time left and the size of the crowd. With the relic in hand: how long until the next show. */
final class ShowHud {
    static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Show s = mc.player.getData(MassRelics.SHOW);
        long now = mc.level.getGameTime();
        boolean holding = mc.player.getMainHandItem().getItem() instanceof GreatDistractionItem || mc.player.getOffhandItem().getItem() instanceof GreatDistractionItem;
        Component t;
        if (s.ends() > now) t = Component.translatable("relic.massrelics.great_distraction.hud", Glutton.clock((int) (s.ends() - now)), s.crowd());
        else if (s.ready() > now && holding) t = Component.translatable("relic.massrelics.great_distraction.wait", Glutton.clock((int) (s.ready() - now)));
        else return;
        int w = mc.font.width(t) + 16, x = (g.guiWidth() - w) / 2, y = mc.player.getData(MassRelics.HUNGER).awake() ? 40 : 4;
        g.fill(x - 1, y - 1, x + w + 1, y + 18, 0xFF000000);
        g.fill(x, y, x + w, y + 17, 0xE6202022);
        for (int i = 0; i < w; i += 2) // the globe's rainbow
            g.fill(x + i, y, Math.min(x + w, x + i + 2), y + 2, 0xFF000000 | Mth.hsvToRgb(Math.floorMod(Math.abs(i - w / 2) * 3 - (int) (now * 9), 360) / 360f, 0.95f, 1));
        g.text(mc.font, t, x + 8, y + 5, 0xFFFFFFFF, true);
    }

    private ShowHud() {}
}
