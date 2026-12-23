package com.massrelics.relic;

import com.massrelics.MassRelics;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** What every relic shares: levels, evolutions, the tooltip, and being impossible to destroy when dropped. */
public class RelicItem extends Item {
    public RelicItem(Properties p) {
        super(p.stacksTo(1).fireResistant().rarity(Rarity.EPIC).component(MassRelics.RELIC_DATA.get(), RelicData.NEW));
    }

    public static RelicData data(ItemStack stack) { return stack.getOrDefault(MassRelics.RELIC_DATA.get(), RelicData.NEW); }

    /** Call this when the relic does its own thing. */
    public static void gainXp(ServerPlayer player, ItemStack stack, int amount) {
        RelicData old = data(stack);
        if (old.maxed()) return;
        RelicData now = old.plus(amount);
        stack.set(MassRelics.RELIC_DATA.get(), now);
        RelicCopies.remember(player, stack);
        if (now.evolution() > old.evolution()) {
            player.sendSystemMessage(Component.translatable("relic.massrelics.evolved", stack.getHoverName(), now.evolution()).withStyle(ChatFormatting.GOLD));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.1f);
        } else if (now.level() > old.level()) {
            player.sendOverlayMessage(Component.translatable("relic.massrelics.level_up", stack.getHoverName(), now.level()).withStyle(ChatFormatting.YELLOW));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4f, 1.5f);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        RelicData d = data(stack);
        out.accept(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        out.accept(Component.translatable("relic.massrelics.evolution", d.evolution(), RelicData.MAX_EVOLUTION).withStyle(ChatFormatting.GOLD));
        out.accept((d.maxed() ? Component.translatable("relic.massrelics.maxed")
                : Component.translatable("relic.massrelics.level", d.level(), d.xp(), d.needed())).withStyle(ChatFormatting.YELLOW));
        stats(d, out);
    }

    /** The relic's own stats and the powers it has evolved, for its tooltip. */
    protected void stats(RelicData d, Consumer<Component> out) {}

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        if (!(entity instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (RelicCopies.old(level.getServer(), stack)) RelicCopies.crumble(p, stack);
        else RelicCopies.remember(p, stack);
    }

    @Override public boolean isFoil(ItemStack stack) { return data(stack).maxed() || super.isFoil(stack); }

    /** On the ground it never disappears, and lava, cactus and explosions can't touch it. */
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!entity.level().isClientSide() && !entity.isPermanentlyInvulnerable()) {
            entity.setPermanentlyInvulnerable(true);
            entity.setUnlimitedLifetime();
        }
        return false;
    }
}
