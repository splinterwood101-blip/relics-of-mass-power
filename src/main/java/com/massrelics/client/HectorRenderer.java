package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.hector.Hector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Draws Hector from blockbench/hector.bbmodel: "idle", and "deal_made" for two seconds after a sale. */
public class HectorRenderer extends EntityRenderer<Hector, HectorRenderer.State> {
    static final Identifier TEXTURE = MassRelics.id("textures/entity/hector.png");
    private static final float DEAL_SECONDS = 2;

    public static class State extends EntityRenderState { float yaw, headYaw, headPitch, sinceDeal; }

    public HectorRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.5f;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Hector h, State s, float pt) {
        super.extractRenderState(h, s, pt);
        s.yaw = h.getYRot(pt);
        s.headYaw = Mth.lerp(pt, h.lookYawO, h.lookYaw);
        s.headPitch = Mth.lerp(pt, h.lookPitchO, h.lookPitch);
        s.sinceDeal = (h.tickCount - h.dealTick + pt) / 20f;
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        boolean deal = s.sinceDeal >= 0 && s.sinceDeal < DEAL_SECONDS;
        Rig.Anim anim = HectorRig.RIG.anims.get(deal ? "deal_made" : "idle");
        // the idle is one second long, which is hurried for someone standing around all night: played at half speed
        float time = deal ? s.sinceDeal : s.ageInTicks / 20f * 0.5f;
        int light = s.lightCoords;
        float headYaw = -s.headYaw, headPitch = -s.headPitch;
        ps.pushPose();
        ps.rotateDegrees(Axis.YP, 180 - s.yaw); // modelled facing north
        ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        out.submitCustomGeometry(ps, RenderTypes.entityCutoutCull(TEXTURE), (pose, vc) -> {
            PoseStack in = new PoseStack();
            in.last().set(pose);
            HectorRig.RIG.render(in, vc, light, OverlayTexture.NO_OVERLAY, anim, time, headYaw, headPitch);
        });
        ps.popPose();
        super.submit(s, ps, out, camera);
    }
}
