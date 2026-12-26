package com.massrelics;

import com.massrelics.chest.LootChest;
import com.massrelics.glutton.Glutton;
import com.massrelics.glutton.Hunger;
import com.massrelics.glutton.LivingStatue;
import com.massrelics.glutton.Mouth;
import com.massrelics.glutton.OreStatue;
import com.massrelics.glutton.StoneGluttonItem;
import com.massrelics.hector.Hector;
import com.massrelics.hector.NightVisits;
import com.massrelics.mirror.Blueprint;
import com.massrelics.mirror.EarthMirror;
import com.massrelics.mirror.EarthMirrorItem;
import com.massrelics.mirror.Job;
import com.massrelics.mirror.MirrorFrame;
import com.massrelics.mirror.MirrorState;
import com.massrelics.mirror.Reflection;
import com.massrelics.net.Packets;
import com.massrelics.relic.RelicItem;
import com.massrelics.relic.RelicCopies;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicKeeping;
import com.massrelics.relic.Relics;
import com.massrelics.sneeze.DragonPepperItem;
import com.massrelics.sneeze.IceShell;
import com.massrelics.sneeze.Sneeze;
import com.massrelics.sneeze.SneezeIce;
import com.massrelics.sneeze.Sniff;
import com.massrelics.stage.GreatDistractionItem;
import com.massrelics.stage.Performer;
import com.massrelics.stage.Show;
import com.massrelics.stage.StageProp;
import com.massrelics.tongue.Digs;
import com.massrelics.tongue.Kind;
import com.massrelics.tongue.LooseTongueItem;
import com.massrelics.tongue.RumorBook;
import com.massrelics.tongue.RumorShop;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Mod(MassRelics.ID)
public class MassRelics {
    public static final String ID = "massrelics";
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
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

    /** Which dig a rumor map belongs to, so the map can be used up when the dig is done. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> DIG_ID =
            COMPONENTS.registerComponentType("dig", b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));
    /** Which copy of a relic this is, so Hector can replace lost ones. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RelicCopies.Stamp>> STAMP =
            COMPONENTS.registerComponentType("stamp", b -> b.persistent(RelicCopies.Stamp.CODEC).networkSynchronized(RelicCopies.Stamp.STREAM_CODEC));
    public static final Supplier<AttachmentType<Map<String, RelicCopies.Entry>>> COPIES = ATTACHMENTS.register("relic_copies",
            () -> AttachmentType.<Map<String, RelicCopies.Entry>>builder(() -> Map.of()).serialize(Codec.unboundedMap(Codec.STRING, RelicCopies.Entry.CODEC).fieldOf("relics")).build());
    /** The loot a mini boss is carrying. */
    public static final Supplier<AttachmentType<List<ItemStack>>> BOSS_LOOT = ATTACHMENTS.register("boss_loot",
            () -> AttachmentType.<List<ItemStack>>builder(() -> List.of()).serialize(ItemStack.CODEC.listOf().fieldOf("loot")).build());
    public static final DeferredHolder<EntityType<?>, EntityType<LootChest>> LOOT_CHEST = ENTITIES.registerEntityType("loot_chest", LootChest::new, MobCategory.MISC,
            b -> b.sized(0.55f, 0.57f).fireImmune().noLootTable().clientTrackingRange(8));
    /** The Loose Tongue: today's rumors, how many deals were made, and the digs still open. */
    public static final Supplier<AttachmentType<RumorBook>> RUMORS = ATTACHMENTS.register("rumors",
            () -> AttachmentType.builder(() -> RumorBook.EMPTY).serialize(RumorBook.CODEC).copyOnDeath().build());

    public static final DeferredItem<LooseTongueItem> LOOSE_TONGUE = ITEMS.registerItem("loose_tongue", LooseTongueItem::new);

