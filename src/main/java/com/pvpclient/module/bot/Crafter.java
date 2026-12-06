package com.pvpclient.module.bot;

import com.pvpclient.util.Compat;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/**
 * Крафт новой кирки, когда все старые почти сломаны.
 * Порядок: [брёвна → доски] → [верстак] → поставить/открыть верстак → [палки] → кирка.
 * Материалы: железные слитки > булыжник > доски. Если не хватает — просит модуль добыть блоки
 * (NEED_GATHER + gatherPred()).
 * Все клики делаются обычными кликами по слотам (никаких подмен пакетов).
 */
final class Crafter {
    enum Status { RUNNING, NEED_GATHER, DONE, FAILED }
    private enum Op { GRID, PLACE_TABLE, OPEN_TABLE, CLOSE }
    private enum Mat { IRON, STONE, WOOD }

    private static final class Job {
        final Op op;
        final int[] cells;
        final List<Predicate<ItemStack>> need;
        int phase, wait;
        Job(Op op, int[] cells, List<Predicate<ItemStack>> need) { this.op = op; this.cells = cells; this.need = need; }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final BotInventory inv;
    private final Deque<Job> jobs = new ArrayDeque<>();
    private boolean planned;
    private Predicate<BlockState> gather;

    Crafter(BotInventory inv) { this.inv = inv; }

    boolean active() { return planned; }
    Predicate<BlockState> gatherPred() { return gather; }

    void reset() {
        if (planned && mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        jobs.clear();
        planned = false;
    }

    // ---------- предикаты предметов ----------
    private static final Predicate<ItemStack> LOG = s -> s.is(ItemTags.LOGS);
    private static final Predicate<ItemStack> PLANK = s -> s.is(ItemTags.PLANKS);
    private static final Predicate<ItemStack> STICK = s -> s.is(Items.STICK);
    private static final Predicate<ItemStack> IRON = s -> s.is(Items.IRON_INGOT);
    private static final Predicate<ItemStack> STONE = s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.BLACKSTONE);

