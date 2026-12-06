package com.pvpclient.module.visual;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ColorSetting;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.WorldDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Visual-only ghost blocks under your feet while you walk, plus an optional preview of the blocks ahead.
 * Nothing is placed in the world.
 */
public final class BlockTrailModule extends ClientModule {
    private static final String[] NAMES = {"Glass", "Stone", "Obsidian", "Ice", "Slime Block", "Gold Block", "Diamond Block", "Iron Block"};
    private static final int[] COLORS = {0xA8E6F0, 0x8A8A8A, 0x5B2E9E, 0x9DC8FF, 0x7FD64F, 0xFACC15, 0x4AEDD9, 0xD8D8D8};

    private final ModeSetting blockType = add(new ModeSetting("Block", 0, NAMES));
    private final ModeSetting appearance = add(new ModeSetting("Appearance", 1, "Outline", "Filled", "Block Model (filled)"));
    private final BooleanSetting useBlockColor = add(new BooleanSetting("Use Block Color", true));
    private final ColorSetting color = add(new ColorSetting("Color", 0x8B5CF6));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", 0.55, 0.1, 1.0, 0.05));
    private final NumberSetting length = add(new NumberSetting("Trail Length", 12, 2, 48, 1));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime (s)", 4.0, 1.0, 15.0, 0.5));
    private final BooleanSetting preview = add(new BooleanSetting("Preview Ghost Blocks", true));
    private final NumberSetting previewCount = add(new NumberSetting("Preview Blocks", 3, 1, 6, 1));

    private record Trail(BlockPos pos, long born) {}
    private record Ghost(BlockPos pos, double alpha, float scale) {}

    private final ArrayDeque<Trail> trail = new ArrayDeque<>();
    private BlockPos last;

    public BlockTrailModule() {
        super("Block Trail", "Ghost blocks under your feet while you walk (visual only)", Category.VISUALS);
    }

    @Override protected void onDisable() { clear(); }
    @Override public void onIdle() { if (!trail.isEmpty() || last != null) clear(); }

    private void clear() {
        trail.clear();
        last = null;
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) { clear(); return; }

        long now = System.currentTimeMillis();
        long life = (long) (lifetime.get() * 1000.0);
        while (!trail.isEmpty() && now - trail.peekFirst().born() > life) trail.pollFirst();

        BlockPos under = BlockPos.containing(p.getX(), p.getY(), p.getZ()).below();
        if (!under.equals(last)) {
            trail.addLast(new Trail(under, now));
            last = under;
        }
        while (trail.size() > length.getInt()) trail.pollFirst(); // hard cap: nothing grows without limit
    }

    @Override
    public void onWorldRender() {
        LocalPlayer p = mc.player;
        if (p == null) return;

        long now = System.currentTimeMillis();
        double life = Math.max(1.0, lifetime.get() * 1000.0);
        double op = opacity.get();

        List<Ghost> ghosts = new ArrayList<>();
        for (Trail t : trail) {
            double left = 1.0 - (now - t.born()) / life;
            if (left <= 0) continue;
            ghosts.add(new Ghost(t.pos(), op * Math.max(0.12, left), (float) (0.35 + 0.65 * left)));
        }
        if (preview.get()) {
            double yawR = Math.toRadians(p.getYRot());
            double dx = -Math.sin(yawR), dz = Math.cos(yawR);
            double pulse = 0.6 + 0.4 * Math.sin(now / 250.0);
            for (int i = 1; i <= previewCount.getInt(); i++) {
                BlockPos ahead = BlockPos.containing(p.getX() + dx * i, p.getY(), p.getZ() + dz * i).below();
                if (ahead.equals(last)) continue;
                ghosts.add(new Ghost(ahead, op * 0.5 * pulse, 0.8f));
            }
        }
        if (ghosts.isEmpty()) return;

        int rgb = useBlockColor.get() ? COLORS[blockType.get()] : color.get();
        int mode = appearance.get();

        for (Ghost gh : ghosts) {
            AABB box = new AABB(gh.pos()).inflate(0.003);
            if (mode >= 1) WorldDraw.filledBox(box, rgb, (float) (gh.alpha() * 0.55));
            if (mode <= 1) WorldDraw.outline(box, rgb, (float) Math.min(1.0, gh.alpha() + 0.25), 0.03f);
        }
    }
}
