package com.pvpclient.module.hud;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.ColorSetting;
import com.pvpclient.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Arrows around the crosshair pointing to the nearest players, with distances. Private worlds only. */
public final class DirectionIndicatorsModule extends ClientModule {
    private final com.pvpclient.util.CameraInfo cam = new com.pvpclient.util.CameraInfo();
    private final NumberSetting maxPlayers = add(new NumberSetting("Max Players", 3, 1, 5, 1));
    private final NumberSetting radius = add(new NumberSetting("Radius (px)", 55, 25, 140, 1));
    private final NumberSetting arrowSize = add(new NumberSetting("Arrow Size", 9, 4, 20, 1));
    private final NumberSetting maxDistance = add(new NumberSetting("Max Distance", 100, 16, 256, 1));
    private final BooleanSetting showDistance = add(new BooleanSetting("Show Distance", true));
    private final ColorSetting arrowColor = add(new ColorSetting("Arrow Color", 0x8B5CF6));
    private final ColorSetting textColor = add(new ColorSetting("Component Color", 0xFFFFFF));

    public DirectionIndicatorsModule() {
        super("Direction Indicators", "Arrows around the crosshair toward nearby players (private worlds only)", Category.HUD);
        markRestricted();
    }

    @Override
    public void onHudRender(GuiGraphicsExtractor c, float tickDelta) {
        if (mc.level == null || mc.player == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        cam.update(mc, partial);
        double max = maxDistance.get();

        List<AbstractClientPlayer> near = new ArrayList<>();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator() || !p.isAlive()) continue;
            if (p.distanceTo(mc.player) <= max) near.add(p);
        }
        near.sort(Comparator.comparingDouble(p -> p.distanceTo(mc.player)));

        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        float camYaw = cam.yaw;
        int size = arrowSize.getInt();
        double r = radius.get();
        int count = Math.min(maxPlayers.getInt(), near.size());

        for (int i = 0; i < count; i++) {
            AbstractClientPlayer p = near.get(i);
            double dx = p.getX() - cam.pos.x;
            double dz = p.getZ() - cam.pos.z;
            // 0 = straight ahead, positive = to the right
            float rel = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - camYaw);
            double rad = Math.toRadians(rel);
            float ax = cx + (float) (Math.sin(rad) * r);
            float ay = cy - (float) (Math.cos(rad) * r);

            drawArrow(c, ax, ay, rel, size, 0xFF000000 | arrowColor.get());

            if (showDistance.get()) {
                String text = String.format(Locale.ROOT, "%.0fm", (double) p.distanceTo(mc.player));
                float tx = ax + (float) Math.sin(rad) * (size + 9) - mc.font.width(text) / 2f;
                float ty = ay - (float) Math.cos(rad) * (size + 9) - 4f;
                c.text(mc.font, text, Math.round(tx), Math.round(ty), 0xFF000000 | textColor.get(), true);
            }
        }
    }

    /** A filled triangle pointing up, rotated by {@code degrees}. */
    private static void drawArrow(GuiGraphicsExtractor c, float x, float y, float degrees, int size, int argb) {
        var m = c.pose();
        m.pushMatrix();
        m.translate(x, y);
        m.rotate((float) Math.toRadians(degrees));
        int top = -size / 2;
        for (int row = 0; row < size; row++) {
            int half = (int) (row * 0.55);
            c.fill(-half, top + row, half + 1, top + row + 1, argb);
        }
        m.popMatrix();
    }
}
