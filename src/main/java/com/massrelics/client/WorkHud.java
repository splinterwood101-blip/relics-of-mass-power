package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.mirror.Job;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** While your reflection works: how far it is, or what it's waiting for. Top left, out of the way. */
final class WorkHud {
    static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Job j = mc.player.getData(MassRelics.JOB);
        if (!j.active()) return;
        boolean waits = !j.needs().isEmpty();
        Component t = Component.translatable("screen.massrelics.mirror.job." + j.type());
        Component more;
        if (j.needs().equals("full")) more = Component.translatable("screen.massrelics.mirror.full");
        else if (waits) {
            Identifier id = Identifier.tryParse(j.needs());
            more = Component.translatable("screen.massrelics.mirror.needs", id == null ? "?" : new ItemStack(BuiltInRegistries.ITEM.getValue(id)).getHoverName());
        } else more = Component.literal(j.done() + " / " + j.total());
        int w = Math.max(96, Math.max(mc.font.width(t), mc.font.width(more)) + 12), x = 5, y = 5;
        g.fill(x - 1, y - 1, x + w + 1, y + 31, 0xFFD8D422);
        g.fill(x, y, x + w, y + 30, 0xF00C2410);
        g.text(mc.font, t, x + 6, y + 4, 0xFF2FE040, true);
        g.text(mc.font, more, x + 6, y + 15, waits ? 0xFFFFC34A : 0xFFF1FFF0, true);
        g.fill(x, y + 27, x + (j.total() == 0 ? 0 : w * j.done() / j.total()), y + 30, 0xFF2FE040);
    }

    private WorkHud() {}
}
