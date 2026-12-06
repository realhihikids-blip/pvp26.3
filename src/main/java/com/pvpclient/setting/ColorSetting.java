package com.pvpclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** Stores an RGB value (no alpha). The GUI offers a palette; the JSON config accepts any #RRGGBB. */
public final class ColorSetting extends Setting<Integer> {
    public static final int[] DEFAULT_PALETTE = {
            0x8B5CF6, 0x3B82F6, 0x22D3EE, 0x22C55E, 0xFACC15,
            0xF97316, 0xEF4444, 0xEC4899, 0xFFFFFF, 0x9CA3AF
    };

    private final int[] palette;

    public ColorSetting(String name, int rgb) { this(name, rgb, DEFAULT_PALETTE); }

    public ColorSetting(String name, int rgb, int... palette) {
        super(name, rgb & 0xFFFFFF);
        this.palette = palette;
    }

    public int[] getPalette() { return palette; }
    public int rgb() { return value; }
    public float r() { return ((value >> 16) & 255) / 255f; }
    public float g() { return ((value >> 8) & 255) / 255f; }
    public float b() { return (value & 255) / 255f; }

    // ------------------------------------------------------------------ HSV helpers (used by the GUI color picker)

    /** @param h hue 0..1, s saturation 0..1, v brightness 0..1 */
    public static int hsvToRgb(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        float hh = h * 6f;
        int i = (int) hh;
        float f = hh - i;
        float p = v * (1f - s), q = v * (1f - f * s), t = v * (1f - (1f - f) * s);
        float r, g, b;
        switch (i % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (Math.round(r * 255f) << 16) | (Math.round(g * 255f) << 8) | Math.round(b * 255f);
    }

    /** @return {hue, saturation, brightness}, each 0..1 */
    public static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min, h;
        if (d < 1.0E-6f) h = 0f;
        else if (max == r) h = ((g - b) / d) / 6f;
        else if (max == g) h = (2f + (b - r) / d) / 6f;
        else h = (4f + (r - g) / d) / 6f;
        if (h < 0f) h += 1f;
        return new float[]{h, max <= 0f ? 0f : d / max, max};
    }

    /** Pushes a color to full brightness and strong saturation (grays and white stay as they are). */
    public static int vivid(int rgb) {
        float[] hsv = rgbToHsv(rgb);
        if (hsv[1] < 0.08f) return rgb;
        return hsvToRgb(hsv[0], Math.max(hsv[1], 0.85f), 1f);
    }

    @Override public JsonElement toJson() { return new JsonPrimitive(String.format("#%06X", value)); }

    @Override
    public void fromJson(JsonElement e) {
        value = Integer.parseInt(e.getAsString().replace("#", ""), 16) & 0xFFFFFF;
    }
}
