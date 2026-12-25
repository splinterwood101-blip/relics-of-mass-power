package com.massrelics.client;

import com.massrelics.sneeze.DragonPepperItem;
import com.massrelics.sneeze.Sniff;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** The player's part of the act: one hand holds the mill under the nose, the other turns the crank, the head tips back, and CHOO. */
public final class PepperPose implements IClientItemExtensions {
    /** Added to the game's list of arm poses by META-INF/enumextensions.json. */
    @SuppressWarnings("unused")
    public static final EnumProxy<HumanoidModel.ArmPose> PARAMS = new EnumProxy<>(HumanoidModel.ArmPose.class, true, true, (IArmPoseTransformer) PepperPose::pose);

    static double now(float pt) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime() + pt;
    }

    /** The crank's angle in degrees: slow at first, faster and faster. */
    static float crank(float ticks) {
        float s = ticks / 20;
        return 360 * (0.9f * s + 0.7f * s * s);
    }

    private static void pose(HumanoidModel<?> model, HumanoidRenderState state, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT;
        int s = right ? 1 : -1;
        ItemStack stack = right ? state.rightHandItemStack : state.leftHandItemStack;
        if (!(stack.getItem() instanceof DragonPepperItem)) return;
        ModelPart holds = right ? model.rightArm : model.leftArm, turns = right ? model.leftArm : model.rightArm;
        Sniff sniff = DragonPepperItem.sniff(stack);
        double now = now(state.partialTick);
        float ticks = sniff.cranking(now), choo = sniff.sneezing(now);
        if (ticks >= 0) {
            float in = Math.min(1, ticks / 5), charge = Math.min(1, ticks / 30), a = (float) Math.toRadians(crank(ticks));
            float shake = charge > 0.7f ? Mth.sin(ticks * 2.4f) * 0.05f * charge : 0;
            float look = model.head.xRot;
            model.head.xRot = look - 0.5f * charge * charge + shake;
            holds.xRot = Mth.lerp(in, holds.xRot, -1.5f + look * 0.6f);
            holds.yRot = Mth.lerp(in, holds.yRot, -0.52f * s + model.head.yRot * 0.6f);
            holds.zRot = 0;
            turns.xRot = Mth.lerp(in, turns.xRot, -1.42f + look * 0.6f + Mth.sin(a) * 0.2f);
            turns.yRot = Mth.lerp(in, turns.yRot, 0.42f * s + model.head.yRot * 0.6f + Mth.cos(a) * 0.17f);
            turns.zRot = 0;
        } else if (choo > 0) { // the whole body goes with it
            float k = choo * choo;
            model.head.xRot += 0.95f * k;
            model.body.xRot += 0.35f * k;
            holds.xRot = Mth.lerp(k, -0.3f, 0.75f);
            turns.xRot = Mth.lerp(k, 0, 0.9f);
            holds.zRot = 0.45f * s * k;
            turns.zRot = -0.6f * s * k;
        }
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        Sniff s = DragonPepperItem.sniff(stack);
        return s.since() > 0 || s.sneezing(now(0)) > 0 ? PARAMS.getValue() : null;
    }

    /** First person: the mill comes up in front of your face, shakes harder and harder, and jerks away with the sneeze. */
    @Override
    public boolean applyForgeHandTransform(PoseStack ps, PlayerRenderState player, HumanoidArm arm, ItemStack stack, float pt, float equip, float swing) {
        Sniff sniff = DragonPepperItem.sniff(stack);
        double now = now(pt);
        float ticks = sniff.cranking(now), choo = sniff.sneezing(now);
        int s = arm == HumanoidArm.RIGHT ? 1 : -1;
        if (ticks < 0 && choo <= 0) { // just held: like any item, but smaller
            ps.translate(s * 0.56f, -0.5f - equip * 0.6f + Mth.sin(swing * Mth.PI) * 0.1f, -0.75f - Mth.sin(swing * Mth.PI) * 0.2f);
            ps.rotateDegrees(Axis.XP, -35 * Mth.sin(swing * Mth.PI));
            ps.scale(0.72f, 0.72f, 0.72f);
            return true;
        }
        float in = ticks >= 0 ? Mth.clamp(ticks / 5, 0, 1) : choo * choo, charge = Math.max(0, Math.min(1, ticks / 30));
        in = in * in * (3 - 2 * in);
        float shake = charge * charge * 0.012f;
        ps.translate(s * Mth.lerp(in, 0.56f, 0.14f) + Mth.sin(ticks * 2.3f) * shake, Mth.lerp(in, -0.52f, -0.24f) - equip * 0.6f + Mth.cos(ticks * 2.9f) * shake, Mth.lerp(in, -0.72f, -1.0f));
        if (ticks < 0) { // thrown down and forward
            ps.translate(0, -0.25f * choo, -0.45f * choo);
            ps.rotateDegrees(Axis.XP, -55 * choo);
        } else {
            ps.rotateDegrees(Axis.YP, s * 20 * in); // its nose to yours, turned just enough to see the crank go round behind it
            ps.rotateDegrees(Axis.XP, -16 * in);
        }
        ps.scale(0.8f, 0.8f, 0.8f);
        return true;
    }
}
