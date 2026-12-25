package com.massrelics.stage;

import com.massrelics.MassRelics;
import com.massrelics.glutton.Glutton;
import com.massrelics.relic.RelicData;
import com.massrelics.relic.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Set;
import java.util.function.Consumer;

/** The Great Distraction: puts a clone of you on stage. Mobs come to watch, and the show ends with a bang. */
public class GreatDistractionItem extends RelicItem {
    public static final int REST_TICKS = 3 * 60 * 20;
    private static final double REACH = 16;

    public GreatDistractionItem(Properties p) { super(p); }

    public static ItemStack find(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.getItem() instanceof GreatDistractionItem) return s;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer p)) return InteractionResult.CONSUME;
        ItemStack stack = p.getItemInHand(hand);
        RelicData d = data(stack);
        Performer star = Performer.of(p);
        long now = p.level().getGameTime();
        Show show = p.getData(MassRelics.SHOW);
        if (star != null) {
            if (d.evolution() < 3) tell(p, Component.translatable("relic.massrelics.great_distraction.running"));
            else if (star.level() == p.level() && !star.ending()) {
                swap(p, star);
                p.getCooldowns().addCooldown(stack, 20);
            }
        } else if (show.ready() > now) {
            tell(p, Component.translatable("relic.massrelics.great_distraction.wait", Glutton.clock((int) (show.ready() - now))));
        } else Performer.start(p, spot(p), d.evolution());
        return InteractionResult.CONSUME;
    }

    /** Where the player is looking, or as close to it as a person fits. */
    private static Vec3 spot(ServerPlayer p) {
        HitResult hit = p.pick(REACH, 1, false);
        Vec3 look = p.getLookAngle(), at = hit.getLocation();
        if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) at = at.add(b.getDirection().getUnitVec3().scale(0.35));
        for (int i = 0; i < REACH * 2; i++) {
            Vec3 ground = Performer.standing(p.level(), at.subtract(look.scale(i / 2.0)), 12);
            if (ground != null) return ground;
            if (hit.getLocation().distanceTo(p.getEyePosition()) < i / 2.0) break;
        }
        return p.position();
    }

    /** Evolution 3: you're where the clone was, and it's where you were. */
    private static void swap(ServerPlayer p, Performer star) {
        ServerLevel level = p.level();
        Vec3 mine = p.position(), its = star.position();
        puff(level, mine);
        puff(level, its);
        star.teleportTo(mine.x, mine.y, mine.z);
        p.teleportTo(level, its.x, its.y, its.z, Set.of(), p.getYRot(), p.getXRot(), true);
        p.resetFallDistance();
    }

    private static void puff(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.POOF, at.x, at.y + 1, at.z, 25, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1, 1.2f);
    }

    static void tell(ServerPlayer p, Component what) { p.sendOverlayMessage(what.copy().withStyle(ChatFormatting.AQUA)); }

    /** Shows the wait on the item, also after leaving the world and coming back, and says when it's over. */
    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        Show show = p.getData(MassRelics.SHOW);
        if (show.ready() == 0 || Performer.of(p) != null) return;
        ItemStack stack = find(p);
        long left = show.ready() - p.level().getGameTime();
        if (left <= 0) {
            p.setData(MassRelics.SHOW, Show.NONE);
            if (stack.isEmpty()) return;
            tell(p, Component.translatable("relic.massrelics.great_distraction.ready"));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS, 0.8f, 1.5f);
        } else if (!stack.isEmpty() && !p.getCooldowns().isOnCooldown(stack)) p.getCooldowns().addCooldown(stack, (int) left);
    }

    /** For /massrelics newday. */
    public static void ready(ServerPlayer p) {
        if (Performer.of(p) != null) return;
        p.setData(MassRelics.SHOW, Show.NONE);
        ItemStack stack = find(p);
        if (!stack.isEmpty()) p.getCooldowns().removeCooldown(p.getCooldowns().getCooldownGroup(stack));
    }

    @Override
    protected void stats(RelicData d, Consumer<Component> out) {
        out.accept(Component.translatable("relic.massrelics.great_distraction.blast", Performer.baseDamage(d.evolution())).withStyle(ChatFormatting.AQUA));
        out.accept(Component.translatable("relic.massrelics.great_distraction.length", Glutton.clock(Performer.length(d.evolution()))).withStyle(ChatFormatting.AQUA));
        for (int e = 0; e <= d.evolution(); e++) out.accept(Component.translatable("relic.massrelics.great_distraction.power." + e).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