    private BlockPos findTable(int r) {
        BlockPos c = mc.player.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (!mc.level.getBlockState(p).is(Blocks.CRAFTING_TABLE)) continue;
            double d = p.distSqr(c);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    // ---------- планирование ----------
    private Status plan() {
        int iron = inv.count(IRON), stone = inv.count(STONE), planks = inv.count(PLANK);
        int logs = inv.count(LOG), sticks = inv.count(STICK);
        BlockPos tbl = findTable(4);
        boolean haveTable = tbl != null || inv.find(s -> s.is(Items.CRAFTING_TABLE)) >= 0;

        int plankNeed = (sticks >= 2 ? 0 : 2) + (haveTable ? 0 : 4);
        int budget = planks + logs * 4;
        Mat kind = null;
        if (iron >= 3 && budget >= plankNeed) kind = Mat.IRON;
        else if (stone >= 3 && budget >= plankNeed) kind = Mat.STONE;
        else if (budget >= plankNeed + 3) kind = Mat.WOOD;

        if (kind == null) {
            boolean needWood = budget < plankNeed || !inv.hasAnyPick();
            gather = needWood
                    ? s -> s.is(BlockTags.LOGS)
                    : s -> s.is(Blocks.STONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.DEEPSLATE);
            return Status.NEED_GATHER;
        }

        int needPlanks = plankNeed + (kind == Mat.WOOD ? 3 : 0);
        for (int have = planks; have < needPlanks; have += 4) jobs.add(new Job(Op.GRID, new int[]{1}, List.of(LOG)));
        if (!haveTable) jobs.add(new Job(Op.GRID, new int[]{1, 2, 3, 4}, List.of(PLANK, PLANK, PLANK, PLANK)));
        if (tbl == null) jobs.add(new Job(Op.PLACE_TABLE, new int[0], List.of()));
        jobs.add(new Job(Op.OPEN_TABLE, new int[0], List.of()));
        if (sticks < 2) jobs.add(new Job(Op.GRID, new int[]{1, 4}, List.of(PLANK, PLANK)));
        Predicate<ItemStack> mat = kind == Mat.IRON ? IRON : kind == Mat.STONE ? STONE : PLANK;
        jobs.add(new Job(Op.GRID, new int[]{1, 2, 3, 5, 8}, List.of(mat, mat, mat, STICK, STICK)));
        jobs.add(new Job(Op.CLOSE, new int[0], List.of()));
        planned = true;
        return null;
    }

    // ---------- главный тик ----------
    Status tick() {
        if (!planned) {
            Status s = plan();
            if (s != null) return s;
        }
        Job j = jobs.peek();
        if (j == null) { planned = false; return Status.DONE; }
        int r = switch (j.op) {
            case GRID -> grid(j);
            case PLACE_TABLE -> placeTable(j);
            case OPEN_TABLE -> openTable(j);
            case CLOSE -> { mc.player.closeContainer(); yield 1; }
        };
        if (r < 0) { reset(); return Status.FAILED; }
        if (r > 0) jobs.poll();
        return Status.RUNNING;
    }

    // ---------- работа с сеткой крафта ----------
    private void click(AbstractContainerMenu h, int slot, int button, ContainerInput t) {
        mc.gameMode.handleContainerInput(h.containerId, slot, button, t, mc.player);
    }

    private int source(AbstractContainerMenu h, Predicate<ItemStack> p) {
        for (int i = 0; i < h.slots.size(); i++) {
            var s = h.slots.get(i);
            if (s.container == mc.player.getInventory() && s.hasItem() && p.test(s.getItem())) return i;
        }
        return -1;
    }

    /** 0 — идёт, 1 — готово, -1 — ошибка. */
    private int grid(Job j) {
        AbstractContainerMenu h = mc.player.containerMenu;
        switch (j.phase) {
            case 0 -> { // раскладываем по одному предмету в нужные клетки
                for (int c : j.cells) if (c > 4 && !(h instanceof CraftingMenu)) return -1;
                for (int i = 0; i < j.cells.length; i++) {
                    int src = source(h, j.need.get(i));
                    if (src < 0) return -1;
                    click(h, src, 0, ContainerInput.PICKUP);         // взяли стак
                    click(h, j.cells[i], 1, ContainerInput.PICKUP);  // правый клик — положили 1 штуку
                    click(h, src, 0, ContainerInput.PICKUP);         // вернули остаток
                }
                j.phase = 1; j.wait = 0;
            }
            case 1 -> { // ждём результат от сервера
                if (h.getSlot(0).hasItem()) j.phase = 2;
                else if (++j.wait > 30) return -1;
            }
            case 2 -> { click(h, 0, 0, ContainerInput.QUICK_MOVE); j.phase = 3; }
            default -> { // убираем остатки из сетки
                for (int c : j.cells) if (h.getSlot(c).hasItem()) click(h, c, 0, ContainerInput.QUICK_MOVE);
                return 1;
            }
        }
        return 0;
    }

    private int placeTable(Job j) {
        if (j.phase == 0) {
            int slot = inv.toHotbar(inv.find(s -> s.is(Items.CRAFTING_TABLE)));
            if (slot < 0) return -1;
            inv.select(slot);
            BlockPos p = mc.player.blockPosition();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (BotUtil.passable(mc.level, n) && BotUtil.canStand(mc.level, n.below())) {
                    Vec3 hit = Vec3.atCenterOf(n.below()).add(0, 0.5, 0);
                    Look.at(mc, hit, 80f);
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, n.below(), false));
                    Compat.swing(mc.player, InteractionHand.MAIN_HAND);
                    j.phase = 1; j.wait = 0;
                    return 0;
                }
            }
            return -1;
        }
        if (findTable(4) != null) return 1;
        return ++j.wait > 20 ? -1 : 0;
    }

    private int openTable(Job j) {
        if (mc.player.containerMenu instanceof CraftingMenu) return 1;
        if (j.phase == 0 || j.wait++ > 40) {
            BlockPos t = findTable(4);
            if (t == null) return -1;
            if (j.phase > 2) return -1;
            Vec3 c = Vec3.atCenterOf(t);
            Look.at(mc, c, 80f);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(c.add(0, 0.5, 0), Direction.UP, t, false));
            j.phase++;
            j.wait = 0;
        }
        return 0;
    }
}
