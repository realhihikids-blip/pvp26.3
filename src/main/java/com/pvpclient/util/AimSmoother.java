package com.pvpclient.util;

import net.minecraft.util.Mth;

public final class AimSmoother {
    private double yaw, pitch;
    private boolean ready;

    public float yaw() { return (float) yaw; }
    public float pitch() { return (float) pitch; }
    public float getYaw() { return (float) yaw; }
    public float getPitch() { return (float) pitch; }

    public void snap(float targetYaw, float targetPitch) {
        this.yaw = targetYaw;
        this.pitch = targetPitch;
        ready = true;
    }

    public void reset() { ready = false; }

    public void towards(float targetYaw, float targetPitch, double rate, double dt) {
        if (!ready) { snap(targetYaw, targetPitch); return; }
        double factor = 1.0 - Math.exp(-Math.max(0, dt) * Math.max(0.01, rate));
        yaw += Mth.wrapDegrees((float) (targetYaw - yaw)) * factor;
        pitch += (targetPitch - pitch) * factor;
    }
}