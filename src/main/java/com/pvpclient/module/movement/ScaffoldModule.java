package com.pvpclient.module.movement;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.ItemUser;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Scaffold: puts a block under your feet while you walk, run or jump (towers up when you jump in place).
 * Blocks come from your hotbar. Placement is a normal block-place click on a neighbouring block.
 */
public final class ScaffoldModule extends ClientModule {
    private final NumberSetting perTick = add(new NumberSetting("Blocks Per Tick", 2, 1, 4, 1));
    private final NumberSetting lookahead = add(new NumberSetting("Lookahead (ticks)", 2, 0, 6, 1));
    private final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));

    private int warn;

    public ScaffoldModule() {
        super("Scaffold", "Places blocks under your feet while you walk or jump", Category.MOVEMENT);
        markRestricted();
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) return;
        if (p.isUsingItem() || ItemUser.busy() || p.getAbilities().flying || p.isSpectator()) return;

        // cells that should be solid: under the feet now and where you will be in a moment
        Set<BlockPos> wanted = new LinkedHashSet<>();
        wanted.add(under(p.getX(), p.getY(), p.getZ()));
        Vec3 v = p.getDeltaMovement();
        int la = lookahead.getInt();
        if (la > 0) wanted.add(under(p.getX() + v.x * la, p.getY(), p.getZ() + v.z * la));

        Set<BlockPos> missing = new LinkedHashSet<>();
        for (BlockPos t : wanted) if (canReplace(t)) missing.add(t);
        if (missing.isEmpty()) return;

        // if a cell has no solid neighbour (e.g. diagonal step off a ledge) also try its horizontal neighbours
        Set<BlockPos> candidates = new LinkedHashSet<>(missing);
        for (BlockPos t : missing) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = t.relative(d);
                if (canReplace(n)) candidates.add(n);
            }
        }

        int slot = findBlockSlot(p);
        if (slot < 0) {
            if (warn++ % 60 == 0) Compat.msg(p, Component.literal("Scaffold: no blocks in the hotbar"), true);
            return;
        }

        int prev = p.getInventory().getSelectedSlot();
        int placed = 0;
        boolean switched = false;
        for (BlockPos t : candidates) {
            if (placed >= perTick.getInt()) break;
            if (p.getBoundingBox().intersects(new AABB(t))) continue; // cannot place inside yourself
            if (!switched && slot != prev) { p.getInventory().setSelectedSlot(slot); switched = true; }
            if (place(p, t)) placed++;
        }
        if (switched && switchBack.get()) p.getInventory().setSelectedSlot(prev);
    }

    private static BlockPos under(double x, double y, double z) {
        return BlockPos.containing(x, y - 1.0, z);
    }

    private boolean canReplace(BlockPos pos) {
        BlockState s = mc.level.getBlockState(pos);
        return s.isAir() || (s.canBeReplaced() && s.getFluidState().isEmpty());
    }

    private boolean place(LocalPlayer p, BlockPos target) {
        Vec3 eye = p.getEyePosition();
        double reach = p.blockInteractionRange();
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos nb = target.relative(d);
            BlockState ns = mc.level.getBlockState(nb);
            if (ns.isAir() || !ns.isSolid() || ns.hasBlockEntity()) continue;
            Direction face = d.getOpposite();
            Vec3 hit = Vec3.atCenterOf(nb).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            if (eye.distanceTo(hit) > reach) continue;
            var r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, nb, false));
            if (r.consumesAction()) {
                Compat.swing(p, InteractionHand.MAIN_HAND);
                return true;
            }
        }
        return false;
    }

    /** Hotbar slot with the biggest stack of a plain full block (no sand/gravel, TNT or block entities). */
    private int findBlockSlot(LocalPlayer p) {
        int best = -1, bestCount = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) continue;
            Block b = bi.getBlock();
            BlockState st = b.defaultBlockState();
            if (b instanceof FallingBlock || b instanceof TntBlock || st.hasBlockEntity()) continue;
            if (!st.isCollisionShapeFullBlock(mc.level, BlockPos.ZERO)) continue;
            if (s.getCount() > bestCount) { bestCount = s.getCount(); best = i; }
        }
        return best;
    }
}
