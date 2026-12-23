package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.glutton.Mouth;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.function.Consumer;

/** The Stone Glutton in the hand: "open" when it wakes, "soul_suck" when it eats, "close" when it falls asleep. */
public class StoneGluttonModel implements SpecialModelRenderer<StoneGluttonModel.Look> {
    private static final Identifier ASLEEP = MassRelics.id("textures/entity/stone_glutton.png"), AWAKE = MassRelics.id("textures/entity/stone_glutton_awake.png");
    private static final float EATING_SECONDS = 2;

    public record Look(String anim, float time, boolean awake) {}

    public record Unbaked() implements SpecialModelRenderer.Unbaked<Look> {
        public static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());
        @Override public SpecialModelRenderer<Look> bake(SpecialModelRenderer.BakingContext ctx) { return new StoneGluttonModel(); }
        @Override public MapCodec<Unbaked> type() { return CODEC; }
    }

    @Override
    public Look extractArgument(ItemStack stack) {
        Mouth m = stack.getOrDefault(MassRelics.MOUTH.get(), Mouth.SHUT);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return new Look("open", 0, false);
        double now = mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float since = (float) Math.max(0, now - m.since()) / 20, ate = (float) Math.max(0, now - m.ate()) / 20;
        if (!m.open()) return since < 0.5f && m.since() > 0 ? new Look("close", since, false) : new Look("open", 0, false);
        if (since < 0.5f) return new Look("open", since, true);
        return m.ate() > 0 && ate < EATING_SECONDS ? new Look("soul_suck", ate, true) : new Look("open", 0.5f, true);
    }

    @Override
    public void submit(Look look, PoseStack ps, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (look == null) return;
        Rig.Anim anim = StoneGluttonRig.RIG.anims.get(look.anim);
        ps.pushPose();
        ps.translate(0.5f, 4.5f / 16, 0.5f);
        ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        out.submitCustomGeometry(ps, RenderTypes.entityCutout(look.awake ? AWAKE : ASLEEP), (pose, vc) -> {
            PoseStack in = new PoseStack();
            in.last().set(pose);
            StoneGluttonRig.RIG.render(in, vc, light, overlay, anim, look.time, 0, 0);
        });
        ps.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> out) {
        out.accept(new Vector3f(0.2f, 0.2f, 0.1f));
        out.accept(new Vector3f(0.8f, 1, 1));
    }
}
