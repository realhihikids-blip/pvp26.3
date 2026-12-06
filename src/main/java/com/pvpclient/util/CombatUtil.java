package com.pvpclient.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class CombatUtil {
    public static final String[] TARGET_MODES = {"Players", "Mobs", "Players + Mobs"};

    /** Optional extra rule set by Target Lock (null = no extra rule). */
    public static java.util.function.Predicate<Entity> extraFilter;

    private CombatUtil() {}

    public static boolean matches(Entity e, int mode) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || le.isSpectator()) return false;
        if (le instanceof TamableAnimal t && t.isTame()) return false;
        if (extraFilter != null && !extraFilter.test(e)) return false;
        boolean player = le instanceof Player;
        boolean mob = le instanceof Monster;
        return switch (mode) {
            case 0 -> player;
            case 1 -> mob;
            default -> player || mob;
        };
    }

    /** Nearest valid target inside range and inside your own field of view. No rotation changes are made. */
    public static LivingEntity findTarget(Minecraft mc, double range, double fov, int mode, boolean needSight) {
        var p = mc.player;
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;

        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(range + 1.0))) {
            if (!matches(e, mode)) continue;
            LivingEntity le = (LivingEntity) e;
            AABB b = le.getBoundingBox();
            Vec3 closest = new Vec3(
                    Mth.clamp(eye.x, b.minX, b.maxX),
                    Mth.clamp(eye.y, b.minY, b.maxY),
                    Mth.clamp(eye.z, b.minZ, b.maxZ));
            double dist = eye.distanceTo(closest);
            if (dist > range || dist >= bestDist) continue;

            Vec3 to = closest.subtract(eye);
            if (to.lengthSqr() > 1.0E-6) {
                double dot = Mth.clamp(look.dot(to.normalize()), -1.0, 1.0);
                if (Math.toDegrees(Math.acos(dot)) > fov / 2.0) continue;
            }
            if (needSight && !p.hasLineOfSight(le)) continue;

            best = le;
            bestDist = dist;
        }
        return best;
    }

    /** Distance from a point to the closest point of an entity's hitbox. */
    public static double distanceToBox(Vec3 from, LivingEntity e) {
        AABB b = e.getBoundingBox();
        Vec3 closest = new Vec3(
                Mth.clamp(from.x, b.minX, b.maxX),
                Mth.clamp(from.y, b.minY, b.maxY),
                Mth.clamp(from.z, b.minZ, b.maxZ));
        return from.distanceTo(closest);
    }

    /** Distance from a point to the closest point of a box. */
    public static double distanceToBox(Vec3 from, AABB b) {
        return from.distanceTo(new Vec3(
                Mth.clamp(from.x, b.minX, b.maxX),
                Mth.clamp(from.y, b.minY, b.maxY),
                Mth.clamp(from.z, b.minZ, b.maxZ)));
    }

    public static void attack(Minecraft mc, Entity target) {
        mc.gameMode.attack(mc.player, target);
        Compat.swing(mc.player, InteractionHand.MAIN_HAND);
    }
}
