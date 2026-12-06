package com.pvpclient.module.combat;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ColorSetting;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.AimSmoother;
import com.pvpclient.util.Ents;
import com.pvpclient.util.Anim;
import com.pvpclient.util.ItemUser;
import com.pvpclient.util.Lang;
import com.pvpclient.util.PearlPredictor;
import com.pvpclient.util.RenderUtil;
import com.pvpclient.util.ScreenProjector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ender pearl training for private worlds: tracks pearls thrown by training targets and predicts their
 * landing, shows where your own throw would land, and can test aiming at stationary dummies (armor stands).
 */
public final class EnderPearlTrainerModule extends ClientModule {
    private final ModeSetting trackWho = add(new ModeSetting("Track Throwers", 0, "Other Players", "Nearest Player", "Including Me"));
    private final BooleanSetting predictMine = add(new BooleanSetting("Show My Aim Prediction", true));
    private final NumberSetting dummyRange = add(new NumberSetting("Dummy Range", 32, 8, 64, 1));
    private final BooleanSetting autoAim = add(new BooleanSetting("Auto Aim At Dummy", false));
    private final NumberSetting aimSpeed = add(new NumberSetting("Aim Speed (deg/s)", 360.0, 90.0, 1080.0, 30.0));
    private final BooleanSetting smoothTurning = add(new BooleanSetting("Smooth Camera", true));
    private final NumberSetting smoothRate = add(new NumberSetting("Smoothing Speed", 10.0, 2.0, 30.0, 1.0));
    private final BooleanSetting autoThrow = add(new BooleanSetting("Auto Throw", false));
    private final NumberSetting throwDelay = add(new NumberSetting("Throw Delay (ticks)", 40.0, 20.0, 100.0, 5.0));
    private final ColorSetting landingColor = add(new ColorSetting("Landing Color", 0x22D3EE));
    private final ColorSetting pathColor = add(new ColorSetting("Path Color", 0x8B5CF6));

    private static final int MAX_TRACKED = 8;

    private static final class Tracked {
        final String name;
        final List<Vec3> path = new ArrayList<>();
        Vec3 landing;
        int ticks;
        Tracked(String name) { this.name = name; }
    }

    private record Dot(float x, float y, int argb) {}
    private record Marker(float[] rect, int rgb, String label) {}

    private final Map<Integer, Tracked> tracked = new HashMap<>();
    private final Set<Integer> ignored = new HashSet<>();
    private final List<Vec3> myPath = new ArrayList<>();
    private Vec3 myLanding;
    private int myTicks;

    private Entity dummy;
    private boolean solved;
    private float solvedYaw, solvedPitch;
    private double solvedError;
    private int solveTimer, cooldown;

    private final AimSmoother smoother = new AimSmoother();
    private String bannerName;
    private long bannerUntil;

    private final ScreenProjector projector = new ScreenProjector();
    private final List<Dot> dots = new ArrayList<>();
    private final List<Marker> markers = new ArrayList<>();

    public EnderPearlTrainerModule() {
        super("Ender Pearl Trainer", "Pearl landing prediction and dummy aiming test (private worlds only)", Category.COMBAT);
        markRestricted();
    }

    @Override protected void onDisable() { clearAll(); smoother.reset(); }
    @Override public void onIdle() { if (!tracked.isEmpty() || dummy != null || !dots.isEmpty()) clearAll(); }

    private void clearAll() {
        tracked.clear();
        myPath.clear();
        dots.clear();
        markers.clear();
        myLanding = null;
        dummy = null;
        solved = false;
        bannerName = null;
    }

