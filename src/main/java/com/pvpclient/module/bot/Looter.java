package com.pvpclient.module.bot;

import com.pvpclient.util.Compat;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Подходит к сундуку, открывает его и забирает ценные предметы (shift-клик, по одному слоту за тик). */
final class Looter {
    enum Status { RUNNING, DONE, FAILED }

    private final Minecraft mc = Minecraft.getInstance();
    private final PathFollower follower;
    private final WorldScanner scanner;
    private final Pattern keyRe;
    private int phase, ticks, attempts;
    private final Set<Integer> skip = new HashSet<>();

    Looter(PathFollower follower, WorldScanner scanner, Pattern keyRe) {
        this.follower = follower;
        this.scanner = scanner;
        this.keyRe = keyRe;
    }

    /** Открыт ли наш контейнер (чтобы модуль не считал экран «меню игрока»). */
    boolean active() { return phase >= 1; }

    void reset() {
        if (phase >= 2 && mc.player != null) mc.player.closeContainer();
        phase = 0; ticks = 0; attempts = 0; skip.clear();
    }

    Status tick(BlockPos chest, Mover mover) {
        switch (phase) {
            case 0 -> { // подход
                Vec3 c = Vec3.atCenterOf(chest);
                if (mc.player.getEyePosition().distanceTo(c) <= 4.2 && scanner.visible(chest)) {
                    follower.cancel();
                    phase = 1;
                    return Status.RUNNING;
                }
                Mover.Go g = mover.go(PathFinder.near(chest, 2.5), false);
                if (g == Mover.Go.FAILED) { reset(); return Status.FAILED; }
                return Status.RUNNING;
            }
            case 1 -> { // открыть
                BlockState st = mc.level.getBlockState(chest);
                if (!st.hasBlockEntity()) { reset(); return Status.FAILED; }
                Vec3 c = Vec3.atCenterOf(chest);
                Look.at(mc, c, 60f);
                Direction face = Direction.getApproximateNearest(mc.player.getEyePosition().x - c.x, mc.player.getEyePosition().y - c.y, mc.player.getEyePosition().z - c.z);
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(c, face, chest, false));
                Compat.swing(mc.player, InteractionHand.MAIN_HAND);
                phase = 2; ticks = 0;
                return Status.RUNNING;
            }
            case 2 -> { // ждём окно сундука
                if (mc.player.containerMenu instanceof ChestMenu) { phase = 3; ticks = 0; return Status.RUNNING; }
                if (++ticks > 40) {
                    phase = 1; // повторная попытка
                    if (++attempts >= 3) { reset(); return Status.FAILED; }
                }
                return Status.RUNNING;
            }
            case 3 -> { // забираем лут
                AbstractContainerMenu h = mc.player.containerMenu;
                if (!(h instanceof ChestMenu gh)) { reset(); return Status.FAILED; }
                int size = gh.getRowCount() * 9;
                for (int i = 0; i < size; i++) {
                    if (skip.contains(i)) continue;
                    Slot s = h.slots.get(i);
                    if (!s.hasItem() || !BotInventory.valuable(s.getItem(), keyRe)) continue;
                    mc.gameMode.handleContainerInput(h.containerId, i, 0, ContainerInput.QUICK_MOVE, mc.player);
                    if (++ticks > 120) { phase = 4; return Status.RUNNING; }
                    skip.add(i); // каждый слот пробуем один раз (если инвентарь полон — не зацикливаемся)
                    return Status.RUNNING;
                }
                phase = 4;
                return Status.RUNNING;
            }
            default -> { // закрыть
                mc.player.closeContainer();
                phase = 0; ticks = 0; attempts = 0; skip.clear();
                return Status.DONE;
            }
        }
    }
}
