package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.sneeze.DragonPepperItem;
import com.massrelics.sneeze.Sniff;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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

/** The pepper mill in the hand: "using" while it's cranked, faster and faster, and "sneeze" when its wings flap at the end. */
public class DragonPepperModel implements SpecialModelRenderer<DragonPepperModel.Look> {
    static final Identifier TEXTURE = MassRelics.id("textures/entity/dragon_pepper.png");
    private static final float SIZE = 0.25f / 16;

    /** nose: 0 in rest, 1 when it's turned around to the player's nose */
    public record Look(String anim, float time, float nose) {}

    public record Unbaked() implements SpecialModelRenderer.Unbaked<Look> {
        public static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());
        @Override public SpecialModelRenderer<Look> bake(SpecialModelRenderer.BakingContext ctx) { return new DragonPepperModel(); }
        @Override public MapCodec<Unbaked> type() { return CODEC; }
    }

    @Override
    public Look extractArgument(ItemStack stack) {
        Sniff s = DragonPepperItem.sniff(stack);
        double now = PepperPose.now(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
        float ticks = s.cranking(now), choo = s.sneezing(now);
        if (ticks >= 0) return new Look("using", PepperPose.crank(ticks) / 360, Math.min(1, ticks / 5));
        return choo > 0 ? new Look("sneeze", (1 - choo) * 0.6f, choo) : new Look("using", 0, 0);
    }

    @Override
    public void submit(Look look, PoseStack ps, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (look == null) return;
        Rig.Anim anim = DragonPepperRig.RIG.anims.get(look.anim);
        ps.pushPose();
        ps.translate(0.5f, 0.5f, 0.5f);
        ps.rotateDegrees(Axis.YP, 180 * look.nose);
        ps.scale(SIZE, SIZE, SIZE);
        ps.translate(0, -8, -8);
        out.submitCustomGeometry(ps, RenderTypes.entityCutout(TEXTURE), (pose, vc) -> {
            PoseStack in = new PoseStack();
            in.last().set(pose);
            DragonPepperRig.RIG.render(in, vc, light, overlay, anim, look.time, 0, 0);
        });
        ps.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> out) {
        out.accept(new Vector3f(0.1f, 0.3f, 0));
        out.accept(new Vector3f(0.9f, 0.8f, 1.2f));
    }
}
