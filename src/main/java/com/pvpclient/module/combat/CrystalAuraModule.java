package com.pvpclient.module.combat;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.module.bot.BotGuard;
import com.pvpclient.module.bot.BotInventory;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.CombatUtil;
import com.pvpclient.util.Ents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Crystal Aura: ставит обсидиан рядом с противником, на него — кристалл, и взрывает его,
 * ТОЛЬКО если расчёт урона говорит, что тебе это безопасно.
 *
 * Расчёт: ванильная формула взрыва (сила 6): дистанция, экспозиция (лучи через блоки),
 * броня и стойкость брони — без надуманных запасов, иначе модуль почти никогда не находит
 * «безопасное» место (раньше тут был множитель ×1.5, из-за которого самоурон всегда казался
 * завышенным и кристалл почти никогда не ставился/не взрывался).
 * Условия безопасности: урон по тебе ≤ Max Self Damage и после взрыва остаётся ≥ Safety HP.
 *
 * ВАЖНО: чтобы дотянуться до кристалла, ты обычно стоишь так же близко к нему, как и противник,
 * так что какой-то самоурон — это нормально, не баг. Если модуль «ничего не делает», это почти
 * всегда означает, что на вас нет брони и честный расчёт не находит ни одного безопасного места —
 * наденьте броню или поднимите Max Self Damage/Safety HP.
 *
 * Работает только в одиночной игре / LAN / на серверах из authorizedServers (BotGuard).
 * Предметы (обсидиан, кристаллы) должны быть в инвентаре; в хотбар переносятся автоматически.
 */
public final class CrystalAuraModule extends ClientModule {
    private final ModeSetting targets = add(new ModeSetting("Targets", 0, CombatUtil.TARGET_MODES));
    private final NumberSetting targetRange = add(new NumberSetting("Target Range", 10, 4, 16, 1));
    private final NumberSetting placeRange = add(new NumberSetting("Place Range", 4.5, 3.0, 5.0, 0.1));
    private final NumberSetting minTarget = add(new NumberSetting("Min Target Damage", 5, 1, 36, 0.5));
    private final NumberSetting maxSelf = add(new NumberSetting("Max Self Damage", 9, 0, 20, 0.5));
    private final NumberSetting safetyHp = add(new NumberSetting("Safety HP", 6, 1, 20, 0.5));
    private final NumberSetting placeDelay = add(new NumberSetting("Place Delay (ticks)", 2, 0, 10, 1));
    private final NumberSetting breakDelay = add(new NumberSetting("Break Delay (ticks)", 1, 0, 10, 1));
    private final BooleanSetting placeObsidian = add(new BooleanSetting("Place Obsidian", true));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Target Through Walls", true));
    private final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate Camera", true));

    private record Spot(BlockPos base, boolean needsObsidian, float target, float self, BlockPos clickBlock, Direction clickFace) {}

    private final BotInventory inv = new BotInventory();
    private int placeTicks, breakTicks, planTicks;
    private Spot plan;

    public CrystalAuraModule() {
        super("Crystal Aura", "Обсидиан + кристалл рядом с врагом с расчётом урона (singleplayer / свои серверы)", Category.COMBAT);
        markRestricted();
    }

    @Override protected void onDisable() { plan = null; }

