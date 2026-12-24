package com.massrelics.client;

import com.massrelics.glutton.LivingStatue;
import com.massrelics.glutton.Statue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Both kinds of statue. The living one hops and rocks as it moves, and tips over when it dies. */
public class StatueRenderer<T extends Entity & Statue> extends EntityRenderer<T, StatueRenderer.State> {
    public static class State extends EntityRenderState {
        EntityRenderState model;
        Identifier skin;
        float scale, hop, rock, fall, yaw;
        int overlay;
    }

    public StatueRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.5f;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(T e, State s, float pt) {
        super.extractRenderState(e, s, pt);
        s.hop = s.rock = s.fall = 0;
        s.overlay = OverlayTexture.NO_OVERLAY;
        s.yaw = e.getYRot(pt);
        if (e instanceof LivingStatue l) {
            s.yaw = Mth.rotLerp(pt, l.yBodyRotO, l.yBodyRot);
            float walk = l.walkAnimation.position(pt) * 0.8f, speed = Math.min(1, l.walkAnimation.speed(pt) * 2);
            s.hop = Math.abs(Mth.sin(walk)) * 0.25f * speed;
            s.rock = Mth.cos(walk) * 9 * speed;
            s.fall = l.deathTime > 0 ? Math.min(1, (l.deathTime + pt) / 14) * 90 : 0;
            s.overlay = OverlayTexture.pack(0, l.hurtTime > 0 || l.deathTime > 0);
        }
        s.scale = e.shapeScale();
        s.model = StatueDrawer.extract(e, e, s.yaw, pt);
        s.skin = s.model == null ? null : StatueDrawer.skin(s.model, e.ore(), e.deepslate());
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        ps.pushPose();
        ps.translate(0, s.hop, 0);
        if (s.rock != 0 || s.fall != 0) {
            ps.rotateDegrees(Axis.YP, -s.yaw);
            ps.rotateDegrees(Axis.ZP, s.rock + s.fall);
            ps.rotateDegrees(Axis.YP, s.yaw);
        }
        StatueDrawer.draw(s.model, s.skin, s.lightCoords, s.overlay, s.scale, ps, out, camera);
        ps.popPose();
        super.submit(s, ps, out, camera);
    }
}
