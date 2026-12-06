package com.pvpclient.module.visual;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.CameraInfo;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A free-flying camera. Your character stays where it is (its movement keys are released every tick) while the
 * camera moves in any direction, including through blocks. Disabling Freecam puts the camera back on the player.
 * The camera hooks live in CameraMixin and EntityMixin.
 */
public final class FreecamModule extends ClientModule {
    private static FreecamModule instance;

    private final NumberSetting speed = add(new NumberSetting("Speed", 10.0, 1.0, 40.0, 1.0));
    private final NumberSetting sprintMultiplier = add(new NumberSetting("Sprint Multiplier", 3.0, 1.0, 6.0, 0.5));

    private boolean running;
    private double x, y, z;
    private float yaw, pitch;
    private long lastNanos;
    private LocalPlayer frozen;
    private Vec3 frozenPos = Vec3.ZERO;

    public FreecamModule() {
        super("Freecam", "Free-flying camera; your character stays where it is", Category.VISUALS);
        instance = this;
        // Runs before the game reads input: swallow attack/use clicks so the frozen character does nothing.
        ClientTickEvents.START_CLIENT_TICK.register(this::blockInteractions);
        ClientTickEvents.END_CLIENT_TICK.register(this::freeze);
    }

    // ---------------------------------------------------------------- static access for the mixins

    public static boolean isRunning() { return instance != null && instance.running; }
    public static void step() { if (instance != null) instance.update(); }
    public static double camX() { return instance.x; }
    public static double camY() { return instance.y; }
    public static double camZ() { return instance.z; }
    public static float camYaw() { return instance.yaw; }
    public static float camPitch() { return instance.pitch; }

    public static void look(double dx, double dy) {
        if (instance == null) return;
        instance.yaw += (float) (dx * 0.15);
        instance.pitch = Mth.clamp(instance.pitch + (float) (dy * 0.15), -90.0f, 90.0f);
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onEnable() { start(); }

    @Override
    protected void onDisable() { stop(); }

    /** Runs while no world is loaded: Freecam never stays on across worlds or restarts. */
    @Override
    public void onIdle() {
        if (isEnabled()) setEnabled(false);
        running = false;
        frozen = null;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        if (!running) { start(); return; }
        // respawn or dimension change creates a new player object: end Freecam instead of leaving it half-attached
        if (mc.player != frozen) setEnabled(false);
    }

    private void start() {
        if (running || mc.player == null || mc.level == null) return;
        CameraInfo cam = new CameraInfo();
        cam.update(mc, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        Vec3 pos = cam.pos;
        x = pos.x; y = pos.y; z = pos.z;
        yaw = cam.yaw;
        pitch = cam.pitch;
        frozen = mc.player;
        frozenPos = mc.player.position();
        lastNanos = System.nanoTime();
        running = true;
    }

    private void stop() {
        running = false;
        frozen = null;
    }

    // ---------------------------------------------------------------- per-frame camera movement

    private void update() {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNanos) / 1_000_000_000.0);
        lastNanos = now;
        if (mc.gui.screen() != null) return;

        var o = mc.options;
        double forward = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        double right = (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0);
        double up = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
        if (forward == 0 && right == 0 && up == 0) return;

        double yawR = Math.toRadians(yaw), pitchR = Math.toRadians(pitch);
        Vec3 look = new Vec3(-Math.sin(yawR) * Math.cos(pitchR), -Math.sin(pitchR), Math.cos(yawR) * Math.cos(pitchR));
        Vec3 side = new Vec3(-Math.cos(yawR), 0, -Math.sin(yawR));
        Vec3 move = look.scale(forward).add(side.scale(right)).add(0, up, 0);
        if (move.lengthSqr() > 1.0E-6) move = move.normalize();

        double v = speed.get() * (o.keySprint.isDown() ? sprintMultiplier.get() : 1.0) * dt;
        x += move.x * v;
        y += move.y * v;
        z += move.z * v;
    }

    private void blockInteractions(Minecraft client) {
        if (!running || client.player == null) return;
        var o = client.options;
        while (o.keyAttack.consumeClick()) { /* drop queued clicks */ }
        while (o.keyUse.consumeClick()) { /* drop queued clicks */ }
        o.keyAttack.setDown(false);
        o.keyUse.setDown(false);
    }

    /** End of tick: put the character back where it was when Freecam started. */
    private void freeze(Minecraft client) {
        if (!running || client.player == null || client.player != frozen) return;
        client.player.setPos(frozenPos.x, frozenPos.y, frozenPos.z);
        client.player.setDeltaMovement(Vec3.ZERO);
    }
}
