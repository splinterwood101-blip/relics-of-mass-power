package com.massrelics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A Blockbench model with bones and animations, made into plain numbers by tools/models.py and played here (no GeckoLib needed). */
public final class Rig {
    /** channels[bone] = {position, rotation, scale}, each null or {time, x, y, z, time, x, y, z, ...} (seconds, pixels, degrees) */
    public record Anim(float length, boolean loop, float[][][] channels) {}

    private final String[] names;
    private final float[][] pivot, quads;
    private final List<List<Integer>> children = new ArrayList<>();
    private final List<Integer> roots = new ArrayList<>();
    public final Map<String, Anim> anims;

    Rig(String[] names, int[] parent, float[][] pivot, float[][] quads, Map<String, Anim> anims) {
        this.names = names;
        this.pivot = pivot;
        this.quads = quads;
        this.anims = anims;
        for (int i = 0; i < parent.length; i++) children.add(new ArrayList<>());
        for (int i = 0; i < parent.length; i++) (parent[i] < 0 ? roots : children.get(parent[i])).add(i);
    }

    /** Draws the model, in pixels. The "head" bone also turns by headYaw and headPitch degrees. */
    public void render(PoseStack ps, VertexConsumer vc, int light, int overlay, Anim anim, float time, float headYaw, float headPitch) {
        float t = anim.loop() ? time % anim.length() : Math.min(time, anim.length());
        for (int r : roots) bone(r, ps, vc, light, overlay, anim, t, headYaw, headPitch);
    }

    private void bone(int i, PoseStack ps, VertexConsumer vc, int light, int overlay, Anim anim, float t, float headYaw, float headPitch) {
        ps.pushPose();
        float[][] ch = anim.channels()[i];
        float[] pos = sample(ch[0], t, 0), rot = sample(ch[1], t, 0), scl = sample(ch[2], t, 1), pv = pivot[i];
        ps.translate(pos[0] + pv[0], pos[1] + pv[1], pos[2] + pv[2]);
        if (names[i].equals("head")) {
            ps.rotateDegrees(Axis.YP, headYaw);
            ps.rotateDegrees(Axis.XP, headPitch);
        }
        if (rot[2] != 0) ps.rotateDegrees(Axis.ZP, rot[2]);
        if (rot[1] != 0) ps.rotateDegrees(Axis.YP, rot[1]);
        if (rot[0] != 0) ps.rotateDegrees(Axis.XP, rot[0]);
        if (scl[0] != 1 || scl[1] != 1 || scl[2] != 1) ps.scale(scl[0], scl[1], scl[2]);
        ps.translate(-pv[0], -pv[1], -pv[2]);
        PoseStack.Pose pose = ps.last();
        float[] q = quads[i];
        for (int k = 0; k < q.length; k += 8)
            vc.addVertex(pose, q[k], q[k + 1], q[k + 2]).setColor(-1).setUv(q[k + 3], q[k + 4]).setOverlay(overlay).setLight(light)
                    .setNormal(pose, q[k + 5], q[k + 6], q[k + 7]);
        for (int c : children.get(i)) bone(c, ps, vc, light, overlay, anim, t, headYaw, headPitch);
        ps.popPose();
    }

    private static float[] sample(float[] k, float t, float none) {
        if (k == null || k.length == 0) return new float[]{none, none, none};
        if (t <= k[0]) return new float[]{k[1], k[2], k[3]};
        for (int i = 0; i + 4 < k.length; i += 4) {
            float t0 = k[i], t1 = k[i + 4];
            if (t <= t1) {
                float f = t1 > t0 ? (t - t0) / (t1 - t0) : 1;
                return new float[]{k[i + 1] + (k[i + 5] - k[i + 1]) * f, k[i + 2] + (k[i + 6] - k[i + 2]) * f, k[i + 3] + (k[i + 7] - k[i + 3]) * f};
            }
        }
        int n = k.length - 4;
        return new float[]{k[n + 1], k[n + 2], k[n + 3]};
    }
}
