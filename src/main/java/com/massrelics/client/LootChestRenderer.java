package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.chest.LootChest;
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

/** The five loot chests: one model, five pictures, and "shooting_out_loot" once it's opened. */
public class LootChestRenderer extends EntityRenderer<LootChest, LootChestRenderer.State> {
    public static class State extends EntityRenderState { float yaw, open; Identifier texture; }

    public LootChestRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.35f;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(LootChest c, State s, float pt) {
        super.extractRenderState(c, s, pt);
        s.yaw = c.getYRot(pt);
        s.open = c.openTicks < 0 ? 0 : (c.openTicks + pt) / 20f;
        s.texture = MassRelics.id("textures/entity/" + c.look().texture + ".png");
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        Rig.Anim anim = LootChestRig.RIG.anims.get("shooting_out_loot");
        float open = s.open;
        int light = s.lightCoords;
        ps.pushPose();
        ps.rotateDegrees(Axis.YP, 180 - s.yaw);
        ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        out.submitCustomGeometry(ps, RenderTypes.entityCutout(s.texture), (pose, vc) -> {
            PoseStack in = new PoseStack();
            in.last().set(pose);
            LootChestRig.RIG.render(in, vc, light, OverlayTexture.NO_OVERLAY, anim, open, 0, 0);
        });
        ps.popPose();
        super.submit(s, ps, out, camera);
    }
}
