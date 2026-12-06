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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Player ESP. Styles:
 *  - 3D Outline (through walls): the 12 edges of the player's box, drawn in screen space.
 *  - 2D Box (through walls): flat rectangle around the player.
 *  - 3D Box: world-space box (drawn through walls on 26.3, see README).
 *  - Glow Outline (through walls): the game's own glowing silhouette contour, forced on for players.
 */
public final class PlayerEspModule extends ClientModule {
    private static final int STYLE_OUTLINE = 0, STYLE_2D = 1, STYLE_3D = 2, STYLE_GLOW = 3;

    private final ModeSetting style = add(new ModeSetting("Style", 0,
            "3D Outline (through walls)", "2D Box (through walls)", "3D Box", "Glow Outline (through walls)"));
    private final ColorSetting color = add(new ColorSetting("ESP Color", 0x00FF7F));
    private final BooleanSetting vivid = add(new BooleanSetting("Vivid Colors", true));
    private final NumberSetting thickness = add(new NumberSetting("Outline Thickness", 2, 1, 5, 1));
    private final BooleanSetting darkEdge = add(new BooleanSetting("Dark Edge", true));
    private final BooleanSetting teamColors = add(new BooleanSetting("Use Team Colors", false));
    private final BooleanSetting highlight = add(new BooleanSetting("Highlight", true));
    private final ColorSetting highlightColor = add(new ColorSetting("Highlight Color", 0x3B82F6));
    private final NumberSetting distance = add(new NumberSetting("Distance", 64, 8, 128, 1));

    private record Rect(float[] r, int outline, int fill) {}
    private record Outline(float[][] corners, int argb) {}

    /** Box edges as corner-index pairs (corners differ in exactly one bit). */
    private static final int[][] EDGES = {
            {0, 1}, {2, 3}, {4, 5}, {6, 7},
            {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    private static PlayerEspModule instance;

    private final ScreenProjector projector = new ScreenProjector();
    private final List<Rect> rects = new ArrayList<>();
    private final List<Outline> outlines = new ArrayList<>();

    public PlayerEspModule() {
        super("Player ESP", "Outline boxes around players (private worlds only)", Category.VISUALS);
        markRestricted();
        instance = this;
    }

    // ------------------------------------------------------------------ glow hooks (used by the mixins)

    /** RGB for the game's glow outline of this entity, or -1 if the entity should not glow. */
    public static int glowColor(Entity e) {
        PlayerEspModule m = instance;
        if (m == null || !m.isActive() || m.style.get() != STYLE_GLOW) return -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(e instanceof AbstractClientPlayer p)) return -1;
        if (p == mc.player || p.isSpectator() || !p.isAlive()) return -1;
        if (p.distanceTo(mc.player) > m.distance.get()) return -1;
        return m.outlineRgb(p);
    }

    // ------------------------------------------------------------------ helpers

    private int baseRgb(AbstractClientPlayer p) {
        return color.get(); // team colors: Team.getColor() changed in 26.3 (Optional<TeamColor>)
    }

    private int outlineRgb(AbstractClientPlayer p) {
        int rgb = baseRgb(p);
        return vivid.get() ? ColorSetting.vivid(rgb) : rgb;
    }

    private AABB lerpedBox(AbstractClientPlayer p, float td) {
        double dx = Mth.lerp(td, p.xo, p.getX()) - p.getX();
        double dy = Mth.lerp(td, p.yo, p.getY()) - p.getY();
        double dz = Mth.lerp(td, p.zo, p.getZ()) - p.getZ();
        return p.getBoundingBox().move(dx, dy, dz);
    }

    // ------------------------------------------------------------------ extraction pass

    @Override
    public void onWorldRender() {
        rects.clear();
        outlines.clear();
        if (mc.level == null || mc.player == null) return;
        int st = style.get();
        if (st == STYLE_GLOW) return; // drawn by the game itself (see the mixins)

        float td = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double max = distance.get();
        if (st != STYLE_3D) projector.prepare(mc);

        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator() || !p.isAlive()) continue;
            if (p.distanceTo(mc.player) > max) continue;
            AABB box = lerpedBox(p, td);
            int rgb = outlineRgb(p);

            if (st == STYLE_OUTLINE) {
                float[][] corners = projector.projectCorners(box);
                outlines.add(new Outline(corners, 0xFF000000 | rgb));
                if (highlight.get()) {
                    float[] r = projector.project(box);
                    if (r != null) rects.add(new Rect(r, 0, RenderUtil.withAlpha(highlightColor.get(), 0.14)));
                }
            } else if (st == STYLE_2D) {
                float[] r = projector.project(box);
                if (r == null) continue;
                int fill = highlight.get() ? RenderUtil.withAlpha(highlightColor.get(), 0.16) : 0;
                rects.add(new Rect(r, 0xFF000000 | rgb, fill));
            } else {
                WorldDraw.outline(box, rgb, 1.0f, 0.03f);
                if (highlight.get()) WorldDraw.outline(box.inflate(0.04), highlightColor.get(), 1.0f, 0.03f);
            }
        }
    }

    // ------------------------------------------------------------------ hud pass (2D, ignores depth = visible through walls)

    @Override
    public void onHudRender(GuiGraphicsExtractor c, float tickDelta) {
        for (Rect r : rects) {
            if ((r.outline() >>> 24) == 0) {           // fill only
                int x1 = (int) Math.floor(r.r()[0]), y1 = (int) Math.floor(r.r()[1]);
                int x2 = Math.max((int) Math.ceil(r.r()[2]), x1 + 2), y2 = Math.max((int) Math.ceil(r.r()[3]), y1 + 2);
                c.fill(x1, y1, x2, y2, r.fill());
            } else {
                ScreenProjector.drawBox(c, r.r(), r.outline(), r.fill());
            }
        }
        if (outlines.isEmpty()) return;

        int sw = projector.screenWidth(), sh = projector.screenHeight();
        float t = thickness.getFloat();
        for (Outline o : outlines) {
            if (darkEdge.get()) {
                for (int[] e : EDGES) edge(c, o.corners(), e, t + 2f, 0xB0000000, sw, sh);
            }
            for (int[] e : EDGES) edge(c, o.corners(), e, t, o.argb(), sw, sh);
        }
    }

    private static void edge(GuiGraphicsExtractor c, float[][] corners, int[] e, float t, int argb, int sw, int sh) {
        float[] a = corners[e[0]], b = corners[e[1]];
        if (a == null || b == null) return;
        ScreenProjector.drawLine(c, a[0], a[1], b[0], b[1], t, argb, sw, sh);
    }
}
