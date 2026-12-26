package com.massrelics.client;

import com.massrelics.mirror.Reflection;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.WeakHashMap;

/** The reflection: your own skin, but see-through and a little green, like something in old glass. */
public class ReflectionRenderer extends EntityRenderer<Reflection, ReflectionRenderer.State> {
    public static class State extends EntityRenderState {
        EntityRenderState person;
        Identifier skin;
    }

    private static final Map<Reflection, Entity> PEOPLE = new WeakHashMap<>();

    public ReflectionRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override public State createRenderState() { return new State(); }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void extractRenderState(Reflection e, State s, float pt) {
        super.extractRenderState(e, s, pt);
        s.person = null;
        Entity person = PEOPLE.computeIfAbsent(e, k -> {
            Entity m = EntityTypes.MANNEQUIN.create(k.level(), EntitySpawnReason.LOAD);
            if (m != null) m.setId(-1 - k.getId());
            return m;
        });
        if (person == null) return;
        float yaw = e.getYRot(pt);
        person.snapTo(e.position(), yaw, 0);
        if (person instanceof LivingEntity l) l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = yaw;
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        if (!(dispatcher.extractEntity(person, pt) instanceof AvatarRenderState a)) return;
        a.nameTag = null;
        a.scoreText = null;
        a.skin = Minecraft.getInstance().playerSkinRenderCache().getOrDefault(e.profile()).playerSkin();
        float t = e.tickCount + pt, swing = t - e.swungAt;
        a.ageInTicks = t;
        a.walkAnimationPos = t * 0.12f; // drifting, not walking
        a.walkAnimationSpeed = 0.2f;
        a.xRot = 20;
        if (swing < 5) a.rightArmPose = swing < 2.5f ? HumanoidModel.ArmPose.THROW_TRIDENT : HumanoidModel.ArmPose.BLOCK;
        s.person = a;
        s.skin = dispatcher.getRenderer(a) instanceof LivingEntityRenderer r ? r.getTextureLocation(a) : null;
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.person != null && s.skin != null) StatueDrawer.draw(s.person, RenderTypes.entityTranslucent(s.skin), 0xB4C4FFD2, s.lightCoords, OverlayTexture.NO_OVERLAY, 1, ps, out, camera);
        super.submit(s, ps, out, camera);
    }
}