    /** The Stone Glutton: its animations on the item, its countdown on the player, and how far a mob has turned to stone. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Mouth>> MOUTH =
            COMPONENTS.registerComponentType("mouth", b -> b.persistent(Mouth.CODEC).networkSynchronized(Mouth.STREAM_CODEC));
    public static final Supplier<AttachmentType<Hunger>> HUNGER = ATTACHMENTS.register("hunger",
            () -> AttachmentType.builder(() -> Hunger.NONE).serialize(Hunger.CODEC).copyOnDeath().sync((holder, to) -> holder == to, Hunger.STREAM_CODEC).build());
    public static final Supplier<AttachmentType<Integer>> TURNING = ATTACHMENTS.register("turning", () -> AttachmentType.builder(() -> 0).build());
    public static final DeferredHolder<EntityType<?>, EntityType<OreStatue>> ORE_STATUE = ENTITIES.registerEntityType("ore_statue", OreStatue::new, MobCategory.MISC,
            b -> b.sized(0.6f, 1.95f).fireImmune().noLootTable().clientTrackingRange(8));
    public static final DeferredHolder<EntityType<?>, EntityType<LivingStatue>> LIVING_STATUE = ENTITIES.registerEntityType("living_statue", LivingStatue::new, MobCategory.MONSTER,
            b -> b.sized(0.6f, 1.95f).fireImmune().noLootTable().clientTrackingRange(8));
    public static final DeferredItem<StoneGluttonItem> STONE_GLUTTON = ITEMS.registerItem("stone_glutton", StoneGluttonItem::new);

    /** The Great Distraction: the clone, what flies around it, and when the player's next show may start. */
    public static final Supplier<AttachmentType<Show>> SHOW = ATTACHMENTS.register("show",
            () -> AttachmentType.builder(() -> Show.NONE).serialize(Show.CODEC).copyOnDeath().sync((holder, to) -> holder == to, Show.STREAM_CODEC).build());
    public static final DeferredHolder<EntityType<?>, EntityType<Performer>> PERFORMER = ENTITIES.registerEntityType("performer", Performer::new, MobCategory.MISC,
            b -> b.sized(0.6f, 1.8f).eyeHeight(1.62f).fireImmune().noSave().noLootTable().clientTrackingRange(8));
    public static final DeferredHolder<EntityType<?>, EntityType<StageProp>> STAGE_PROP = ENTITIES.registerEntityType("stage_prop", StageProp::new, MobCategory.MISC,
            b -> b.sized(0.25f, 0.25f).noSave().noLootTable().clientTrackingRange(4).updateInterval(5));
    public static final DeferredItem<Item> BANANA_PEEL = ITEMS.registerSimpleItem("banana_peel"), TOMATO = ITEMS.registerSimpleItem("tomato");
    public static final DeferredItem<GreatDistractionItem> GREAT_DISTRACTION = ITEMS.registerItem("great_distraction", GreatDistractionItem::new);

    /** The Dragon Pepper: its animations on the item, its ice, frozen mobs, and the player's wings (0: none, 1: folded, 2: gliding). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Sniff>> SNIFF = COMPONENTS.registerComponentType("sniff", b -> b.networkSynchronized(Sniff.STREAM_CODEC));
    public static final DeferredBlock<SneezeIce> SNEEZE_ICE = BLOCKS.registerBlock("sneeze_ice", SneezeIce::new,
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.FROSTED_ICE).friction(0.989f).noLootTable());
    public static final DeferredHolder<EntityType<?>, EntityType<IceShell>> ICE_SHELL = ENTITIES.registerEntityType("ice_shell", IceShell::new, MobCategory.MISC,
            b -> b.sized(1, 2).fireImmune().noSave().noLootTable().clientTrackingRange(6).updateInterval(1));
    public static final Supplier<AttachmentType<Integer>> WINGS = ATTACHMENTS.register("wings", () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    public static final DeferredItem<DragonPepperItem> DRAGON_PEPPER = ITEMS.registerItem("dragon_pepper", DragonPepperItem::new);

    /** The Earth Mirror: how it's set, what the reflection is doing, the builds it remembers, and what you see of it. */
    public static final Supplier<AttachmentType<MirrorState>> MIRROR = ATTACHMENTS.register("mirror", () -> AttachmentType.builder(() -> MirrorState.NEW).serialize(MirrorState.CODEC).copyOnDeath()
            .sync((holder, to) -> holder == to, ByteBufCodecs.fromCodecWithRegistries(MirrorState.CODEC.codec())).build());
    public static final Supplier<AttachmentType<Job>> JOB = ATTACHMENTS.register("mirror_job", () -> AttachmentType.builder(() -> Job.NO_JOB).serialize(Job.CODEC).copyOnDeath()
            .sync((holder, to) -> holder == to, ByteBufCodecs.fromCodecWithRegistries(Job.CODEC.codec())).build());
    public static final Supplier<AttachmentType<List<Blueprint>>> BLUEPRINTS = ATTACHMENTS.register("blueprints", () -> AttachmentType.<List<Blueprint>>builder(() -> List.of())
            .serialize(Blueprint.CODEC.listOf().fieldOf("builds")).copyOnDeath().build());
    public static final DeferredHolder<EntityType<?>, EntityType<MirrorFrame>> MIRROR_FRAME = ENTITIES.registerEntityType("mirror_frame", MirrorFrame::new, MobCategory.MISC,
            b -> b.sized(0.1f, 0.1f).fireImmune().noSave().noLootTable().clientTrackingRange(10).updateInterval(2));
    public static final DeferredHolder<EntityType<?>, EntityType<Reflection>> REFLECTION = ENTITIES.registerEntityType("reflection", Reflection::new, MobCategory.MISC,
            b -> b.sized(0.6f, 1.8f).eyeHeight(1.62f).fireImmune().noSave().noLootTable().clientTrackingRange(8).updateInterval(1));
    public static final DeferredItem<EarthMirrorItem> EARTH_MIRROR = ITEMS.registerItem("earth_mirror", EarthMirrorItem::new);

