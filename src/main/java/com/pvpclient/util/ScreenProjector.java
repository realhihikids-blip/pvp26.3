package com.pvpclient.util;

import com.pvpclient.util.CameraInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Projects world boxes to screen rectangles so ESP boxes can be drawn in 2D in the HUD pass.
 * 2D drawing ignores the depth buffer, so boxes are visible through walls.
 */
public final class ScreenProjector {
    private final CameraInfo cam = new CameraInfo();
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f proj = new Matrix4f();
    private final Vector4f v = new Vector4f();
    private int sw, sh;

    public void prepare(Minecraft mc) {
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        cam.update(mc, partial);
        view.identity().rotateX((float) Math.toRadians(cam.pitch)).rotateY((float) Math.toRadians(cam.yaw + 180f));
        sw = mc.getWindow().getGuiScaledWidth();
        sh = mc.getWindow().getGuiScaledHeight();
        float aspect = sh == 0 ? 1f : (float) sw / sh;
        proj.identity().perspective((float) Math.toRadians(cam.fov), aspect, 0.05f, 1024f);
    }

    public Vec3 cameraPos() { return cam.pos; }

    private boolean toScreen(double wx, double wy, double wz, float[] out) {
        v.set((float) (wx - cam.pos.x), (float) (wy - cam.pos.y), (float) (wz - cam.pos.z), 1f);
        view.transform(v);
        proj.transform(v);
        if (v.w <= 0.05f) return false;
        out[0] = (v.x / v.w * 0.5f + 0.5f) * sw;
        out[1] = (1f - (v.y / v.w * 0.5f + 0.5f)) * sh;
        return true;
    }

    /** @return {minX, minY, maxX, maxY} in scaled GUI pixels, or null if the box is behind the camera or off screen. */
    public float[] project(AABB b) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        float[] p = new float[2];
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? b.minX : b.maxX;
            double y = (i & 2) == 0 ? b.minY : b.maxY;
            double z = (i & 4) == 0 ? b.minZ : b.maxZ;
            if (!toScreen(x, y, z, p)) return null;
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
        }
        if (maxX < -50 || minX > sw + 50 || maxY < -50 || minY > sh + 50) return null;
        if (maxX - minX > sw * 3f || maxY - minY > sh * 3f) return null;
        return new float[]{minX, minY, maxX, maxY};
    }

    /** @return {x, y} in scaled GUI pixels, or null if the point is behind the camera or off screen. */
    public float[] projectPoint(Vec3 pt) {
        float[] p = new float[2];
        if (!toScreen(pt.x, pt.y, pt.z, p)) return null;
        if (p[0] < -50 || p[0] > sw + 50 || p[1] < -50 || p[1] > sh + 50) return null;
        return p;
    }

    /** Projects the 8 corners of a box (bit0 = x, bit1 = y, bit2 = z; 0 = min side). Behind-camera corners are null. */
    public float[][] projectCorners(AABB b) {
        float[][] out = new float[8][];
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? b.minX : b.maxX;
            double y = (i & 2) == 0 ? b.minY : b.maxY;
            double z = (i & 4) == 0 ? b.minZ : b.maxZ;
            float[] p = new float[2];
            if (toScreen(x, y, z, p)) out[i] = p;
        }
        return out;
    }

    public int screenWidth() { return sw; }
    public int screenHeight() { return sh; }

    /** Solid line of the given thickness (one rotated rectangle), clipped to the screen first. */
    public static void drawLine(GuiGraphicsExtractor c, float x1, float y1, float x2, float y2, float thickness,
                                int argb, int screenW, int screenH) {
        float xmin = -4f, ymin = -4f, xmax = screenW + 4f, ymax = screenH + 4f;
        float dx = x2 - x1, dy = y2 - y1;
        float t0 = 0f, t1 = 1f;
        float[] p = {-dx, dx, -dy, dy};
        float[] q = {x1 - xmin, xmax - x1, y1 - ymin, ymax - y1};
        for (int i = 0; i < 4; i++) {
            if (p[i] == 0f) {
                if (q[i] < 0f) return;
            } else {
                float r = q[i] / p[i];
                if (p[i] < 0f) { if (r > t1) return; if (r > t0) t0 = r; }
                else { if (r < t0) return; if (r < t1) t1 = r; }
            }
        }
        float ax = x1 + t0 * dx, ay = y1 + t0 * dy, bx = x1 + t1 * dx, by = y1 + t1 * dy;
        float ddx = bx - ax, ddy = by - ay;
        float len = (float) Math.sqrt(ddx * ddx + ddy * ddy);
        if (len < 0.5f) return;
        int th = Math.max(1, Math.round(thickness));
        var m = c.pose();
        m.pushMatrix();
        m.translate(ax, ay);
        m.rotate((float) Math.atan2(ddy, ddx));
        m.translate(0f, -th / 2f);
        c.fill(0, 0, Math.max(1, Math.round(len)), th, argb);
        m.popMatrix();
    }

    /** 1px outline with an optional translucent fill. */
    public static void drawBox(GuiGraphicsExtractor c, float[] r, int outlineArgb, int fillArgb) {
        int x1 = (int) Math.floor(r[0]), y1 = (int) Math.floor(r[1]);
        int x2 = Math.max((int) Math.ceil(r[2]), x1 + 2), y2 = Math.max((int) Math.ceil(r[3]), y1 + 2);
        if ((fillArgb >>> 24) > 4) c.fill(x1, y1, x2, y2, fillArgb);
        c.fill(x1, y1, x2, y1 + 1, outlineArgb);
        c.fill(x1, y2 - 1, x2, y2, outlineArgb);
        c.fill(x1, y1, x1 + 1, y2, outlineArgb);
        c.fill(x2 - 1, y1, x2, y2, outlineArgb);
    }
}
