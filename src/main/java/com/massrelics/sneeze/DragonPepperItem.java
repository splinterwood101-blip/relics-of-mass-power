package com.massrelics.sneeze;

import com.massrelics.MassRelics;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** The Dragon Pepper: hold to grind pepper under your nose, let go to sneeze like an ice dragon. What a sneeze does is in Sneeze. */
public class DragonPepperItem extends RelicItem {
    private static final int FOREVER = 72000;
    /** This long past a full charge you can't hold it any more. */
    public static final int TOO_LONG = 12;

    public DragonPepperItem(Properties p) {
        super(p.component(MassRelics.SNIFF.get(), Sniff.NONE).component(DataComponents.USE_EFFECTS, new UseEffects(true, true, 0.8f)));
    }

    /** The longest charge in ticks: 1 second, and a quarter more for every evolution. */
    public static int maxCharge(int evolution) { return 20 + 5 * evolution; }
    /** The wait between sneezes in ticks: 3 seconds, down to 1. */
    public static int rest(int evolution) { return 60 - 5 * evolution; }

    public static ItemStack held(Player p) {
        for (InteractionHand h : InteractionHand.values()) if (p.getItemInHand(h).getItem() instanceof DragonPepperItem) return p.getItemInHand(h);
        return ItemStack.EMPTY;
    }

    static void sniff(ItemStack stack, long since, long sneezed) { stack.set(MassRelics.SNIFF.get(), new Sniff(since, sneezed)); }
    public static Sniff sniff(ItemStack stack) { return stack.getOrDefault(MassRelics.SNIFF.get(), Sniff.NONE); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        if (!level.isClientSide()) sniff(stack, level.getGameTime(), sniff(stack).sneezed());
        return InteractionResult.CONSUME;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return FOREVER; }
    @Override public boolean canContinueUsing(ItemStack old, ItemStack now) { return now.getItem() == this; }
    @Override public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack now, boolean slotChanged) { return slotChanged || old.getItem() != now.getItem(); }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int left) {
        if (!(entity instanceof ServerPlayer p)) return;
        ServerLevel l = p.level();
        int used = FOREVER - left, max = maxCharge(data(stack).evolution());
        float charge = Math.min(1, used / (float) max);
        if (used % 4 == 1) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.35f, 1.1f + charge * 0.8f);
        if (used == 6 || used == max / 2 + 4 || used == max) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PANDA_PRE_SNEEZE, SoundSource.PLAYERS, 0.9f, 0.8f + charge * 0.5f);
        if (used % 2 == 0) {
            Vec3 nose = p.getEyePosition().add(p.getLookAngle().scale(0.45)).subtract(0, 0.12, 0);
            l.sendParticles(new DustParticleOptions(used % 4 == 0 ? 0x2E2620 : 0x6B5A48, 0.45f), nose.x, nose.y, nose.z, 1, 0.07, 0.04, 0.07, 0);
        }
        if (used >= max + TOO_LONG) p.releaseUsingItem(); // achoo, by accident
    }

    @Override
    public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int left) {
        if (entity instanceof ServerPlayer p) Sneeze.choo(p, stack, FOREVER - left);
        return true;
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int left) {
        if (!entity.level().isClientSide()) sniff(stack, 0, sniff(stack).sneezed());
    }

    @Override
    protected void stats(RelicData d, Consumer<Component> out) {
        int e = d.evolution();
        out.accept(Component.translatable("relic.massrelics.dragon_pepper.charge", maxCharge(e) / 20f, rest(e) / 20f).withStyle(ChatFormatting.AQUA));
        for (int i = 0; i <= e; i++) out.accept(Component.translatable("relic.massrelics.dragon_pepper.power." + i).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
