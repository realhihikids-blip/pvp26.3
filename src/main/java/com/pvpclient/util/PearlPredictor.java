package com.pvpclient.util;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.List;

/** Simulates a thrown ender pearl: gravity 0.03 and drag 0.99 per tick, stopping at the first block hit. */
public final class PearlPredictor {
    public static final double SPEED = 1.5;
    private static final double GRAVITY = 0.03;
    private static final double AIR_DRAG = 0.99;
    private static final double WATER_DRAG = 0.8;

    public record Result(Vec3 landing, int ticks, boolean hitBlock) {}

    private PearlPredictor() {}

    /** Launch velocity for a throw with the given look angles (the thrower's own motion is added, like in the game). */
    public static Vec3 launchVelocity(float yaw, float pitch, Vec3 throwerVelocity, boolean onGround) {
        double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
        Vec3 dir = new Vec3(-Math.sin(ry) * Math.cos(rp), -Math.sin(rp), Math.cos(ry) * Math.cos(rp)).normalize();
        return dir.scale(SPEED).add(throwerVelocity.x, onGround ? 0.0 : throwerVelocity.y, throwerVelocity.z);
    }

    /** Where a pearl starting at {@code eye} (thrower's eye position) would begin its flight. */
    public static Vec3 startPosition(Entity thrower) {
        return new Vec3(thrower.getX(), thrower.getEyeY() - 0.1, thrower.getZ());
    }

    /**
     * @param path optional list that receives the flight path points (capped at 200)
     */
    public static Result simulate(ClientLevel world, Entity context, Vec3 pos, Vec3 vel, int maxTicks, List<Vec3> path) {
        Vec3 p = pos, v = vel;
        for (int t = 0; t < maxTicks; t++) {
            Vec3 next = p.add(v);
            BlockHitResult hit = world.clip(new ClipContext(p, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
            if (hit.getType() != HitResult.Type.MISS) {
                if (path != null && path.size() < 200) path.add(hit.getLocation());
                return new Result(hit.getLocation(), t + 1, true);
            }
            p = next;
            if (path != null && path.size() < 200) path.add(p);
            boolean inWater = !world.getFluidState(BlockPos.containing(p.x, p.y, p.z)).isEmpty();
            v = v.scale(inWater ? WATER_DRAG : AIR_DRAG).subtract(0.0, GRAVITY, 0.0);
            if (p.y < world.getMinY() - 16) break;
            double hx = p.x - pos.x, hz = p.z - pos.z;
            if (hx * hx + hz * hz > 100.0 * 100.0) break;
        }
        return new Result(p, maxTicks, false);
    }
}