    // ---------------------------------------------------------------- tick: tracking and solving

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) { clearAll(); return; }
        if (cooldown > 0) cooldown--;

        trackPearls(p);
        predictOwnThrow(p);
        updateDummy(p);
        maybeThrow(p);
    }

    private void trackPearls(LocalPlayer p) {
        Player nearest = trackWho.get() == 1 ? nearestOtherPlayer(p) : null;
        Set<Integer> seen = new HashSet<>();

        for (Entity pearl : mc.level.entitiesForRendering()) {
            if (!Ents.is(pearl, "ender_pearl") || !pearl.isAlive()) continue;
            int id = pearl.getId();
            seen.add(id);
            Tracked t = tracked.get(id);
            if (t == null) {
                if (ignored.contains(id)) continue;
                // the owner is guessed once, when the pearl first shows up (closest player)
                Player owner = Ents.nearestPlayer(mc.level, pearl, 8.0, false);
                boolean wanted = owner != null && switch (trackWho.get()) {
                    case 0 -> owner != p;
                    case 1 -> owner == nearest;
                    default -> true;
                };
                if (!wanted || tracked.size() >= MAX_TRACKED) { ignored.add(id); continue; }
                t = new Tracked(owner.getName().getString());
                tracked.put(id, t);
                bannerName = t.name;                       // "thrown by" notice
                bannerUntil = System.currentTimeMillis() + 4000;
            }
            t.path.clear();
            PearlPredictor.Result r = PearlPredictor.simulate(mc.level, p, pearl.position(), pearl.getDeltaMovement(), 160, t.path);
            t.landing = r.landing();
            t.ticks = r.ticks();
        }
        ignored.retainAll(seen);
        tracked.keySet().retainAll(seen); // pearls that landed or vanished are dropped right away
    }

    private Player nearestOtherPlayer(LocalPlayer p) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player o : mc.level.players()) {
            if (o == p || o.isSpectator()) continue;
            double d = o.distanceToSqr(p);
            if (d < bestDist) { bestDist = d; best = o; }
        }
        return best;
    }

    private void predictOwnThrow(LocalPlayer p) {
        myPath.clear();
        if (!predictMine.get()) { myLanding = null; return; }
        Vec3 vel = PearlPredictor.launchVelocity(p.getYRot(), p.getXRot(), p.getDeltaMovement(), p.onGround());
        PearlPredictor.Result r = PearlPredictor.simulate(mc.level, p, PearlPredictor.startPosition(p), vel, 160, myPath);
        myLanding = r.landing();
        myTicks = r.ticks();
    }

    private void updateDummy(LocalPlayer p) {
        dummy = null;
        double best = dummyRange.get() * dummyRange.get();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (Ents.is(e, "armor_stand") && e.isAlive()) {
                Entity stand = e;
                double d = stand.distanceToSqr(p);
                if (d <= best) { best = d; dummy = stand; }
            }
        }
        if (dummy == null) { solved = false; return; }
        if (solveTimer-- > 0) return;
        solveTimer = 5;
        solve(p, dummy.position());
    }

    /** Finds the pitch whose simulated landing is closest to the target (coarse search, then a fine one). */
    private void solve(LocalPlayer p, Vec3 target) {
        Vec3 start = PearlPredictor.startPosition(p);
        Vec3 to = target.subtract(start);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));

        float bestPitch = 0f;
        double bestErr = Double.MAX_VALUE;
        for (float pitch = -80f; pitch <= 40f; pitch += 4f) {
            double err = error(p, start, yaw, pitch, target);
            if (err < bestErr) { bestErr = err; bestPitch = pitch; }
        }
        float center = bestPitch;
        for (float pitch = center - 4f; pitch <= center + 4f; pitch += 0.5f) {
            double err = error(p, start, yaw, pitch, target);
            if (err < bestErr) { bestErr = err; bestPitch = pitch; }
        }
        solvedYaw = yaw;
        solvedPitch = bestPitch;
        solvedError = bestErr;
        solved = bestErr < 2.0;
    }

    private double error(LocalPlayer p, Vec3 start, float yaw, float pitch, Vec3 target) {
        Vec3 vel = PearlPredictor.launchVelocity(yaw, pitch, p.getDeltaMovement(), p.onGround());
        return PearlPredictor.simulate(mc.level, p, start, vel, 120, null).landing().distanceTo(target);
    }

    private void maybeThrow(LocalPlayer p) {
        if (!autoAim.get() || !autoThrow.get() || !solved || cooldown > 0) return;
        if (mc.gui.screen() != null || ItemUser.busy() || p.isUsingItem()) return;
        if (Math.abs(Mth.wrapDegrees(solvedYaw - p.getYRot())) > 1.5f) return;
        if (Math.abs(solvedPitch - p.getXRot()) > 1.5f) return;

        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL) && !p.getCooldowns().isOnCooldown(s)) {
                if (ItemUser.beginOnce(mc, i)) cooldown = throwDelay.getInt();
                return;
            }
        }
    }

    // ---------------------------------------------------------------- frame: aim + project markers

    @Override
    public void onWorldRender() {
        dots.clear();
        markers.clear();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        projector.prepare(mc);

        int path = 0xFF000000 | pathColor.get();
        int land = landingColor.get();

        for (Tracked t : tracked.values()) {
            addPath(t.path, path);
            addMarker(p, t.landing, t.ticks, land, t.name);
        }
        if (predictMine.get() && myLanding != null) {
            addPath(myPath, path);
            addMarker(p, myLanding, myTicks, land, Lang.tr("My throw"));
        }
        if (solved && dummy != null) {
            AABB b = dummy.getBoundingBox().inflate(0.15);
            float[] r = projector.project(b);
            if (r != null) markers.add(new Marker(r, 0xFACC15, Lang.tr("Dummy")));
        }

        // visible camera turn toward the solved angles; still the real rotation, just eased
        if (autoAim.get() && solved && mc.gui.screen() == null) {
            if (smoothTurning.get()) {
                if (Math.abs(Mth.wrapDegrees(solvedYaw - p.getYRot())) > 90.0) smoother.snap(p.getYRot(), p.getXRot());
                smoother.towards(solvedYaw, solvedPitch, smoothRate.get(), Anim.dt);
                p.setYRot(smoother.yaw());
                p.setXRot(smoother.pitch());
            } else {
                smoother.reset();
                float dYaw = Mth.wrapDegrees(solvedYaw - p.getYRot());
                float dPitch = solvedPitch - p.getXRot();
                float step = (float) (aimSpeed.get() * Anim.dt);
                p.setYRot(p.getYRot() + Mth.clamp(dYaw, -step, step));
                p.setXRot(Mth.clamp(p.getXRot() + Mth.clamp(dPitch, -step, step), -90.0f, 90.0f));
            }
        } else {
            smoother.reset();
        }
    }

    private void addPath(List<Vec3> points, int argb) {
        for (int i = 0; i < points.size(); i += 2) {
            float[] pt = projector.projectPoint(points.get(i));
            if (pt != null) dots.add(new Dot(pt[0], pt[1], argb));
        }
    }

    private void addMarker(LocalPlayer p, Vec3 landing, int ticks, int rgb, String who) {
        if (landing == null) return;
        float[] r = projector.project(new AABB(landing, landing).inflate(0.35));
        if (r == null) return;
        String label = String.format(Locale.ROOT, "%s  %.1fm  %.1fs", who, landing.distanceTo(p.position()), ticks / 20.0);
        markers.add(new Marker(r, rgb, label));
    }

    // ---------------------------------------------------------------- hud

    @Override
    public void onHudRender(GuiGraphicsExtractor c, float tickDelta) {
        for (Dot d : dots) c.fill((int) d.x(), (int) d.y(), (int) d.x() + 2, (int) d.y() + 2, d.argb());
        for (Marker m : markers) {
            ScreenProjector.drawBox(c, m.rect(), 0xFF000000 | m.rgb(), RenderUtil.withAlpha(m.rgb(), 0.18));
            c.text(mc.font, m.label(), (int) m.rect()[0], (int) m.rect()[1] - 10, 0xFFFFFFFF, true);
        }

        int x = 6, y = mc.getWindow().getGuiScaledHeight() / 2 - 20;
        if (bannerName != null && System.currentTimeMillis() < bannerUntil) {
            c.text(mc.font, Lang.tr("Pearl thrown by ") + bannerName, x, y, 0xFFFACC15, true);
            y += 11;
        }
        if (dummy != null) {
            String line = solved
                    ? String.format(Locale.ROOT, "%s%.1fm  yaw %.1f  pitch %.1f  (%.1f)", Lang.tr("Dummy: "),
                            (double) dummy.distanceTo(mc.player), solvedYaw, solvedPitch, solvedError)
                    : Lang.tr("Dummy out of reach");
            c.text(mc.font, line, x, y, solved ? 0xFF22D3EE : 0xFFEF4444, true);
        }
    }
}