    // ------------------------------------------------------------------
    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) return;
        if (!BotGuard.allowed(mc)) return;
        placeTicks++; breakTicks++;

        LivingEntity target = CombatUtil.findTarget(mc, targetRange.get(), 360.0, targets.get(), !throughWalls.get());
        if (target == null) { plan = null; return; }
        int origSlot = mc.player.getInventory().getSelectedSlot();

        boolean haveCrystal = inv.find(s -> s.is(Items.END_CRYSTAL)) >= 0;
        if (!haveCrystal) { warn("нет кристаллов в инвентаре"); return; }

        // 1) Взорвать кристалл, если это безопасно
        if (breakTicks >= breakDelay.getInt() && tryBreak(target)) breakTicks = 0;

        // 2) Раз в 3 тика пересчитываем лучшее место
        if (planTicks++ % 3 == 0) {
            plan = computePlan(target);
            if (plan == null) warn("нет безопасного места (нужна броня или подними Max Self Damage)");
        }
        if (plan != null && placeTicks >= placeDelay.getInt()) {
            boolean ok;
            if (plan.needsObsidian()) ok = placeObsidian.get() && placeBlock(plan);
            else ok = placeCrystal(plan.base());
            if (ok) placeTicks = 0;
        }
        if (switchBack.get() && mc.player.getInventory().getSelectedSlot() != origSlot) {
            mc.player.getInventory().setSelectedSlot(origSlot);
        }
    }

    /** How far you can really hit a crystal: the server checks the distance to its hitbox, not its center. */
    private double breakReach() { return mc.player.entityInteractionRange() + 0.5; }

    // ---------------------------- диагностика ----------------------------
    private int warnTicks;
    private void warn(String msg) {
        if (warnTicks++ % 40 == 0) Compat.msg(mc.player, net.minecraft.network.chat.Component.literal("Crystal Aura: " + msg), true);
    }

    // ---------------------------- действия ----------------------------
    private boolean tryBreak(LivingEntity target) {
        Vec3 eye = mc.player.getEyePosition();
        Entity best = null;
        float bestScore = -999;
        List<Entity> list = mc.level.getEntities((Entity) null,
                mc.player.getBoundingBox().inflate(10.0), c -> Ents.is(c, "end_crystal") && c.isAlive());
        for (Entity c : list) {
            if (CombatUtil.distanceToBox(eye, c.getBoundingBox()) > breakReach()) continue;
            Vec3 center = c.position().add(0, 0.06, 0);
            if (c.distanceToSqr(target) > 64) continue; // чужие кристаллы не трогаем
            float self = damage(mc.player, center), tgt = damage(target, center);
            if (!safe(self)) continue;
            float score = tgt - self;
            if (score > bestScore) { bestScore = score; best = c; }
        }
        if (best == null) return false;
        if (rotate.get()) aim(best.position().add(0, 0.5, 0));
        CombatUtil.attack(mc, best);
        return true;
    }

    private boolean placeCrystal(BlockPos base) {
        if (!selectItem(Items.END_CRYSTAL)) return false;
        Vec3 hit = Vec3.atCenterOf(base).add(0, 0.5, 0);
        if (mc.player.getEyePosition().distanceTo(hit) > Math.min(placeRange.get(), mc.player.blockInteractionRange())) return false;
        if (rotate.get()) aim(hit);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, base, false));
        Compat.swing(mc.player, InteractionHand.MAIN_HAND);
        return true;
    }

    private boolean placeBlock(Spot s) {
        if (!selectItem(Items.OBSIDIAN)) return false;
        Vec3 hit = Vec3.atCenterOf(s.clickBlock()).add(s.clickFace().getStepX() * 0.5, s.clickFace().getStepY() * 0.5, s.clickFace().getStepZ() * 0.5);
        if (rotate.get()) aim(hit);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, s.clickFace(), s.clickBlock(), false));
        Compat.swing(mc.player, InteractionHand.MAIN_HAND);
        return true;
    }

    /** Берёт предмет в руку (переносит в хотбар при необходимости). */
    private boolean selectItem(Item item) {
        if (mc.player.getMainHandItem().is(item)) return true;
        int idx = inv.find(s -> s.is(item));
        if (idx < 0) return false;
        int slot = inv.toHotbar(idx);
        if (slot < 0) return false;
        inv.select(slot);
        return true;
    }

    // ---------------------------- планирование ----------------------------
    private Spot computePlan(LivingEntity target) {
        Vec3 eye = mc.player.getEyePosition();
        double reach = placeRange.get();
        BlockPos tp = target.blockPosition();
        AABB tBox = target.getBoundingBox(), pBox = mc.player.getBoundingBox();
        boolean haveCrystal = inv.find(s -> s.is(Items.END_CRYSTAL)) >= 0;
        boolean haveObsidian = placeObsidian.get() && inv.find(s -> s.is(Items.OBSIDIAN)) >= 0;
        if (!haveCrystal) return null;

        List<Spot> rough = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -2; y <= 1; y++) {
            BlockPos p = tp.offset(x, y, z);
            BlockState st = mc.level.getBlockState(p);
            boolean isBase = st.is(Blocks.OBSIDIAN) || st.is(Blocks.BEDROCK);
            boolean canPlaceObs = haveObsidian && st.isAir();
            if (!isBase && !canPlaceObs) continue;
            if (!mc.level.getBlockState(p.above()).isAir() || !mc.level.getBlockState(p.above(2)).isAir()) continue;
            AABB crystalBox = new AABB(p.getX(), p.getY() + 1, p.getZ(), p.getX() + 1, p.getY() + 3, p.getZ() + 1);
            if (!mc.level.getEntities(null, crystalBox).isEmpty()) continue;
            if (!isBase && (tBox.intersects(new AABB(p)) || pBox.intersects(new AABB(p)))) continue;
            if (eye.distanceTo(Vec3.atCenterOf(p)) > Math.min(reach, mc.player.blockInteractionRange())) continue;
            // a crystal you cannot reach to break is useless (placed too far = never explodes)
            if (CombatUtil.distanceToBox(eye, crystalBox) > breakReach()) continue;

            Vec3 center = new Vec3(p.getX() + 0.5, p.getY() + 1.0625, p.getZ() + 0.5);
            float tEst = estimate(target, center), sEst = estimate(mc.player, center);
            if (tEst < minTarget.get() || sEst > maxSelf.get() + 4) continue; // грубый отсев
            BlockPos cb = null; Direction cf = null;
            if (!isBase) { // нужен сосед, по которому кликнем, чтобы поставить обсидиан
                for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                    BlockPos nb = p.relative(d);
                    if (!mc.level.getBlockState(nb).isRedstoneConductor(mc.level, nb)) continue;
                    Vec3 hv = Vec3.atCenterOf(nb).add(d.getOpposite().getStepX() * 0.5, d.getOpposite().getStepY() * 0.5, d.getOpposite().getStepZ() * 0.5);
                    if (eye.distanceTo(hv) > reach) continue;
                    cb = nb; cf = d.getOpposite();
                    break;
                }
                if (cb == null) continue;
            }
            rough.add(new Spot(p, !isBase, tEst, sEst, cb, cf));
        }
        rough.sort(Comparator.comparingDouble((Spot s) -> -(s.target() - s.self())));

        Spot best = null;
        float bestScore = -999;
        for (int i = 0; i < Math.min(10, rough.size()); i++) { // точный расчёт только для лучших кандидатов
            Spot s = rough.get(i);
            Vec3 center = new Vec3(s.base().getX() + 0.5, s.base().getY() + 1.0625, s.base().getZ() + 0.5);
            float t = damage(target, center), self = damage(mc.player, center);
            if (t < minTarget.get() || !safe(self)) continue;
            float score = t - self * 1.5f + (s.needsObsidian() ? -2f : 0f); // готовая база предпочтительнее
            if (score > bestScore) { bestScore = score; best = new Spot(s.base(), s.needsObsidian(), t, self, s.clickBlock(), s.clickFace()); }
        }
        return best;
    }

    private boolean safe(float selfDamage) {
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        return selfDamage <= maxSelf.get() && hp - selfDamage >= safetyHp.get();
    }

    // ---------------------------- расчёт урона ----------------------------
    /** Быстрая оценка без лучей (экспозиция = 1). */
    private float estimate(LivingEntity e, Vec3 center) { return calc(e, center, 1.0); }

    /** Точный расчёт с экспозицией. */
    private float damage(LivingEntity e, Vec3 center) {
        if (e.position().distanceTo(center) > 12.0) return 0;
        return calc(e, center, exposure(center, e));
    }

    private float calc(LivingEntity e, Vec3 center, double exposure) {
        double dist = e.position().distanceTo(center) / 12.0; // сила 6 → радиус 12
        if (dist > 1.0) return 0;
        double impact = (1.0 - dist) * exposure;
        float dmg = (float) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
        float armor = e.getArmorValue();
        float tough = (float) e.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float g = Mth.clamp(armor - dmg / (2.0f + tough / 4.0f), armor * 0.2f, 20.0f);
        return Math.max(0f, dmg * (1.0f - g / 25.0f));
    }

    /** Как в ваниле: доля точек хитбокса, до которых от центра взрыва долетает луч без препятствий. */
    private double exposure(Vec3 center, LivingEntity e) {
        AABB b = e.getBoundingBox();
        double dx = 1.0 / ((b.maxX - b.minX) * 2.0 + 1.0), dy = 1.0 / ((b.maxY - b.minY) * 2.0 + 1.0), dz = 1.0 / ((b.maxZ - b.minZ) * 2.0 + 1.0);
        double ox = (1.0 - Math.floor(1.0 / dx) * dx) / 2.0, oz = (1.0 - Math.floor(1.0 / dz) * dz) / 2.0;
        int hit = 0, total = 0;
        for (double x = 0; x <= 1.0; x += dx) for (double y = 0; y <= 1.0; y += dy) for (double z = 0; z <= 1.0; z += dz) {
            Vec3 p = new Vec3(Mth.lerp(x, b.minX, b.maxX) + ox, Mth.lerp(y, b.minY, b.maxY), Mth.lerp(z, b.minZ, b.maxZ) + oz);
            var r = mc.level.clip(new ClipContext(p, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
            if (r.getType() == HitResult.Type.MISS) hit++;
            total++;
        }
        return total == 0 ? 0 : (double) hit / total;
    }

    // ---------------------------- камера ----------------------------
    private void aim(Vec3 t) {
        Vec3 eye = mc.player.getEyePosition();
        double dx = t.x - eye.x, dy = t.y - eye.y, dz = t.z - eye.z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        mc.player.setYRot(mc.player.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - mc.player.getYRot()), -70f, 70f));
        mc.player.setXRot(Mth.clamp(mc.player.getXRot() + Mth.clamp(pitch - mc.player.getXRot(), -70f, 70f), -90f, 90f));
    }
}
