package com.massrelics.client;

import com.massrelics.MassRelics;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.renderstate.AvatarRenderStateModifier;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** The Dragon Pepper's evolution 6: wings of ice on the player's back, and the gliding itself. */
public class IceWings extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final ContextKey<Integer> WINGS = new ContextKey<>(MassRelics.id("wings"));
    /** Where the wing is in the mill's own picture. */
    private static final float U0 = 12 / 128f, U1 = 26 / 128f, V0 = 76 / 128f, V1 = 88 / 128f;

    public static final AvatarRenderStateModifier STATE = new AvatarRenderStateModifier() {
        @Override public <T extends Avatar & ClientAvatarEntity> void accept(T avatar, AvatarRenderState state) { state.setRenderData(WINGS, avatar.getData(MassRelics.WINGS)); }
    };

    public IceWings(RenderLayerParent<AvatarRenderState, PlayerModel> parent) { super(parent); }

    @Override
    public void submit(PoseStack ps, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
        Integer wings = state.getRenderData(WINGS);
        if (wings == null || wings == 0) return;
        float t = state.ageInTicks, flap = wings == 2 ? 14 + Mth.sin(t * 0.35f) * 12 : 58 + Mth.sin(t * 0.2f) * 4;
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        ps.translate(0, 0.12f, 0.14f);
        for (int s = -1; s <= 1; s += 2) {
            ps.pushPose();
            ps.rotateDegrees(Axis.YP, -s * flap);
            ps.rotateDegrees(Axis.ZP, -s * 16);
            int side = s;
            out.submitCustomGeometry(ps, RenderTypes.entityTranslucent(DragonPepperModel.TEXTURE), (pose, vc) -> {
                float w = side * 1.75f, h = 1.35f;
                put(vc, pose, light, 0, -0.1f, U1, V1);
                put(vc, pose, light, 0, h, U1, V0);
                put(vc, pose, light, w, h, U0, V0);
                put(vc, pose, light, w, -0.1f, U0, V1);
            });
            ps.popPose();
        }
        ps.popPose();
    }

    private static void put(VertexConsumer vc, PoseStack.Pose pose, int light, float x, float y, float u, float v) {
        vc.addVertex(pose, x, y, 0).setColor(0xE6FFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
    }

    /** A player moves in their own game, so gliding does too: slow down the fall and steer where they look. */
    public static void glide(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p.getData(MassRelics.WINGS) == 0 || !p.input.keyPresses.jump()) return;
        Vec3 v = p.getDeltaMovement(), look = p.getLookAngle();
        if (p.onGround() || p.isInWater() || p.isPassenger() || p.getAbilities().flying || v.y > 0.1) return;
        double down = -0.09 + Math.min(0, look.y) * 0.35;
        p.setDeltaMovement(v.x + (look.x * 0.95 - v.x) * 0.12, Math.max(v.y, down), v.z + (look.z * 0.95 - v.z) * 0.12);
        p.resetFallDistance();
    }
}
