package com.massrelics.stage;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** What a mob in the crowd does: walk up to the stage, stand there and stare. From evolution 2 it also dances. */
class WatchShow extends Goal {
    private final Mob mob;
    private final Performer show;
    private int repath;

    WatchShow(Mob mob, Performer show) {
        this.mob = mob;
        this.show = show;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** How far from the stage this mob stands, so they don't all want the same spot. */
    static double seat(Mob mob) { return 2.5 + mob.getId() % 4 * 0.8 + mob.getBbWidth() / 2; }

    @Override public boolean canUse() { return show.watches(mob); }
    @Override public boolean isInterruptable() { return false; }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void stop() { mob.getNavigation().stop(); }

    @Override
    public void tick() {
        if (mob instanceof Creeper c) c.setSwellDir(-1);
        double far = mob.distanceTo(show);
        if (far > seat(mob)) {
            if (--repath <= 0) {
                repath = 10;
                mob.getNavigation().moveTo(show, 1.3);
            }
        } else mob.getNavigation().stop();
        if (show.dancing() && far < 9) dance();
        else mob.getLookControl().setLookAt(show, 30, 30);
    }

    private void dance() {
        float turn = mob.getYRot() + (mob.getId() % 2 == 0 ? 18 : -18);
        mob.setYRot(turn);
        mob.setYBodyRot(turn);
        mob.setYHeadRot(turn);
        if (mob.onGround() && mob.tickCount % 8 == 0) {
            Vec3 v = mob.getDeltaMovement();
            mob.setDeltaMovement(v.x, 0.3, v.z);
        }
    }

    /** Piglins and other mobs that think with memories instead of goals get the same idea put in their heads. */
    static void herd(Mob mob, Performer show) {
        if (mob.getTarget() != null) mob.setTarget(null);
        Brain<?> brain = mob.getBrain();
        for (MemoryModuleType<?> m : new MemoryModuleType<?>[]{MemoryModuleType.ATTACK_TARGET, MemoryModuleType.ANGRY_AT}) if (brain.hasMemoryValue(m)) brain.eraseMemory(m);
        if (!brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) return;
        brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(show, true));
        if (mob.distanceTo(show) > seat(mob)) brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(show, 1.2f, 2));
    }
}
