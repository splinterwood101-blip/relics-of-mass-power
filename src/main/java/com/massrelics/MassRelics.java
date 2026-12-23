package com.massrelics;

import com.massrelics.hector.Hector;
import com.massrelics.hector.NightVisits;
import com.massrelics.net.Packets;
import com.massrelics.relic.PracticeRelicItem;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicKeeping;
import com.massrelics.relic.Relics;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.function.Supplier;

@Mod(MassRelics.ID)
public class MassRelics {
    public static final String ID = "massrelics";
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(ID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ID);
    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ID);
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    /** A relic's evolution, level and XP, kept on the item itself. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RelicData>> RELIC_DATA =
            COMPONENTS.registerComponentType("relic", b -> b.persistent(RelicData.CODEC).networkSynchronized(RelicData.STREAM_CODEC));

    /** The relics this player has bought: each can be bought only once. */
    public static final Supplier<AttachmentType<List<Identifier>>> OWNED = ATTACHMENTS.register("owned_relics",
            () -> AttachmentType.<List<Identifier>>builder(() -> List.of()).serialize(Identifier.CODEC.listOf().fieldOf("relics")).copyOnDeath().build());
    /** Relics held back when the player dies, handed over again when they respawn. */
    public static final Supplier<AttachmentType<List<ItemStack>>> KEPT = ATTACHMENTS.register("kept_relics",
            () -> AttachmentType.<List<ItemStack>>builder(() -> List.of()).serialize(ItemStack.CODEC.listOf().fieldOf("relics")).build());

    // fire can't burn him and he isn't saved with the world: he comes back by himself every night
    public static final DeferredHolder<EntityType<?>, EntityType<Hector>> HECTOR = ENTITIES.registerEntityType("hector", Hector::new, MobCategory.MISC,
            b -> b.sized(0.75f, 2.8f).eyeHeight(2.15f).fireImmune().noSave().noLootTable().clientTrackingRange(10));

    /** Stand-in for testing Hector's shop, levels and evolutions. It goes away once the first real relic is in. */
    public static final DeferredItem<PracticeRelicItem> PRACTICE_RELIC = ITEMS.registerItem("practice_relic", PracticeRelicItem::new);

    static final Supplier<CreativeModeTab> TAB = TABS.register("relics", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.massrelics"))
            .icon(() -> PRACTICE_RELIC.get().getDefaultInstance())
            .displayItems((p, out) -> Relics.ALL.forEach(r -> out.accept(r.item().get()))).build());

    public MassRelics(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        COMPONENTS.register(bus);
        ATTACHMENTS.register(bus);
        TABS.register(bus);
        bus.addListener(Packets::register);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(HECTOR.get(), Mob.createMobAttributes().build()));
        NeoForge.EVENT_BUS.addListener(NightVisits::tick);
        NeoForge.EVENT_BUS.addListener(RelicKeeping::drops);
        NeoForge.EVENT_BUS.addListener(RelicKeeping::respawn);
        NeoForge.EVENT_BUS.addListener(MassRelics::commands);
    }

    /** /massrelics forget: Hector forgets what you've bought, so you can test buying again (needs cheats) */
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal(ID).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("forget").executes(c -> {
                    c.getSource().getPlayerOrException().setData(OWNED, List.of());
                    c.getSource().sendSuccess(() -> Component.translatable("commands.massrelics.forget"), false);
                    return 1;
                })));
    }
}
