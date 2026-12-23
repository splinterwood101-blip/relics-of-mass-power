package com.massrelics.client;

import com.massrelics.hector.Hector;
import com.massrelics.net.Packets;
import com.massrelics.relic.Relics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;
import java.util.Locale;

/** Hector's catalog: every relic on the left with a search bar, and the one you picked on the right. Robe purple and gold trim. */
public class CatalogScreen extends Screen {
    private static final int W = 300, H = 196, ROW = 22, ROWS = 6, LIST_W = 124;
    private static final int GOLD = 0xFFF2BB2C, DARK_GOLD = 0xFFB97F08, ROBE = 0xFF45085A, DEEP = 0xFF26042F, LIGHT = 0xFF6D1689,
            TEXT = 0xFFF6E9FA, SOFT = 0xFFC9A2D6, GREEN = 0xFF8FE07A, RED = 0xFFFF7A6B;

    final int hector;
    private List<Identifier> owned;
    private List<Relics.Relic> shown = Relics.ALL;
    private Relics.Relic picked = Relics.ALL.isEmpty() ? null : Relics.ALL.getFirst();
    private int scroll, left, top;
    private EditBox search;
    private Button buy;

    public CatalogScreen(int hector, List<Identifier> owned) {
        super(Component.translatable("screen.massrelics.catalog"));
        this.hector = hector;
        this.owned = owned;
    }

    void refresh(List<Identifier> owned) { this.owned = owned; }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        String old = search == null ? "" : search.getValue();
        search = new EditBox(font, left + 10, top + 28, LIST_W, 16, Component.translatable("screen.massrelics.search"));
        search.setHint(Component.translatable("screen.massrelics.search"));
        search.setMaxLength(40);
        search.setValue(old);
        search.setResponder(this::filter);
        addRenderableWidget(search);
        buy = addRenderableWidget(Button.builder(Component.empty(), b -> {
            if (picked != null) ClientPacketDistributor.sendToServer(new Packets.BuyRelic(hector, picked.id()));
        }).bounds(left + LIST_W + 22, top + H - 30, W - LIST_W - 32, 20).build());
        filter(old);
    }

    /** Looks for every word you typed in the relic's name and tags. */
    private void filter(String typed) {
        String[] words = typed.toLowerCase(Locale.ROOT).trim().split("\\s+");
        shown = Relics.ALL.stream().filter(r -> {
            String all = (r.name().getString() + " " + String.join(" ", r.tags())).toLowerCase(Locale.ROOT);
            for (String w : words) if (!all.contains(w)) return false;
            return true;
        }).toList();
        scroll = 0;
        if (!shown.isEmpty() && !shown.contains(picked)) picked = shown.getFirst();
    }

    private boolean affordable() {
        return minecraft.player.hasInfiniteMaterials() || Hector.gold(minecraft.player.getInventory()) >= Relics.PRICE;
    }

    private boolean carried() {
        var inv = minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() == picked.item().get()) return true;
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.level.getEntity(hector) instanceof Hector h && minecraft.player.isAlive() && h.distanceToSqr(minecraft.player) < 64) return;
        onClose(); // he left, or you walked away
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
        super.extractBackground(g, mx, my, pt);
        g.fill(left - 3, top - 3, left + W + 3, top + H + 3, 0xFF120117);
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, DARK_GOLD);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, GOLD);
        g.fill(left + 1, top + 1, left + W - 1, top + H - 1, ROBE);
        g.fill(left + 1, top + 20, left + W - 1, top + 21, GOLD);
        g.fill(left + 10, top + 50, left + 10 + LIST_W, top + 50 + ROW * ROWS, DEEP);
        g.fill(left + LIST_W + 16, top + 28, left + LIST_W + 17, top + H - 10, DARK_GOLD);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        boolean have = picked != null && owned.contains(picked.id());
        buy.visible = picked != null;
        boolean lost = have && !carried();
        buy.active = lost || !have && affordable();
        buy.setMessage(lost ? Component.translatable("screen.massrelics.lost") : have ? Component.translatable("screen.massrelics.owned") : Component.translatable("screen.massrelics.buy", Relics.PRICE));
        super.extractRenderState(g, mx, my, pt);

        g.text(font, title, left + 10, top + 7, GOLD, true);
        String gold = Integer.toString(Hector.gold(minecraft.player.getInventory()));
        g.item(new ItemStack(Items.GOLD_INGOT), left + W - 24, top + 2);
        g.text(font, gold, left + W - 27 - font.width(gold), top + 7, TEXT, true);

        // the list
        int x = left + 10, y = top + 50;
        for (int i = 0; i < ROWS && i + scroll < shown.size(); i++) {
            Relics.Relic r = shown.get(i + scroll);
            int ry = y + i * ROW;
            boolean hover = mx >= x && mx < x + LIST_W && my >= ry && my < ry + ROW;
            if (r == picked || hover) g.fill(x, ry, x + LIST_W - 4, ry + ROW, r == picked ? LIGHT : 0xFF3A0A49);
            g.item(r.item().get().getDefaultInstance(), x + 3, ry + 3);
            g.text(font, font.plainSubstrByWidth(r.name().getString(), LIST_W - 32), x + 23, ry + 7, owned.contains(r.id()) ? GREEN : TEXT, false);
        }
        if (shown.isEmpty()) g.textWithWordWrap(font, Component.translatable("screen.massrelics.nothing"), x + 6, y + 8, LIST_W - 12, SOFT);
        if (shown.size() > ROWS) {
            int track = ROW * ROWS, bar = Math.max(12, track * ROWS / shown.size()), at = (track - bar) * scroll / (shown.size() - ROWS);
            g.fill(x + LIST_W - 3, y + at, x + LIST_W, y + at + bar, GOLD);
        }

        // the relic you picked
        if (picked == null) return;
        int dx = left + LIST_W + 24, dw = W - LIST_W - 36;
        g.pose().pushMatrix();
        g.pose().translate(dx, top + 28);
        g.pose().scale(2, 2);
        g.item(picked.item().get().getDefaultInstance(), 0, 0);
        g.pose().popMatrix();
        g.textWithWordWrap(font, picked.name(), dx + 38, top + 36, dw - 38, GOLD);
        g.textWithWordWrap(font, picked.description(), dx, top + 68, dw, TEXT);
        g.textWithWordWrap(font, Component.translatable("screen.massrelics.tags", String.join(", ", picked.tags())), dx, top + 116, dw, SOFT);
        if (!have && !affordable()) g.text(font, Component.translatable("screen.massrelics.poor"), dx, top + H - 42, RED, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        int i = (int) Math.floor((e.y() - top - 50) / ROW);
        if (e.x() >= left + 10 && e.x() < left + 10 + LIST_W && i >= 0 && i < ROWS && i + scroll < shown.size()) {
            picked = shown.get(i + scroll);
            return true;
        }
        return super.mouseClicked(e, twice);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, shown.size() - ROWS));
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
