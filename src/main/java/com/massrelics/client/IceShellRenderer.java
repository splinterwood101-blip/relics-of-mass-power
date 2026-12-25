package com.massrelics.client;

import com.massrelics.sneeze.IceShell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** A block of the game's own ice, as big as the mob inside. */
public class IceShellRenderer extends EntityRenderer<IceShell, IceShellRenderer.State> {
    public static class State extends EntityRenderState { float w, h; }

    private static final Identifier ICE = Identifier.withDefaultNamespace("textures/block/ice.png");

    public IceShellRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(IceShell e, State s, float pt) {
        super.extractRenderState(e, s, pt);
        s.w = e.width();
        s.h = e.height();
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        float r = s.w / 2, h = s.h;
        int light = s.lightCoords;
        out.submitCustomGeometry(ps, RenderTypes.entityTranslucentCull(ICE), (pose, vc) -> {
            for (float y = 0; y < h; y += 1) { // one picture for every block of height
                float top = Math.min(h, y + 1), v = top - y;
                wall(vc, pose, light, r, -r, -r, -r, y, top, v, 0, -1);
                wall(vc, pose, light, -r, r, r, r, y, top, v, 0, 1);
                wall(vc, pose, light, -r, -r, -r, r, y, top, v, -1, 0);
                wall(vc, pose, light, r, r, r, -r, y, top, v, 1, 0);
            }
            put(vc, pose, light, -r, h, -r, 0, 0, 0, 1, 0);
            put(vc, pose, light, -r, h, r, 0, 1, 0, 1, 0);
            put(vc, pose, light, r, h, r, 1, 1, 0, 1, 0);
            put(vc, pose, light, r, h, -r, 1, 0, 0, 1, 0);
        });
        super.submit(s, ps, out, camera);
    }

    private static void wall(VertexConsumer vc, PoseStack.Pose pose, int light, float x0, float z0, float x1, float z1, float y0, float y1, float v, float nx, float nz) {
        put(vc, pose, light, x0, y1, z0, 0, 0, nx, 0, nz);
        put(vc, pose, light, x0, y0, z0, 0, v, nx, 0, nz);
        put(vc, pose, light, x1, y0, z1, 1, v, nx, 0, nz);
        put(vc, pose, light, x1, y1, z1, 1, 0, nx, 0, nz);
    }

    private static void put(VertexConsumer vc, PoseStack.Pose pose, int light, float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
