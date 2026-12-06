package com.pvpclient.module.combat;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.module.bot.BotInventory;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.Ents;
import com.pvpclient.util.ItemUser;
import com.pvpclient.util.PearlPredictor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Pearl Target: when another player throws an ender pearl, predicts where it will land and immediately throws
 * your own pearl to the same spot. The aim is a real camera turn (a quick flick), the pearl is thrown on the
 * next input pass, then the camera goes back to where it was.
 */
public final class PearlTargetModule extends ClientModule {
    private final ModeSetting reactTo = add(new ModeSetting("React To", 0, "Other Players", "Nearest Player"));
    private final NumberSetting maxLanding = add(new NumberSetting("Max Landing Distance", 70, 10, 120, 5));
    private final NumberSetting maxError = add(new NumberSetting("Max Aim Error", 2.5, 0.5, 6.0, 0.25));
    private final NumberSetting cooldownTicks = add(new NumberSetting("Cooldown (ticks)", 20, 0, 100, 5));
    private final BooleanSetting fromInventory = add(new BooleanSetting("Take Pearl From Inventory", true));
    private final BooleanSetting returnCamera = add(new BooleanSetting("Return Camera", true));

    private record Sol(float yaw, float pitch, double err) {}

    private final Set<Integer> handled = new HashSet<>();
    private boolean throwing;
    private float aimYaw, aimPitch, prevYaw, prevPitch;
    private int cooldown, warn;

    public PearlTargetModule() {
        super("Pearl Target", "Throws your pearl to where an enemy's pearl will land", Category.COMBAT);
        markRestricted();
    }

    @Override protected void onDisable() { stopThrow(false); handled.clear(); }
    @Override public void onIdle() { throwing = false; handled.clear(); }

    private void stopThrow(boolean restore) {
        if (throwing && restore && returnCamera.get() && mc.player != null) {
            mc.player.setYRot(prevYaw);
            mc.player.setXRot(prevPitch);
        }
        throwing = false;
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gui.screen() != null) return;
        if (cooldown > 0) cooldown--;

        if (throwing) {                       // hold the aim until the pearl has left the hand
            if (ItemUser.busy()) {
                p.setYRot(aimYaw);
                p.setXRot(aimPitch);
            } else {
                stopThrow(true);
            }
            return;
        }

        Player nearest = null;
        if (reactTo.get() == 1) {
            double best = Double.MAX_VALUE;
            for (Player o : mc.level.players()) {
                if (o == p || o.isSpectator()) continue;
                double d = o.distanceToSqr(p);
                if (d < best) { best = d; nearest = o; }
            }
        }

        Set<Integer> seen = new HashSet<>();
        List<Entity> snapshot = new ArrayList<>();
        for (Entity x : mc.level.entitiesForRendering()) snapshot.add(x);
        for (Entity e : snapshot) {
            if (!Ents.is(e, "ender_pearl") || !e.isAlive()) continue;
            Entity pearl = e;
            seen.add(pearl.getId());
            if (handled.contains(pearl.getId())) continue;
            handled.add(pearl.getId());

            Player owner = ownerGuess(p, pearl);
            if (owner == null || owner == p) continue;
            if (reactTo.get() == 1 && owner != nearest) continue;
            if (cooldown > 0 || ItemUser.busy()) continue;

            PearlPredictor.Result land = PearlPredictor.simulate(mc.level, p, pearl.position(), pearl.getDeltaMovement(), 160, null);
            if (land.landing().distanceTo(p.position()) > maxLanding.get()) { say("landing too far"); continue; }

            Sol sol = solve(p, land.landing());
            if (sol.err() > maxError.get()) { say(String.format("no solution (error %.1f blocks)", sol.err())); continue; }
            if (!startThrow(p, sol)) say("no ender pearl in inventory");
        }
        handled.retainAll(seen);
    }

    /** Pearl owner unknown on the client: the closest other player to where the pearl appeared. */
    private Player ownerGuess(LocalPlayer me, Entity pearl) {
        Player best = null;
        double bd = 36.0;
        for (Player o : mc.level.players()) {
            if (o == me) continue;
            double d = o.distanceToSqr(pearl);
            if (d < bd) { bd = d; best = o; }
        }
        return best;
    }

    private void say(String msg) {
        if (mc.player != null && warn++ % 3 == 0) Compat.msg(mc.player, Component.literal("Pearl Target: " + msg), true);
    }

    private boolean startThrow(LocalPlayer p, Sol sol) {
        int slot = -1;
        for (int i = 0; i < 9 && slot < 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL) && !p.getCooldowns().isOnCooldown(s)) slot = i;
        }
        if (slot < 0 && fromInventory.get() && p.containerMenu == p.inventoryMenu) {
            BotInventory inv = new BotInventory();
            int idx = inv.find(s -> s.is(Items.ENDER_PEARL));
            if (idx >= 9) slot = inv.toHotbar(idx);
        }
        if (slot < 0) return false;

        prevYaw = p.getYRot();
        prevPitch = p.getXRot();
        aimYaw = sol.yaw();
        aimPitch = sol.pitch();
        p.setYRot(aimYaw);
        p.setXRot(aimPitch);
        if (!ItemUser.beginOnce(mc, slot)) { p.setYRot(prevYaw); p.setXRot(prevPitch); return false; }
        throwing = true;
        cooldown = cooldownTicks.getInt();
        return true;
    }

    // ---------------------------------------------------------------- aiming

    private Sol solve(LocalPlayer p, Vec3 target) {
        Vec3 start = PearlPredictor.startPosition(p);
        Vec3 to = target.subtract(start);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));

        float bestPitch = 0f;
        double bestErr = Double.MAX_VALUE;
        // coarse scan from flat to steep so the flatter (faster) arc wins ties
        for (float pitch = 89f; pitch >= -89f; pitch -= 3f) {
            double e = error(p, start, yaw, pitch, target);
            if (e < bestErr - 0.3) { bestErr = e; bestPitch = pitch; }
        }
        for (int round = 0; round < 3; round++) {
            float c = bestPitch;
            for (float pitch = c - 3f; pitch <= c + 3f; pitch += 0.25f) {
                double e = error(p, start, yaw, pitch, target);
                if (e < bestErr) { bestErr = e; bestPitch = pitch; }
            }
            // your own motion pushes the pearl sideways: correct the yaw by the remaining horizontal angle error
            Vec3 land = land(p, start, yaw, bestPitch);
            Vec3 dl = land.subtract(start);
            double a1 = Math.atan2(-dl.x, dl.z), a2 = Math.atan2(-to.x, to.z);
            yaw += Mth.wrapDegrees((float) Math.toDegrees(a2 - a1));
            bestErr = error(p, start, yaw, bestPitch, target);
        }
        return new Sol(yaw, Mth.clamp(bestPitch, -90f, 90f), bestErr);
    }

    private Vec3 land(LocalPlayer p, Vec3 start, float yaw, float pitch) {
        Vec3 vel = PearlPredictor.launchVelocity(yaw, pitch, p.getDeltaMovement(), p.onGround());
        return PearlPredictor.simulate(mc.level, p, start, vel, 140, null).landing();
    }

    private double error(LocalPlayer p, Vec3 start, float yaw, float pitch, Vec3 target) {
        return land(p, start, yaw, pitch).distanceTo(target);
    }
}
