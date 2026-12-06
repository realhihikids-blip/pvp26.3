package com.pvpclient.util;

import com.pvpclient.module.visual.FreecamModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Camera position and look angles for screen projection. Built from the player (or the Freecam camera), so it does
 * not depend on renderer internals. Third-person views are not accounted for.
 */
public final class CameraInfo {
    public Vec3 pos = Vec3.ZERO;
    public float yaw, pitch;
    public float fov = 70f;

    public void update(Minecraft mc, float partial) {
        if (FreecamModule.isRunning()) {
            pos = new Vec3(FreecamModule.camX(), FreecamModule.camY(), FreecamModule.camZ());
            yaw = FreecamModule.camYaw();
            pitch = FreecamModule.camPitch();
        } else {
            Entity e = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
            if (e == null) return;
            pos = e.getEyePosition(partial);
            yaw = e.getViewYRot(partial);
            pitch = e.getViewXRot(partial);
        }
        fov = mc.options.fov().get();
    }
}
