package com.pvpclient.module.visual;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ColorSetting;
import com.pvpclient.setting.ModeSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.RenderUtil;
import com.pvpclient.util.ScreenProjector;
import com.pvpclient.util.WorldDraw;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * Colored boxes for storage blocks. "2D AABB" is drawn on the screen and is visible through walls;
 * "3D AABB" is a world outline that follows normal line of sight. Private worlds only.
 */
public final class ChestEspModule extends ClientModule {
    private final ModeSetting style = add(new ModeSetting("Style", 0, "2D AABB (through walls)", "3D AABB"));
    private final BooleanSetting fill = add(new BooleanSetting("Fill", true));
    private final BooleanSetting chests = add(new BooleanSetting("Chests", true));
    private final BooleanSetting enderChests = add(new BooleanSetting("Ender Chests", true));
    private final BooleanSetting barrels = add(new BooleanSetting("Barrels", true));
    private final BooleanSetting shulkers = add(new BooleanSetting("Shulker Boxes", true));
    private final NumberSetting distance = add(new NumberSetting("Distance", 64, 16, 128, 1));
    private final ColorSetting chestColor = add(new ColorSetting("Chest Color", 0xFACC15));
    private final ColorSetting trappedColor = add(new ColorSetting("Trapped Chest Color", 0xEF4444));
    private final ColorSetting enderColor = add(new ColorSetting("Ender Chest Color", 0x8B5CF6));
    private final ColorSetting barrelColor = add(new ColorSetting("Barrel Color", 0xF97316));
    private final ColorSetting shulkerColor = add(new ColorSetting("Shulker Color", 0xEC4899));

    private record Target(AABB box, int rgb) {}
    private record Rect(float[] r, int outline, int fill) {}

    private final List<Target> targets = new ArrayList<>();
    private final List<Rect> rects = new ArrayList<>();
    private final ScreenProjector projector = new ScreenProjector();
    private int ticks;

    public ChestEspModule() {
        super("Chest ESP", "Colored outlines for chests, barrels and shulkers (private worlds only)", Category.VISUALS);
        markRestricted();
    }

    @Override
    protected void onDisable() { targets.clear(); rects.clear(); }

    // Scan loaded chunks a few times per second instead of every frame.
    @Override
    public void onTick() {
        if (mc.level == null || mc.player == null) { targets.clear(); return; }
        if (ticks++ % 10 != 0) return;

        List<Target> found = new ArrayList<>();
        double max = distance.get();
        int radius = (int) Math.ceil(max / 16.0);
        int pcx = mc.player.blockPosition().getX() >> 4;
        int pcz = mc.player.blockPosition().getZ() >> 4;
        Vec3 me = mc.player.position();

        for (int cx = pcx - radius; cx <= pcx + radius; cx++) {
            for (int cz = pcz - radius; cz <= pcz + radius; cz++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    ColorSetting color = colorFor(be);
                    if (color == null) continue;
                    BlockPos pos = be.getBlockPos();
                    if (Vec3.atCenterOf(pos).distanceTo(me) > max) continue;

                    BlockState state = mc.level.getBlockState(pos);
                    VoxelShape shape = state.getShape(mc.level, pos);
                    AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
                    found.add(new Target(box, color.get()));
                }
            }
        }
        targets.clear();
        targets.addAll(found);
    }

    private ColorSetting colorFor(BlockEntity be) {
        if (be instanceof TrappedChestBlockEntity) return chests.get() ? trappedColor : null;
        if (be instanceof ChestBlockEntity) return chests.get() ? chestColor : null;
        if (be instanceof EnderChestBlockEntity) return enderChests.get() ? enderColor : null;
        if (be instanceof BarrelBlockEntity) return barrels.get() ? barrelColor : null;
        if (be instanceof ShulkerBoxBlockEntity) return shulkers.get() ? shulkerColor : null;
        return null;
    }

    @Override
    public void onWorldRender() {
        rects.clear();
        if (targets.isEmpty()) return;

        if (style.get() == 0) {
            projector.prepare(mc);
            for (Target t : targets) {
                float[] r = projector.project(t.box());
                if (r == null) continue;
                int fillArgb = fill.get() ? RenderUtil.withAlpha(t.rgb(), 0.22) : 0;
                rects.add(new Rect(r, 0xFF000000 | t.rgb(), fillArgb));
            }
            return;
        }

        for (Target t : targets) WorldDraw.outline(t.box(), t.rgb(), 1.0f, 0.03f);
    }

    @Override
    public void onHudRender(GuiGraphicsExtractor c, float tickDelta) {
        for (Rect r : rects) ScreenProjector.drawBox(c, r.r(), r.outline(), r.fill());
    }
}
