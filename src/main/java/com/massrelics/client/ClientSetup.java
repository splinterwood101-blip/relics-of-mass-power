package com.massrelics.client;

import com.massrelics.MassRelics;
import com.massrelics.net.Packets;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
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
