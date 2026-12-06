package com.pvpclient.module.bot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Плавный поворот реальной камеры игрока (никаких подмен ротации в пакетах). */
final class Look {
    private Look() {}

    /** Повернуться к точке; maxStep — максимум градусов за тик. */
    static void at(Minecraft mc, Vec3 target, float maxStep) {
        LocalPlayer p = mc.player;
        Vec3 eye = p.getEyePosition();
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        step(p, yaw, pitch, maxStep);
    }

    /** Повернуться по горизонтали в сторону движения, взгляд постепенно выравнивается к горизонту. */
    static void yaw(Minecraft mc, double dx, double dz, float maxStep) {
        LocalPlayer p = mc.player;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        step(p, yaw, p.getXRot() * 0.8f, maxStep);
    }

    static float yawError(Minecraft mc, double dx, double dz) {
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        return Math.abs(Mth.wrapDegrees(yaw - mc.player.getYRot()));
    }

    private static void step(LocalPlayer p, float yaw, float pitch, float maxStep) {
        float dy = Mth.clamp(Mth.wrapDegrees(yaw - p.getYRot()), -maxStep, maxStep);
        float dp = Mth.clamp(pitch - p.getXRot(), -maxStep, maxStep);
        p.setYRot(p.getYRot() + dy);
        p.setXRot(Mth.clamp(p.getXRot() + dp, -90f, 90f));
    }
}
