package com.pvpclient.module.bot;

import com.pvpclient.util.WorldDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Подсветка действий бота прямо в мире (через WorldDraw, видно сквозь стены):
 *  • красный контур у блоков, которые бот сломает/поставит;
 *  • голубая линия маршрута;
 *  • жёлтые рамки — места, где бот прыгнет.
 */
final class BotRenderer {
    private final Minecraft mc = Minecraft.getInstance();

    void render(PathFollower follower, BlockPos mineTarget, double radius) {
        if (mc.player == null || mc.level == null) return;

        List<BlockPos> red = new ArrayList<>();
        List<Vec3> pts = new ArrayList<>();
        List<Vec3> jumps = new ArrayList<>();
        pts.add(mc.player.position().add(0, 0.1, 0));

        int n = 0;
        for (PathFinder.Node nd : follower.remaining()) {
            if (n++ > 48) break;
            Vec3 c = Vec3.atBottomCenterOf(nd.pos);
            pts.add(c.add(0, 0.1, 0));
            if (nd.isJump()) jumps.add(c);
            for (BlockPos b : nd.breaks) if (!BotUtil.passable(mc.level, b)) red.add(b);
            if (nd.place != null && BotUtil.placeable(mc.level, nd.place)) red.add(nd.place);
        }
        if (mineTarget != null && !BotUtil.passable(mc.level, mineTarget)) red.add(mineTarget);
        if (red.isEmpty() && pts.size() < 2) return;

        Vec3 me = mc.player.position();
        for (BlockPos b : red) {
            if (Vec3.atCenterOf(b).distanceTo(me) > radius) continue;
            WorldDraw.outline(new AABB(b).inflate(0.003), 0xFF1A1A, 1.0f, 0.03f);
        }
        for (int i = 1; i < pts.size(); i++) {
            WorldDraw.line(pts.get(i - 1), pts.get(i), 0x00E5FF, 1.0f, 0.04f);
        }
        for (Vec3 v : jumps) {
            WorldDraw.outline(new AABB(v.x - 0.2, v.y + 0.05, v.z - 0.2, v.x + 0.2, v.y + 0.45, v.z + 0.2), 0xFFE600, 1.0f, 0.03f);
        }
    }
}
