package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.mirror.MirrorFrame;
import com.massrelics.mirror.MirrorState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The glowing line in the middle of the chunk, where your next block will be mirrored, and the area you've chosen. */
public class MirrorFrameRenderer extends EntityRenderer<MirrorFrame, MirrorFrameRenderer.State> {
    private record Box(AABB at, int colour, boolean filled) {}
    public static class State extends EntityRenderState { final List<Box> boxes = new ArrayList<>(); }

    private static final Identifier GLOW = MassRelics.id("textures/entity/glow.png");
    private static final int GREEN = 0x35F04A, GOLD = 0xF2E024, WHITE = 0xE8FFF0;

    public MirrorFrameRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override public State createRenderState() { return new State(); }
    @Override protected boolean affectedByCulling(MirrorFrame e) { return false; }

    @Override
    public void extractRenderState(MirrorFrame e, State s, float pt) {
        super.extractRenderState(e, s, pt);
        s.boxes.clear();
        float pulse = 0.5f + 0.5f * Mth.sin((e.tickCount + pt) * 0.08f);
        if (e.on()) {
            double r = e.big() ? 24 : 8;
            if (e.mode() != MirrorState.NORTH_SOUTH) line(s, new AABB(0, 0, -r, 0, 5, r), pulse);
            if (e.mode() != MirrorState.EAST_WEST) line(s, new AABB(-r, 0, 0, r, 5, 0), pulse);
            edges(s, new AABB(-r, 0.02, -r, r, 0.02, r), 0.02, 0x70000000 | GREEN);
        }
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || p.getId() != e.owner()) return;
        MirrorState m = p.getData(MassRelics.MIRROR);
        Vec3 off = new Vec3(-s.x, -s.y, -s.z);
        if (e.on() && m.on() && (p.getMainHandItem().getItem() instanceof BlockItem || p.getOffhandItem().getItem() instanceof BlockItem)
                && Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos at = p.level().getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
            if (m.covers(at)) for (MirrorState.Flip f : m.flips()) edges(s, new AABB(f.pos(m, at)).move(off), 0.02, 0xC0000000 | WHITE);
        }
        BlockPos aim = p.pick(32, pt, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK ? h.getBlockPos() : null;
        BlockPos a = m.a().orElse(m.picking() == MirrorState.FIRST ? aim : null), b = m.b().orElse(m.picking() == MirrorState.SECOND ? aim : a);
        if (a != null) area(s, new AABB(Vec3.atLowerCornerOf(BlockPos.min(a, b == null ? a : b)), Vec3.atLowerCornerOf(BlockPos.max(a, b == null ? a : b).offset(1, 1, 1))).move(off), pulse);
        if (m.picking() == MirrorState.SPOT && p.pick(32, pt, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
            BlockPos c = MirrorState.corner(h.getBlockPos().relative(h.getDirection()), m.size(), 0);
            area(s, new AABB(Vec3.atLowerCornerOf(c), Vec3.atLowerCornerOf(c.offset(m.size()))).move(off), pulse);
        }
    }

    private static void line(State s, AABB pane, float pulse) {
        s.boxes.add(new Box(pane, (int) (16 + 14 * pulse) << 24 | WHITE, false));
        for (double y : new double[]{0.02, 2.5, 5}) s.boxes.add(new Box(new AABB(pane.minX, y, pane.minZ, pane.maxX, y, pane.maxZ).inflate(0.025), (int) (150 + 90 * pulse) << 24 | (y == 2.5 ? GREEN : GOLD), true));
        s.boxes.add(new Box(new AABB(pane.minX, 0, pane.minZ, pane.minX, 5, pane.minZ).inflate(0.04), 0xE0000000 | GOLD, true));
        s.boxes.add(new Box(new AABB(pane.maxX, 0, pane.maxZ, pane.maxX, 5, pane.maxZ).inflate(0.04), 0xE0000000 | GOLD, true));
    }

    private static void area(State s, AABB box, float pulse) {
        box = box.inflate(0.01);
        s.boxes.add(new Box(box, (int) (22 + 16 * pulse) << 24 | GREEN, true));
        edges(s, box, 0.025, 0xE0000000 | GOLD);
    }

    /** The twelve edges of a box, as thin bars. */
    private static void edges(State s, AABB b, double w, int colour) {
        double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            s.boxes.add(new Box(new AABB(b.minX, ys[i], zs[j], b.maxX, ys[i], zs[j]).inflate(w), colour, true));
            s.boxes.add(new Box(new AABB(xs[i], ys[j], b.minZ, xs[i], ys[j], b.maxZ).inflate(w), colour, true));
            if (b.maxY > b.minY) s.boxes.add(new Box(new AABB(xs[i], b.minY, zs[j], xs[i], b.maxY, zs[j]).inflate(w), colour, true));
        }
    }

    @Override
    public void submit(State s, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        List<Box> boxes = List.copyOf(s.boxes);
        if (!boxes.isEmpty()) out.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(GLOW), (pose, vc) -> {
            for (Box b : boxes) {
                float x0 = (float) b.at.minX, y0 = (float) b.at.minY, z0 = (float) b.at.minZ, x1 = (float) b.at.maxX, y1 = (float) b.at.maxY, z1 = (float) b.at.maxZ;
                int c = b.colour;
                if (b.filled || x0 != x1) {
                    quad(vc, pose, c, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
                    if (b.filled) quad(vc, pose, c, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
                }
                if (b.filled || z0 != z1) {
                    quad(vc, pose, c, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
                    if (b.filled) quad(vc, pose, c, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
                }
                if (!b.filled) continue;
                quad(vc, pose, c, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
                quad(vc, pose, c, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0);
            }
        });
        super.submit(s, ps, out, camera);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, int c, float... v) {
        for (int i = 0; i < 12; i += 3)
            vc.addVertex(pose, v[i], v[i + 1], v[i + 2]).setColor(c).setUv(i / 3 % 3 == 0 ? 0 : 1, i < 6 ? 0 : 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