    static final Supplier<CreativeModeTab> TAB = TABS.register("relics", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.massrelics"))
            .icon(() -> LOOSE_TONGUE.get().getDefaultInstance())
            .displayItems((p, out) -> Relics.ALL.forEach(r -> out.accept(r.item().get()))).build());

    public MassRelics(IEventBus bus) {
        BLOCKS.register(bus);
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
        NeoForge.EVENT_BUS.addListener(RumorShop::rightClick);
        NeoForge.EVENT_BUS.addListener(Digs::tick);
        NeoForge.EVENT_BUS.addListener(Digs::bossDrops);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(LIVING_STATUE.get(), LivingStatue.attributes().build()));
        NeoForge.EVENT_BUS.addListener(Glutton::tick);
        NeoForge.EVENT_BUS.addListener(Glutton::death);
        NeoForge.EVENT_BUS.addListener(Glutton::hit);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(PERFORMER.get(), Mob.createMobAttributes().build()));
        NeoForge.EVENT_BUS.addListener(GreatDistractionItem::tick);
        NeoForge.EVENT_BUS.addListener(Performer::noTargets);
        NeoForge.EVENT_BUS.addListener(Performer::loot);
        NeoForge.EVENT_BUS.addListener(Sneeze::tick);
        NeoForge.EVENT_BUS.addListener(Sneeze::damage);
        NeoForge.EVENT_BUS.addListener(Sneeze::fall);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(REFLECTION.get(), Mob.createMobAttributes().build()));
        NeoForge.EVENT_BUS.addListener(EarthMirror::tick);
        NeoForge.EVENT_BUS.addListener(EarthMirror::placed);
        NeoForge.EVENT_BUS.addListener(EarthMirror::broken);
        NeoForge.EVENT_BUS.addListener(EarthMirror::spawns);
        NeoForge.EVENT_BUS.addListener(MassRelics::commands);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> mapCommand() {
        var map = Commands.literal("map");
        for (Kind kind : Kind.values())
            map.then(Commands.literal(kind.name).executes(c -> {
                var p = c.getSource().getPlayerOrException();
                RumorBook.Offer offer = p.level().dimensionType().hasSkyLight() ? RumorShop.offer(p, new RelicData(RelicData.MAX_EVOLUTION, 1, 0), kind) : null;
                if (offer == null) {
                    c.getSource().sendFailure(Component.translatable("commands.massrelics.no_place"));
                    return 0;
                }
                RumorShop.deal(p, offer);
                return 1;
            }));
        return map;
    }

    /**
     * For testing, needs cheats. /massrelics forget: Hector forgets what you've bought. /massrelics xp 100: gives the relic
     * in your hand XP. /massrelics newday: new rumors and deals, the Stone Glutton
     * stops resting and the Great Distraction is ready. /massrelics map pale: a free map of that kind.
     */
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal(ID).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("forget").executes(c -> {
                    c.getSource().getPlayerOrException().setData(OWNED, List.of());
                    c.getSource().sendSuccess(() -> Component.translatable("commands.massrelics.forget"), false);
                    return 1;
                }))
                .then(Commands.literal("newday").executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    p.setData(RUMORS, p.getData(RUMORS).newDay(-1));
                    if (p.getData(HUNGER).phase() == Hunger.RESTING) p.setData(HUNGER, Hunger.NONE);
                    GreatDistractionItem.ready(p);
                    c.getSource().sendSuccess(() -> Component.translatable("commands.massrelics.newday"), false);
                    return 1;
                }))
                .then(mapCommand())
                .then(Commands.literal("xp").then(Commands.argument("amount", IntegerArgumentType.integer(1)).executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    if (!(p.getMainHandItem().getItem() instanceof RelicItem)) {
                        c.getSource().sendFailure(Component.translatable("commands.massrelics.no_relic"));
                        return 0;
                    }
                    RelicItem.gainXp(p, p.getMainHandItem(), IntegerArgumentType.getInteger(c, "amount"));
                    return 1;
                }))));
    }
}
