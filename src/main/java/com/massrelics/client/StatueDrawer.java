package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.glutton.Ore;
import com.massrelics.glutton.Statue;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Draws any mob as an ore statue: asks the game to draw that mob, and swaps its skin for the ore block's own picture. */
final class StatueDrawer {
    private static final Map<Entity, Entity> MODELS = new WeakHashMap<>();
    private static final Map<String, Identifier> SKINS = new HashMap<>();

    /** The mob standing in for this statue, frozen, or null when its shape isn't known. */
    static EntityRenderState extract(Entity statue, Statue look, float yaw, float pt) {
        Entity model = MODELS.computeIfAbsent(statue, s -> {
            EntityType<?> type = Statue.type(look.shape());
            Entity m = type == null ? null : type.create(s.level(), EntitySpawnReason.LOAD);
            if (m != null) m.setId(-1 - s.getId()); // it's never in the world, but the game wants a number before drawing it
            return m;
        });
        if (model == null) return null;
        model.snapTo(statue.position(), yaw, 0);
        if (model instanceof LivingEntity l) {
            l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = yaw;
        }
        EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(model, pt);
        state.nameTag = null;
        return state;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void draw(EntityRenderState model, Identifier skin, int light, int overlay, float scale, PoseStack ps, SubmitNodeCollector out, CameraRenderState camera) {
        if (model == null) return;
        model.lightCoords = light;
        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(model);
        ps.pushPose();
        ps.scale(scale, scale, scale);
        renderer.submit(model, ps, new InOre(out, RenderTypes.entityCutout(skin), light, overlay), camera);
        ps.popPose();
    }

    /** The ore's picture, repeated 4 by 4 so it isn't stretched over a whole mob. */
    static Identifier skin(Ore ore, boolean deepslate) {
        String path = ore.texture(deepslate);
        return SKINS.computeIfAbsent(path, p -> {
            Identifier id = MassRelics.id("statue/" + p.substring(p.lastIndexOf('/') + 1, p.length() - 4));
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(Identifier.withDefaultNamespace(p)); NativeImage one = NativeImage.read(in)) {
                int w = one.getWidth(), h = Math.min(one.getHeight(), w);
                NativeImage all = new NativeImage(w * 4, h * 4, false);
                for (int x = 0; x < w * 4; x++) for (int y = 0; y < h * 4; y++) all.setPixel(x, y, one.getPixel(x % w, y % h) | 0xFF000000);
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "ore statue", all));
            } catch (java.io.IOException e) {
                return Identifier.withDefaultNamespace(p);
            }
            return id;
        });
    }

    /** Lets only the mob's body through, in ore. Clothes, eyes, held items, shadows and names are left out. */
    private static final class InOre implements SubmitNodeCollector {
        private final SubmitNodeCollector out;
        private final RenderType ore;
        private final int light, overlay;
        private boolean drawn;

        InOre(SubmitNodeCollector out, RenderType ore, int light, int overlay) {
            this.out = out;
            this.ore = ore;
            this.light = light;
            this.overlay = overlay;
        }

        @Override public OrderedSubmitNodeCollector order(int order) { return this; }

        @Override
        public <S> void submitModel(Model<? super S> model, S state, PoseStack ps, RenderType type, int l, int o, int colour, UvMapping uv, int outline) {
            if (drawn) return;
            drawn = true;
            out.submitModel(model, state, ps, ore, light, overlay, -1, null, 0);
        }

        @Override public void submitShadow(PoseStack ps, float f, List<EntityRenderState.ShadowPiece> l) {}
        @Override public void submitNameTag(PoseStack ps, Vec3 v, int i, Component c, boolean b, int j, CameraRenderState s) {}
        @Override public void submitText(PoseStack ps, float x, float y, FormattedCharSequence t, boolean b, Font.DisplayMode m, int i, int j, int k, int l) {}
        @Override public void submitTextBackground(PoseStack ps, float a, float b, float c, float d, int i, Font.DisplayMode m, int j) {}
        @Override public void submitFlame(PoseStack ps, EntityRenderState s, Quaternionf q) {}
        @Override public void submitLeash(PoseStack ps, EntityRenderState.LeashState s) {}
        @Override public <S> void submitCrumblingOverlay(Model<? super S> m, S s, PoseStack ps, RenderType t, int i, int j, int k, ModelFeatureRenderer.CrumblingOverlay c) {}
        @Override public void submitMovingBlock(PoseStack ps, MovingBlockRenderState s, int i) {}
        @Override public void submitBlockModel(PoseStack ps, RenderType t, List<BlockStateModelPart> l, int[] a, int i, int j, int k) {}
        @Override public void submitBreakingBlockModel(PoseStack ps, List<BlockStateModelPart> l, int i, boolean b) {}
        @Override public void submitShapeOutline(PoseStack ps, VoxelShape s, RenderType t, int i, float f, boolean b) {}
        @Override public void submitItem(PoseStack ps, ItemDisplayContext c, int i, int j, int k, int[] a, ItemQuads q, ItemStackRenderState.FoilType f) {}
        @Override public void submitCustomGeometry(PoseStack ps, RenderType t, SubmitNodeCollector.CustomGeometryRenderer r) {}
        @Override public void submitQuadParticleGroup(QuadParticleRenderState s) {}
        @Override public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group g, CameraRenderState s, boolean b) {}
    }

    private StatueDrawer() {}
}
