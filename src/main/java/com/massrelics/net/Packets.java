package com.massrelics.net;

import com.massrelics.MassRelics;
import com.massrelics.hector.Hector;
import com.massrelics.mirror.EarthMirror;
import com.massrelics.tongue.RumorBook;
import com.massrelics.tongue.RumorShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

public final class Packets {
    /** To the player: open (or refresh) Hector's catalog, with the relics they already own. */
    public record OpenCatalog(int hector, List<Identifier> owned) implements CustomPacketPayload {
        public static final Type<OpenCatalog> TYPE = new Type<>(MassRelics.id("open_catalog"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenCatalog> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenCatalog::hector, Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), OpenCatalog::owned, OpenCatalog::new);
        @Override public Type<OpenCatalog> type() { return TYPE; }
    }

    /** To the server: buy this relic from this Hector. */
    public record BuyRelic(int hector, Identifier relic) implements CustomPacketPayload {
        public static final Type<BuyRelic> TYPE = new Type<>(MassRelics.id("buy_relic"));
        static final StreamCodec<RegistryFriendlyByteBuf, BuyRelic> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BuyRelic::hector, Identifier.STREAM_CODEC, BuyRelic::relic, BuyRelic::new);
        @Override public Type<BuyRelic> type() { return TYPE; }
    }

    /** To the player: open (or refresh) a villager's rumors. */
    public record OpenRumors(int villager, List<RumorBook.Offer> offers, int dealsLeft) implements CustomPacketPayload {
        public static final Type<OpenRumors> TYPE = new Type<>(MassRelics.id("open_rumors"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenRumors> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenRumors::villager, RumorBook.Offer.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()), OpenRumors::offers,
                ByteBufCodecs.VAR_INT, OpenRumors::dealsLeft, OpenRumors::new);
        @Override public Type<OpenRumors> type() { return TYPE; }
    }

    /** To the server: buy the map for this rumor. */
    public record BuyMap(int villager, int offer) implements CustomPacketPayload {
        public static final Type<BuyMap> TYPE = new Type<>(MassRelics.id("buy_map"));
        static final StreamCodec<RegistryFriendlyByteBuf, BuyMap> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BuyMap::villager, ByteBufCodecs.VAR_INT, BuyMap::offer, BuyMap::new);
        @Override public Type<BuyMap> type() { return TYPE; }
    }

    /** To the player: open (or refresh) the Earth Mirror's menu, with the builds it remembers. */
    public record OpenMirror(List<String> builds) implements CustomPacketPayload {
        public static final Type<OpenMirror> TYPE = new Type<>(MassRelics.id("open_mirror"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenMirror> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()), OpenMirror::builds, OpenMirror::new);
        @Override public Type<OpenMirror> type() { return TYPE; }
    }

    /** To the server: something was chosen in the Earth Mirror's menu. */
    public record MirrorAction(int what, int arg, String item) implements CustomPacketPayload {
        public static final Type<MirrorAction> TYPE = new Type<>(MassRelics.id("mirror_action"));
        static final StreamCodec<RegistryFriendlyByteBuf, MirrorAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MirrorAction::what, ByteBufCodecs.VAR_INT, MirrorAction::arg, ByteBufCodecs.STRING_UTF8, MirrorAction::item, MirrorAction::new);
        @Override public Type<MirrorAction> type() { return TYPE; }
    }

    public static void openMirror(ServerPlayer player, List<String> builds) { PacketDistributor.sendToPlayer(player, new OpenMirror(builds)); }

    public static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1")
                .playToClient(OpenCatalog.TYPE, OpenCatalog.CODEC) // handled in client/ClientSetup
                .playToServer(BuyRelic.TYPE, BuyRelic.CODEC, (p, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer sp && sp.level().getEntity(p.hector()) instanceof Hector h) h.sell(sp, p.relic());
                })
                .playToClient(OpenRumors.TYPE, OpenRumors.CODEC)
                .playToServer(BuyMap.TYPE, BuyMap.CODEC, (p, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer sp) RumorShop.buy(sp, p.villager(), p.offer());
                })
                .playToClient(OpenMirror.TYPE, OpenMirror.CODEC)
                .playToServer(MirrorAction.TYPE, MirrorAction.CODEC, (p, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer sp) EarthMirror.action(sp, p.what(), p.arg(), p.item());
                });
    }

    public static void openCatalog(ServerPlayer player, Hector hector) {
        PacketDistributor.sendToPlayer(player, new OpenCatalog(hector.getId(), player.getData(MassRelics.OWNED)));
    }

    public static void openRumors(ServerPlayer player, int villager, List<RumorBook.Offer> offers, int dealsLeft) {
        PacketDistributor.sendToPlayer(player, new OpenRumors(villager, offers, dealsLeft));
    }

    private Packets() {}
}
