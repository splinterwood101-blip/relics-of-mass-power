package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.mirror.EarthMirror;
import com.massrelics.mirror.EarthMirrorItem;
import com.massrelics.mirror.Job;
import com.massrelics.mirror.MirrorState;
import com.massrelics.net.Packets;
import com.massrelics.relic.RelicItem;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** The Earth Mirror's menu, in its own gold and green: every option you've unlocked, and what your reflection should do. */
public class MirrorScreen extends Screen {
    private static final int W = 316, H = 216, HALF = 146;
    private static final int GOLD = 0xFFD8D422, GREEN = 0xFF2FE040, DARK = 0xFF14361A, DEEP = 0xFF0C2410, TEXT = 0xFFF1FFF0, SOFT = 0xFF8FB894;

    /** An option: which evolution unlocks it, whether it's chosen now, and whether it can be used now. */
    private record Option(Button button, String key, int evolution, BooleanSupplier chosen, BooleanSupplier usable) {}

    private final List<Option> options = new ArrayList<>();
    private final List<Button> fills = new ArrayList<>();
    private List<Item> blocks = List.of();
    private List<String> builds;
    private int left, top;

    public MirrorScreen(List<String> builds) {
        super(Component.translatable("item.massrelics.earth_mirror"));
        this.builds = builds;
    }

    void refresh(List<String> builds) {
        this.builds = builds;
        rebuildWidgets();
    }

    private int evolution() {
        ItemStack s = EarthMirrorItem.find(minecraft.player);
        return s.isEmpty() ? -1 : RelicItem.data(s).evolution();
    }
    private MirrorState state() { return minecraft.player.getData(MassRelics.MIRROR); }
    private Job job() { return minecraft.player.getData(MassRelics.JOB); }
    private boolean area() { return state().a().isPresent() && state().b().isPresent(); }
    private static void send(int what, int arg, String item) { ClientPacketDistributor.sendToServer(new Packets.MirrorAction(what, arg, item)); }

