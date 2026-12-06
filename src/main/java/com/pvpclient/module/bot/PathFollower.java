package com.pvpclient.module.bot;

import com.pvpclient.util.Compat;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Ведёт игрока по найденному пути «как человек»: зажимает W/Space/Ctrl, плавно крутит камеру,
 * ломает блоки (обычная добыча через interactionManager) и ставит блоки для моста.
 */
public final class PathFollower {
    public enum Status { RUNNING, DONE, FAILED }

    private final Minecraft mc = Minecraft.getInstance();
    private final BotInventory inv;

    private List<PathFinder.Node> path = List.of();
    private int idx, stuck, nodeTicks, mineTicks, pillarPhase;
    private Vec3 lastPos = Vec3.ZERO;
    private BlockPos mining;

    public PathFollower(BotInventory inv) { this.inv = inv; }

    public boolean active() { return idx < path.size(); }

    public List<PathFinder.Node> remaining() { return active() ? path.subList(idx, path.size()) : List.of(); }

    public BlockPos miningPos() { return mining; }

    public void set(List<PathFinder.Node> p) {
        cancel();
        path = p;
        idx = 0;
        stuck = 0;
        nodeTicks = 0;
        pillarPhase = 0;
        lastPos = mc.player.position();
    }

    public void stopKeys() {
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    public void cancel() {
        path = List.of();
        idx = 0;
        pillarPhase = 0;
        mining = null;
        stopKeys();
        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
    }

    // ------------------------------------------------------------------
    public Status tick() {
        if (!active()) return Status.DONE;
        LocalPlayer p = mc.player;

        for (int guard = 0; guard < 3 && active(); guard++) {
            PathFinder.Node n = path.get(idx);
            Vec3 me = p.position();
            Vec3 c = Vec3.atBottomCenterOf(n.pos);
            double dx = c.x - me.x, dz = c.z - me.z, dy = c.y - me.y;
            double hd = Math.sqrt(dx * dx + dz * dz);

            if (hd < 0.4 && Math.abs(dy) < 0.8 && (n.breaks.isEmpty() || allClear(n)) ) {
                idx++; stuck = 0; nodeTicks = 0;
                continue;
            }
            return step(p, n, dx, dz, hd);
        }
        if (!active()) { stopKeys(); return Status.DONE; }
        return Status.RUNNING;
    }

    private boolean allClear(PathFinder.Node n) {
        for (BlockPos b : n.breaks) if (!BotUtil.passable(mc.level, b)) return false;
        return true;
    }

    private Status step(LocalPlayer p, PathFinder.Node n, double dx, double dz, double hd) {
        if (++nodeTicks > 160) return fail();

        // Пилларинг — отдельная последовательность (прыжок → установка блока под ноги в полёте),
        // к обычному «ломаем/ставим/идём» не подходит: тут блок ставится ПОД игрока, а не перед ним.
        if (n.kind == PathFinder.Kind.PILLAR) return pillarStep(p, n);

        // 1) сначала ломаем всё, что мешает
        for (BlockPos b : n.breaks) {
            if (!BotUtil.passable(mc.level, b)) {
                stopKeys();
                if (!mineBlock(b)) return fail();
                return Status.RUNNING;
            }
        }
        mining = null;

        // 2) ставим блок (мост)
        if (n.place != null && BotUtil.placeable(mc.level, n.place)) {
            stopKeys();
            if (!placeBlock(n.place)) return fail();
            return Status.RUNNING;
        }

        // 3) идём
        Look.yaw(mc, dx, dz, 32f);
        boolean aligned = Look.yawError(mc, dx, dz) < 50f;
        mc.options.keyUp.setDown(aligned);
        mc.options.keySprint.setDown(aligned && n.kind == PathFinder.Kind.WALK && n.breaks.isEmpty());
        boolean jump = (n.isJump() && hd < 1.4 && p.onGround()) || (p.horizontalCollision && p.onGround());
        mc.options.keyJump.setDown(jump);

        // 4) защита от застревания
        Vec3 me = p.position();
        if (me.distanceToSqr(lastPos) < 0.0004) { if (++stuck > 40) return fail(); }
        else { stuck = 0; lastPos = me; }
        return Status.RUNNING;
    }

    private Status fail() { cancel(); return Status.FAILED; }

    /** Прыжок на месте с установкой блока под ноги в полёте — подъём без готовой ступени. */
    private Status pillarStep(LocalPlayer p, PathFinder.Node n) {
        mining = null;
        mc.options.keyUp.setDown(false);
        mc.options.keySprint.setDown(false);
        switch (pillarPhase) {
            case 0 -> { // отталкиваемся
                mc.options.keyJump.setDown(true);
                if (!p.onGround()) { pillarPhase = 1; mc.options.keyJump.setDown(false); }
            }
            case 1 -> { // в полёте — ставим блок под ноги, пока не приземлились обратно
                if (n.place != null && BotUtil.placeable(mc.level, n.place)) {
                    if (!placeBlock(n.place)) return fail();
                } else {
                    pillarPhase = 2;
                }
            }
            default -> { // стоим на новом блоке — узел закрыт
                if (p.onGround()) { idx++; pillarPhase = 0; nodeTicks = 0; stuck = 0; }
            }
        }
        return Status.RUNNING;
    }

    // ------------------------------------------------------------------
    /** Ломает блок обычной добычей. false — не достать или слишком долго. */
    public boolean mineBlock(BlockPos b) {
        LocalPlayer p = mc.player;
        Vec3 eye = p.getEyePosition();
        Vec3 c = Vec3.atCenterOf(b);
        if (eye.distanceTo(c) > 5.0) return false;
        BlockState st = mc.level.getBlockState(b);
        if (!b.equals(mining)) { mining = b; mineTicks = 0; inv.equipBestTool(st); }
        if (++mineTicks > 300) { mining = null; return false; }
        Look.at(mc, c, 45f);
        Direction face = Direction.getApproximateNearest(eye.x - c.x, eye.y - c.y, eye.z - c.z);
        mc.gameMode.continueDestroyBlock(b, face);
        Compat.swing(p, InteractionHand.MAIN_HAND);
        return true;
    }

    /** Ставит блок в позицию target, кликая по соседнему твёрдому блоку. */
    private boolean placeBlock(BlockPos target) {
        int slot = inv.scaffoldHotbar();
        if (slot < 0) return false;
        inv.select(slot);
        for (Direction d : Direction.values()) {
            BlockPos nb = target.relative(d);
            if (!mc.level.getBlockState(nb).isRedstoneConductor(mc.level, nb)) continue;
            Direction face = d.getOpposite();
            Vec3 hitVec = Vec3.atCenterOf(nb).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            if (mc.player.getEyePosition().distanceTo(hitVec) > 4.5) continue;
            Look.at(mc, hitVec, 60f);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hitVec, face, nb, false));
            Compat.swing(mc.player, InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }
}
