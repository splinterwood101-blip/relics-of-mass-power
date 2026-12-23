package com.massrelics.client;

import com.massrelics.hector.Hector;
import com.massrelics.net.Packets;
import com.massrelics.tongue.Kind;
import com.massrelics.tongue.RumorBook;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The rumor shop, in the relic's own greys and green: what the villager heard, which way it is, and the price of the map. */
public class RumorScreen extends Screen {
    private static final int W = 300, H = 194, ROW = 40, ROWS = 4;
    private static final int GREEN = 0xFF19E53A, DARK_GREEN = 0xFF0A6B1A, STONE = 0xFF2E3230, DEEP = 0xFF1B1E1C, EDGE = 0xFFA9AFAB,
            TEXT = 0xFFF2F5F2, SOFT = 0xFFA9B5AC, RED = 0xFFFF7A6B;

    final int villager;
    private List<RumorBook.Offer> offers;
    private int dealsLeft, scroll, left, top;
    private final List<Button> buttons = new ArrayList<>();

    public RumorScreen(Packets.OpenRumors p) {
        super(Component.translatable("screen.massrelics.rumors"));
        villager = p.villager();
        offers = p.offers();
        dealsLeft = p.dealsLeft();
    }

    private static int colour(Kind k) {
        return switch (k) { case NORMAL -> 0xFF6FE07F; case SPECIAL -> 0xFFFFD24A; case NETHER -> 0xFFFF7D52; case PALE -> 0xFFD8DCD4; case DARK -> 0xFF35D3D9; };
    }

    /** About how far a looked-up place is, rounded to hundreds. */
    private String away(RumorBook.Offer o) {
        if (o.target().isEmpty()) return "";
        double dx = o.target().get().getX() - minecraft.player.getX(), dz = o.target().get().getZ() - minecraft.player.getZ();
        return Long.toString(Math.max(1, Math.round(Math.sqrt(dx * dx + dz * dz) / 100)) * 100);
    }

    void refresh(Packets.OpenRumors p) {
        offers = p.offers();
        dealsLeft = p.dealsLeft();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        buttons.clear();
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            buttons.add(addRenderableWidget(Button.builder(Component.empty(), b ->
                    ClientPacketDistributor.sendToServer(new Packets.BuyMap(villager, row + scroll))).bounds(left + W - 66, top + 27 + i * ROW + 9, 50, 20).build()));
        }
    }

    @Override
    public void tick() {
        super.tick();
        var v = minecraft.level.getEntity(villager);
        if (v == null || !v.isAlive() || !minecraft.player.isAlive() || v.distanceToSqr(minecraft.player) > 64) onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
        super.extractBackground(g, mx, my, pt);
        g.fill(left - 3, top - 3, left + W + 3, top + H + 3, 0xFF0B0D0C);
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, EDGE);
        g.fill(left, top, left + W, top + H, STONE);
        g.fill(left, top + 20, left + W, top + 22, GREEN);
        for (int i = 0; i < ROWS && i + scroll < offers.size(); i++) {
            int y = top + 27 + i * ROW;
            g.fill(left + 8, y, left + W - 10, y + ROW - 2, DEEP);
            g.fill(left + 8, y, left + 10, y + ROW - 2, offers.get(i + scroll).sold() ? 0xFF4A504C : offers.get(i + scroll).kind() == Kind.NORMAL ? DARK_GREEN : colour(offers.get(i + scroll).kind()));
        }
        if (offers.size() > ROWS) {
            int track = ROW * ROWS - 2, bar = track * ROWS / offers.size(), at = (track - bar) * scroll / (offers.size() - ROWS);
            g.fill(left + W - 7, top + 27 + at, left + W - 4, top + 27 + at + bar, GREEN);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        int emeralds = Hector.count(minecraft.player.getInventory(), Items.EMERALD);
        for (int i = 0; i < ROWS; i++) {
            Button b = buttons.get(i);
            b.visible = i + scroll < offers.size();
            if (!b.visible) continue;
            RumorBook.Offer o = offers.get(i + scroll);
            int price = o.price();
            b.active = !o.sold() && dealsLeft > 0 && (minecraft.player.hasInfiniteMaterials() || emeralds >= price);
            b.setMessage(o.sold() ? Component.translatable("screen.massrelics.rumors.sold") : Component.literal("   " + price));
        }
        super.extractRenderState(g, mx, my, pt);

        g.text(font, title, left + 10, top + 6, GREEN, true);
        Component deals = Component.translatable("screen.massrelics.rumors.deals", dealsLeft);
        g.text(font, deals, left + W - 10 - font.width(deals), top + 6, dealsLeft > 0 ? TEXT : RED, true);
        for (int i = 0; i < ROWS && i + scroll < offers.size(); i++) {
            RumorBook.Offer o = offers.get(i + scroll);
            int y = top + 27 + i * ROW;
            g.textWithWordWrap(font, Component.translatable(o.text()), left + 16, y + 4, W - 92, o.sold() ? SOFT : TEXT, false);
            g.text(font, Component.translatable("screen.massrelics.rumors." + (o.kind() == Kind.NORMAL ? "trip." + o.tier() : o.kind() == Kind.SPECIAL ? "special." + o.tier() : o.kind().name), Component.translatable("direction.massrelics." + o.direction()), away(o)),
                    left + 16, y + 26, o.sold() ? 0xFF6F7872 : colour(o.kind()), false);
            if (!o.sold()) g.item(new ItemStack(Items.EMERALD), left + W - 60, y + 11);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, offers.size() - ROWS));
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