    private void option(int x, int y, int w, String key, int evolution, int what, int arg, boolean close, BooleanSupplier chosen, BooleanSupplier usable) {
        Button b = addRenderableWidget(Button.builder(Component.empty(), k -> {
            send(what, arg, "");
            if (close) onClose();
        }).bounds(x, y, w, 18).build());
        options.add(new Option(b, key, evolution, chosen, usable));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        options.clear();
        fills.clear();
        BooleanSupplier no = () -> false, yes = () -> true;
        int x = left + 8, y = top + 36;
        option(x, y, HALF, "toggle", 0, EarthMirror.TOGGLE, 0, false, () -> state().on(), yes);
        option(x, y + 26, HALF, "mode.0", EarthMirrorItem.TURN, EarthMirror.MODE, 0, false, () -> state().mode() == 0, yes);
        option(x, y + 46, HALF, "mode.1", EarthMirrorItem.TURN, EarthMirror.MODE, 1, false, () -> state().mode() == 1, yes);
        option(x, y + 66, HALF, "mode.2", EarthMirrorItem.CORNERS, EarthMirror.MODE, 2, false, () -> state().mode() == 2, yes);
        option(x, y + 92, HALF, "breaks", EarthMirrorItem.BREAK, EarthMirror.BREAKS, 0, false, () -> state().breaks(), yes);
        option(x, y + 112, HALF, "big", EarthMirrorItem.BIG, EarthMirror.BIG, 0, false, () -> state().big(), yes);

        x = left + W - 8 - HALF;
        int r = EarthMirrorItem.REFLECTION;
        option(x, y, HALF, "area", r, EarthMirror.AREA, 0, true, this::area, yes);
        option(x, y + 26, 72, "flatten", r, EarthMirror.WORK, Job.FLATTEN, true, () -> job().type() == Job.FLATTEN, this::area);
        option(x + 74, y + 26, 72, "clear", r, EarthMirror.WORK, Job.CLEAR, true, () -> job().type() == Job.CLEAR, this::area);
        for (int i = 0; i < 7; i++) {
            int n = i;
            fills.add(addRenderableWidget(Button.builder(Component.empty(), k -> {
                if (n >= blocks.size()) return;
                send(EarthMirror.WORK, Job.FILL, BuiltInRegistries.ITEM.getKey(blocks.get(n)).toString());
                onClose();
            }).bounds(x + i * 21, y + 58, 20, 20).build()));
        }
        option(x, y + 82, HALF, "stop", r, EarthMirror.STOP, 0, false, no, () -> job().active());
        int slots = Math.max(1, EarthMirrorItem.memories(evolution()));
        option(x, y + 112, HALF, "save", EarthMirrorItem.MEMORY, EarthMirror.SAVE, 0, false, no, this::area);
        // builds it remembers: small numbered buttons
        for (int i = 0; i < slots; i++) {
            int n = i;
            option(x + i * 29, y + 142, 27, "build", EarthMirrorItem.MEMORY, EarthMirror.BUILD, i, true, no, () -> n < builds.size());
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!minecraft.player.isAlive() || evolution() < 0) onClose();
        List<Item> found = new ArrayList<>();
        for (ItemStack s : minecraft.player.getInventory().getNonEquipmentItems())
            if (s.getItem() instanceof BlockItem && !found.contains(s.getItem()) && found.size() < 7) found.add(s.getItem());
        blocks = found;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float pt) {
        super.extractBackground(g, mx, my, pt);
        g.fill(left - 4, top - 4, left + W + 4, top + H + 4, 0xFF4A4808);
        g.fill(left - 3, top - 3, left + W + 3, top + H + 3, GOLD);
        g.fill(left, top, left + W, top + H, DARK);
        for (int cx : new int[]{left - 6, left + W - 6}) for (int cy : new int[]{top - 6, top + H - 6}) { // the green corners of the frame
            g.fill(cx, cy, cx + 12, cy + 12, 0xFF0C6B16);
            g.fill(cx + 1, cy + 1, cx + 11, cy + 11, GREEN);
            g.fill(cx + 2, cy + 2, cx + 5, cy + 5, 0xFFB4FFB8);
        }
        g.fill(left, top + 18, left + W, top + 19, GOLD);
        g.fill(left + 4, top + 22, left + W / 2 - 2, top + H - 5, DEEP);
        g.fill(left + W / 2 + 2, top + 22, left + W - 4, top + H - 5, DEEP);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        int e = evolution();
        for (Option o : options) {
            boolean open = e >= o.evolution;
            o.button.active = open && o.usable.getAsBoolean();
            String name = "screen.massrelics.mirror." + o.key;
            Component text = o.key.equals("build") ? Component.literal(Integer.toString((o.button.getX() - (left + W - 8 - HALF)) / 29 + 1))
                    : o.key.equals("toggle") || o.key.equals("breaks") || o.key.equals("big") ? Component.translatable(name + (o.chosen.getAsBoolean() ? ".on" : ".off")) : Component.translatable(name);
            o.button.setMessage(open || o.key.equals("build") ? text : Component.translatable("screen.massrelics.mirror.locked", o.evolution));
        }
        for (int i = 0; i < fills.size(); i++) {
            fills.get(i).visible = e >= EarthMirrorItem.REFLECTION && i < blocks.size();
            fills.get(i).active = area();
        }
        super.extractRenderState(g, mx, my, pt);
        g.centeredText(font, title, left + W / 2, top + 5, GOLD);
        int x = left + 8, r = left + W - 8 - HALF, y = top + 36;
        g.text(font, Component.translatable("screen.massrelics.mirror.mirror"), x, top + 25, GREEN, true);
        g.text(font, Component.translatable("screen.massrelics.mirror.reflection"), r, top + 25, GREEN, true);
        for (Option o : options) if (e >= o.evolution && o.chosen.getAsBoolean()) g.outline(o.button.getX() - 1, o.button.getY() - 1, o.button.getWidth() + 2, o.button.getHeight() + 2, GREEN);
        if (e >= EarthMirrorItem.REFLECTION) {
            g.text(font, Component.translatable("screen.massrelics.mirror.fill"), r, y + 48, area() ? TEXT : SOFT, false);
            for (int i = 0; i < Math.min(fills.size(), blocks.size()); i++) g.item(new ItemStack(blocks.get(i)), r + i * 21 + 2, y + 60);
        }
        if (e >= EarthMirrorItem.MEMORY) g.text(font, Component.translatable("screen.massrelics.mirror.builds"), r, y + 132, builds.isEmpty() ? SOFT : TEXT, false);

        Component below = null;
        if (job().active()) below = Component.translatable("screen.massrelics.mirror.working", job().done(), job().total());
        else if (area()) {
            BlockPos s = BlockPos.max(state().a().get(), state().b().get()).subtract(BlockPos.min(state().a().get(), state().b().get())).offset(1, 1, 1);
            below = Component.translatable("screen.massrelics.mirror.size", s.getX(), s.getY(), s.getZ());
        }
        if (below != null) g.text(font, below, r, y + 102, GREEN, false);
        for (Option o : options) {
            if (!o.button.isHovered() || e < o.evolution) continue;
            int n = o.key.equals("build") ? (o.button.getX() - r) / 29 : -1;
            g.setTooltipForNextFrame(font, n >= 0 && n < builds.size() ? Component.translatable("screen.massrelics.mirror.build.tip", builds.get(n))
                    : Component.translatable("screen.massrelics.mirror." + o.key + ".tip"), mx, my);
        }
        for (int i = 0; i < fills.size(); i++) if (fills.get(i).visible && fills.get(i).isHovered() && i < blocks.size())
            g.setTooltipForNextFrame(font, Component.translatable("screen.massrelics.mirror.fill.tip", new ItemStack(blocks.get(i)).getHoverName()), mx, my);
    }

    @Override public boolean isPauseScreen() { return false; }
}
