package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.net.Packets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/** Only loaded on the player's game, never on a server. */
@Mod(value = MassRelics.ID, dist = Dist.CLIENT)
public class ClientSetup {
    public ClientSetup(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(MassRelics.HECTOR.get(), HectorRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(MassRelics.LOOT_CHEST.get(), LootChestRenderer::new));
        bus.addListener((RegisterClientPayloadHandlersEvent e) -> e.register(Packets.OpenCatalog.TYPE, (p, ctx) -> {
            var gui = Minecraft.getInstance().gui;
            if (gui.screen() instanceof CatalogScreen open && open.hector == p.hector()) open.refresh(p.owned());
            else gui.setScreen(new CatalogScreen(p.hector(), p.owned()));
        }));
        bus.addListener((RegisterClientPayloadHandlersEvent e) -> e.register(Packets.OpenRumors.TYPE, (p, ctx) -> {
            var gui = Minecraft.getInstance().gui;
            if (gui.screen() instanceof RumorScreen open && open.villager == p.villager()) open.refresh(p);
            else gui.setScreen(new RumorScreen(p));
        }));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(MassRelics.ORE_STATUE.get(), StatueRenderer::new);
            e.registerEntityRenderer(MassRelics.LIVING_STATUE.get(), StatueRenderer::new);
        });
        bus.addListener((RegisterSpecialModelRendererEvent e) -> e.register(MassRelics.id("stone_glutton"), StoneGluttonModel.Unbaked.CODEC));
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.HOTBAR, MassRelics.id("hunger"), HungerHud::draw));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(MassRelics.PERFORMER.get(), PerformerRenderer::new);
            e.registerEntityRenderer(MassRelics.STAGE_PROP.get(), ThrownItemRenderer::new);
        });
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.HOTBAR, MassRelics.id("show"), ShowHud::draw));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(MassRelics.ICE_SHELL.get(), IceShellRenderer::new));
        bus.addListener((RegisterSpecialModelRendererEvent e) -> e.register(MassRelics.id("dragon_pepper"), DragonPepperModel.Unbaked.CODEC));
        bus.addListener((RegisterClientExtensionsEvent e) -> e.registerItem(new PepperPose(), MassRelics.DRAGON_PEPPER.get()));
        bus.addListener((RegisterRenderStateModifiersEvent e) -> e.registerAvatarEntityModifier(IceWings.STATE));
        bus.addListener((EntityRenderersEvent.AddLayers e) -> {
            for (var skin : e.getSkins()) {
                var r = e.getPlayerRenderer(skin);
                if (r != null) r.addLayer(new IceWings(r));
            }
        });
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.CROSSHAIR, MassRelics.id("sneeze"), SneezeHud::draw));
        NeoForge.EVENT_BUS.addListener(IceWings::glide);
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(MassRelics.MIRROR_FRAME.get(), MirrorFrameRenderer::new);
            e.registerEntityRenderer(MassRelics.REFLECTION.get(), ReflectionRenderer::new);
        });
        bus.addListener((RegisterClientPayloadHandlersEvent e) -> e.register(Packets.OpenMirror.TYPE, (p, ctx) -> {
            var gui = Minecraft.getInstance().gui;
            if (gui.screen() instanceof MirrorScreen open) open.refresh(p.builds());
            else gui.setScreen(new MirrorScreen(p.builds()));
        }));
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.HOTBAR, MassRelics.id("work"), WorkHud::draw));
        if (Boolean.getBoolean("massrelics.selfcheck")) SelfCheckHook.start();
    }

    /** The automatic in-game check that GitHub runs; its class is left out of the .jar you play with. */
    private static final class SelfCheckHook {
        static void start() {
            try { Class.forName("com.massrelics.dev.SelfCheck").getMethod("start").invoke(null); }
            catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }
}
