package com.massrelics.client;

import com.massrelics.stage.Performer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.WeakHashMap;

/** Draws the clone with its owner's skin, using the game's own player model, and acts out the show. */
public class PerformerRenderer extends EntityRenderer<Performer, PerformerRenderer.State> {
    public static class State extends EntityRenderState {
        EntityRenderState person;
        float hop, spin, lie, swell, yaw;
    }

    private static final Map<Performer, Entity> PEOPLE = new WeakHashMap<>();

    public PerformerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.5f;
    }

    @Override public State createRenderState() { return new State(); }
    @Override protected boolean shouldShowName(Performer e, double distance) { return !e.line().getString().isEmpty(); }
    @Override protected Component getNameTag(Performer e) { return e.line(); }

    @Override
    public void extractRenderState(Performer e, State s, float pt) {
        super.extractRenderState(e, s, pt);
        s.hop = s.spin = s.lie = s.swell = 0;
        s.yaw = e.getYRot(pt);
        Entity person = PEOPLE.computeIfAbsent(e, k -> {
            Entity m = EntityTypes.MANNEQUIN.create(k.level(), EntitySpawnReason.LOAD);
            if (m != null) m.setId(-1 - k.getId());
            return m;
        });
        if (person == null) return;
        person.snapTo(e.position(), s.yaw, 0);
        if (person instanceof LivingEntity l) l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = s.yaw;
        s.person = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(person, pt);
        s.person.nameTag = null;
        s.person.scoreText = null;
        if (!(s.person instanceof AvatarRenderState a)) return;
        a.skin = Minecraft.getInstance().playerSkinRenderCache().getOrDefault(e.profile()).playerSkin();
        float t = e.tickCount + pt;
        a.ageInTicks = t;
        switch (e.mood()) {
            case Performer.TALKING -> { // holds a microphone nobody can see
                a.rightArmPose = HumanoidModel.ArmPose.SPYGLASS;
                a.yRot = Mth.sin(t * 0.12f) * 25;
                a.xRot = Mth.sin(t * 0.5f) * 6;
                a.walkAnimationPos = t * 0.25f;
                a.walkAnimationSpeed = 0.25f;
            }
            case Performer.PUNCHLINE_POSE -> { // ta-da!
                a.rightArmPose = a.leftArmPose = HumanoidModel.ArmPose.THROW_TRIDENT;
                a.xRot = -15;
                s.hop = Math.abs(Mth.sin(t * 0.45f)) * 0.15f;
            }
            case Performer.DANCING -> {
                a.walkAnimationPos = t * 0.9f;
                a.walkAnimationSpeed = 1;
                a.isCrouching = (int) (t / 8) % 4 == 3;
                a.yRot = Mth.sin(t * 0.8f) * 20;
                s.hop = Math.abs(Mth.sin(t * 0.39f)) * 0.3f;
                s.spin = (int) (t / 16) % 2 == 0 ? t % 16 / 16 * 360 : Mth.sin(t * 0.4f) * 25;
            }
            case Performer.LYING -> s.lie = 90;
            case Performer.FUSE -> {
                a.rightArmPose = a.leftArmPose = HumanoidModel.ArmPose.THROW_TRIDENT;
                s.swell = 0.08f + Math.abs(Mth.sin(t * 0.9f)) * 0.2f;
            }
            default -> {}
        }
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.person != null) {
            s.person.lightCoords = s.lightCoords;
            ps.pushPose();
            ps.translate(0, s.hop + (s.lie > 0 ? 0.15f : 0), 0);
            if (s.spin != 0) ps.rotateDegrees(Axis.YP, s.spin);
            if (s.lie != 0) {
                ps.rotateDegrees(Axis.YP, -s.yaw);
                ps.rotateDegrees(Axis.XP, -s.lie);
                ps.rotateDegrees(Axis.YP, s.yaw);
            }
            ps.scale(1 + s.swell, 1 + s.swell, 1 + s.swell);
            EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(s.person);
            renderer.submit(s.person, ps, out, camera);
            ps.popPose();
        }
        super.submit(s, ps, out, camera);
    }
}
