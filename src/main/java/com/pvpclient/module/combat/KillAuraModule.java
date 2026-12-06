package com.pvpclient.module.combat;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.module.bot.BotGuard;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.AimSmoother;
import com.pvpclient.util.CombatUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class KillAuraModule extends ClientModule {
    // Режим: Legit — плавное наведение (как раньше); Krutilka — жёсткий агрессивный режим
    private final ModeSetting mode = add(new ModeSetting("Mode", 0, "Legit", "Krutilka", "Free"));
    private final NumberSetting chaseRange = add(new NumberSetting("Chase Range", 12.0, 4.0, 24.0, 1.0));
    private final NumberSetting spinRadius = add(new NumberSetting("Spin Radius", 2.4, 1.2, 4.0, 0.1));
    private final NumberSetting spinReach = add(new NumberSetting("Spin Reach", 3.2, 2.5, 6.0, 0.1));
    private final BooleanSetting autoJump = add(new BooleanSetting("Auto Jump Crits", true));
    private final ModeSetting legitTargets = add(new ModeSetting("Legit Targets", 0, CombatUtil.TARGET_MODES));
    private final NumberSetting range = add(new NumberSetting("Attack Range", 2.82, 2.0, 4.5, 0.02));
    private final NumberSetting fov = add(new NumberSetting("Attack FOV", 120.0, 30.0, 360.0, 5.0));
    private final NumberSetting smoothSpeed = add(new NumberSetting("Aim Smooth", 6.5, 2.0, 30.0, 0.5));
    private final NumberSetting angleGate = add(new NumberSetting("Angle Gate", 15.0, 5.0, 60.0, 1.0));
    private final BooleanSetting onlyCrits = add(new BooleanSetting("Only Crits", true));

    private final BooleanSetting freeWalls = add(new BooleanSetting("Hit Through Walls", false));

    private final AimSmoother smoother = new AimSmoother();
    private int hitTicks = 0;
    private double randomDelay = 0;
    // Legit: держим одну цель, пока она жива и в радиусе, вместо того чтобы
    // каждый тик перескакивать на «ближайшего» — так прицел не дёргается между игроками.
    private LivingEntity legitLocked;

    public KillAuraModule() {
        super("KillAura", "Плавная киллаура для ближнего боя: Legit — аккуратное наведение, Krutilka — жёсткий режим", Category.COMBAT);
    }

    @Override
    public void onDisable() {
        smoother.reset();
        hitTicks = 0;
        releaseSpinKeys();
        locked = null;
        legitLocked = null;
    }

    // ---------------------------------------------------------------
    //  КРУТИЛКА: жёсткий режим. Мгновенный захват цели, погоня, кружение,
    //  постоянные прыжки и удар критом в падении. Только singleplayer / LAN / authorizedServers.
    // ---------------------------------------------------------------
    private LivingEntity locked;
    private boolean spinKeysHeld;
    private boolean circleLeft = true;
    private int circleTicks, warnTicks;

    private void releaseSpinKeys() {
        if (!spinKeysHeld) return;
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        spinKeysHeld = false;
    }

    private void spin() {
        if (!BotGuard.allowed(mc)) {
            if (warnTicks++ % 60 == 0) Compat.msg(mc.player, Component.literal("KillAura «Крутилка»: только singleplayer / LAN / authorizedServers"), true);
            releaseSpinKeys();
            return;
        }
        // 1) Захват цели: держим одну цель, пока она жива и в пределах погони
        if (locked == null || !locked.isAlive() || mc.player.distanceTo(locked) > chaseRange.get() + 4.0) {
            locked = CombatUtil.findTarget(mc, chaseRange.get(), 360.0, 0, false);
        }
        if (locked == null) { releaseSpinKeys(); return; }

        // 2) Жёсткое мгновенное наведение на центр хитбокса
        Vec3 eye = mc.player.getEyePosition();
        Vec3 c = locked.getBoundingBox().getCenter();
        double dx = c.x - eye.x, dy = c.y - eye.y, dz = c.z - eye.z;
        mc.player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));

        // 3) Погоня и кружение вокруг цели (взгляд всегда на ней → A/D даёт движение по кругу)
        double dist = CombatUtil.distanceToBox(eye, locked);
        double r = spinRadius.get();
        if (mc.player.horizontalCollision || ++circleTicks > 50) { circleLeft = !circleLeft; circleTicks = 0; }
        mc.options.keyUp.setDown(dist > r + 0.2);
        mc.options.keyDown.setDown(dist < r - 0.9);
        mc.options.keyLeft.setDown(dist < chaseRange.get() && circleLeft);
        mc.options.keyRight.setDown(dist < chaseRange.get() && !circleLeft);
        // без спринта: в ванили удар на бегу не может быть критом
        mc.options.keySprint.setDown(false);
        mc.player.setSprinting(false);
        // 4) Сам прыгает
        mc.options.keyJump.setDown(autoJump.get() && mc.player.onGround());
        spinKeysHeld = true;

        // 5) Удар критом: в падении, при заряженном кулдауне
        boolean falling = !mc.player.onGround() && mc.player.getDeltaMovement().y < 0 && mc.player.fallDistance > 0.0f;
        boolean ready = mc.player.getAttackStrengthScale(0.5f) >= 0.92f;
        if (dist <= spinReach.get() && ready && (falling || !autoJump.get())) {
            CombatUtil.attack(mc, locked);
        }
    }

    /**
     * Legit: держит одну цель, пока она жива и в пределах reach+запас, плавно доводит прицел
     * и бьёт только когда прицел реально навёлся (угол по рысканью И тангажу ≤ Angle Gate).
     * Рандомная задержка между ударами — чтобы ритм не был идеально ровным.
     */
    private void legit() {
        hitTicks++;

        if (legitLocked != null && (!legitLocked.isAlive() || mc.player.distanceTo(legitLocked) > range.get() + 1.2)) {
            legitLocked = null;
        }
        if (legitLocked == null) {
            legitLocked = CombatUtil.findTarget(mc, range.get() + 1.2, fov.get(), legitTargets.get(), true);
        }
        if (legitLocked == null) { smoother.reset(); return; }

        // Углы до хитбокса цели
        Vec3 eyePos = mc.player.getEyePosition();
        Vec3 targetPoint = legitLocked.getBoundingBox().getCenter();
        double dX = targetPoint.x - eyePos.x;
        double dY = targetPoint.y - eyePos.y;
        double dZ = targetPoint.z - eyePos.z;
        double horizontal = Math.sqrt(dX * dX + dZ * dZ);
        float targetYaw = (float) (Math.toDegrees(Math.atan2(dZ, dX)) - 90.0);
        float targetPitch = (float) (-Math.toDegrees(Math.atan2(dY, horizontal)));

        // Плавное наведение камеры
        smoother.towards(targetYaw, targetPitch, smoothSpeed.get(), 0.05);
        mc.player.setYRot(smoother.getYaw());
        mc.player.setXRot(smoother.getPitch());

        // Бьём только когда прицел реально долетел до цели (рысканье И тангаж)
        float deltaYaw = Math.abs(Mth.wrapDegrees(mc.player.getYRot() - targetYaw));
        float deltaPitch = Math.abs(Mth.wrapDegrees(mc.player.getXRot() - targetPitch));
        if (deltaYaw > angleGate.get() || deltaPitch > angleGate.get()) return;
        if (mc.player.distanceTo(legitLocked) > range.get()) return;

        if (hitTicks >= (8 + randomDelay)) {
            if (onlyCrits.get() && mc.player.onGround()) {
                mc.player.jumpFromGround();
                return;
            }
            CombatUtil.attack(mc, legitLocked);
            randomDelay = Math.random() * 4.0;
            hitTicks = 0;
        }
    }

    /**
     * Free: the camera is never touched and no movement keys are pressed, so you walk, jump and look around
     * normally. Anything in Attack Range gets hit when the attack is charged (in the air, only while falling
     * if Only Crits is on). Works while eating or holding a shield, since it does not use the mouse click.
     */
    private void free() {
        LivingEntity t = CombatUtil.findTarget(mc, range.get(), 360.0, legitTargets.get(), !freeWalls.get());
        if (t == null) return;
        if (mc.player.getAttackStrengthScale(0.5f) < 0.92f) return;
        boolean falling = mc.player.getDeltaMovement().y < 0 && mc.player.fallDistance > 0.0f;
        if (onlyCrits.get() && !mc.player.onGround() && !falling) return;
        CombatUtil.attack(mc, t);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (mode.getMode().equals("Free")) { releaseSpinKeys(); locked = null; legitLocked = null; free(); return; }
        if (mode.getMode().equals("Krutilka")) { legitLocked = null; spin(); return; }
        releaseSpinKeys();
        locked = null;
        legit();
    }
}