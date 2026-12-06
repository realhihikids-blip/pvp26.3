package com.pvpclient.gui;

import com.pvpclient.util.Lang;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.*;
import com.pvpclient.util.PrivateWorldGuard;
import com.pvpclient.util.RenderUtil;
import com.pvpclient.util.Smooth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.pvpclient.util.Keys;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Collapsible card for one module: toggle switch in the header, settings and keybind in the body. */
final class ModuleCard implements GuiEntry {
    private static final int HEAD = 30;
    private static final int BIND_ROW = 22;

    private final ClickGuiScreen screen;
    private final ClientModule module;
    private final Font tr = Minecraft.getInstance().font;
    private final Smooth expand = new Smooth(0);
    private final Smooth hover = new Smooth(0);
    private final Smooth on;
    private final Map<Setting<?>, Smooth> anims = new IdentityHashMap<>();

    private boolean open;
    private NumberSetting dragging;
    private int dragX, dragW;

    // ---- color picker state (one picker per ColorSetting, opened with the swatch button) ----
    private static final int PICKER_H = 64;
    private final Set<ColorSetting> pickers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<ColorSetting, float[]> hsv = new IdentityHashMap<>();
    /** Last drawn picker geometry per setting: {svX, svY, svW, svH, hueX, hueW}. */
    private final Map<ColorSetting, int[]> geo = new IdentityHashMap<>();
    private ColorSetting draggingColor;
    private boolean draggingHue;

    ModuleCard(ClickGuiScreen screen, ClientModule module) {
        this.screen = screen;
        this.module = module;
        this.on = new Smooth(module.isEnabled() ? 1 : 0);
    }

    // ---------------------------------------------------------------- layout

    private int rowHeight(Setting<?> s) {
        if (s instanceof NumberSetting) return 28;
        if (s instanceof ColorSetting col) return 24 + (pickers.contains(col) ? PICKER_H : 0);
        if (s instanceof ModeSetting) return 22;
        return 20;
    }

    private int bodyHeight() {
        int h = 8;
        for (Setting<?> s : module.getSettings()) h += rowHeight(s);
        if (!module.isAlwaysOn()) h += BIND_ROW;
        return h;
    }

    @Override
    public int height() {
        return HEAD + (int) Math.round(expand.get() * bodyHeight());
    }

    private Smooth anim(Setting<?> s, double init) {
        return anims.computeIfAbsent(s, k -> new Smooth(init));
    }

    private static boolean hit(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------------------------------------------------------------- render

    @Override
    public void render(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my) {
        boolean hov = hit(mx, my, x, y, w, HEAD);
        hover.to(hov ? 1 : 0);
        double hv = hover.update();
        double ex = expand.update();
        on.to(module.isEnabled() ? 1 : 0);
        double o = on.update();
        int h = height();

        RenderUtil.roundedRect(c, x, y, w, h, 6, Theme.f(RenderUtil.lerpColor(Theme.CARD, Theme.CARD_HOVER, hv)));
        if (o > 0.01) {
            c.fill(x, y + 7, x + 2, y + HEAD - 7, Theme.f(RenderUtil.withAlpha(Theme.a1(), o)));
        }

        int nameColor = RenderUtil.lerpColor(0xFFB4B4CC, Theme.TEXT, Math.max(o, hv * 0.6));
        c.text(tr, Lang.tr(module.getName()), x + 12, y + 6, Theme.f(nameColor), false);
        RenderUtil.text(c, tr, Lang.tr(module.getDescription()), x + 12, y + 18, 0.72f, Theme.f(Theme.DIM), false);

        int swX = x + w - 44;
        if (!module.isAlwaysOn()) {
            drawSwitch(c, swX, y + 9, o);
            if (module.isRestricted() && !PrivateWorldGuard.isAuthorized(Minecraft.getInstance())) {
                String lock = Lang.tr("PRIVATE WORLDS ONLY");
                float lw = tr.width(lock) * 0.65f;
                RenderUtil.text(c, tr, lock, swX - lw - 8, y + 12, 0.65f, Theme.f(Theme.RED), false);
            }
        }

        // rotating chevron
        var m = c.pose();
        m.pushMatrix();
        m.translate(x + w - 10, y + HEAD / 2f);
        m.rotate((float) Math.toRadians(ex * 90.0));
        c.text(tr, ">", -2, -4, Theme.f(Theme.DIM), false);
        m.popMatrix();

        if (ex > 0.02) {
            double saved = Theme.fade;
            Theme.fade = saved * ex;
            screen.scissor(c, x, y + HEAD, x + w, y + h);
            renderBody(c, x, y, w, mx, my);
            c.disableScissor();
            Theme.fade = saved;
        }
    }

    private void drawSwitch(GuiGraphicsExtractor c, int x, int y, double t) {
        RenderUtil.roundedRect(c, x, y, 26, 12, 6, Theme.f(RenderUtil.lerpColor(Theme.TRACK, Theme.a1(), t)));
        RenderUtil.roundedRect(c, x + 2 + (int) Math.round(t * 14), y + 2, 8, 8, 4, Theme.f(0xFFFFFFFF));
    }

    private void renderBody(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my) {
        int rx = x + 10, rw = w - 20, yy = y + HEAD + 4;
        for (Setting<?> s : module.getSettings()) {
            renderRow(c, s, rx, yy, rw, mx, my);
            yy += rowHeight(s);
        }
        if (!module.isAlwaysOn()) renderBind(c, rx, yy, rw, mx, my);
    }

    private void renderRow(GuiGraphicsExtractor c, Setting<?> s, int rx, int ry, int rw, int mx, int my) {
        int label = Theme.f(Theme.DIM);
        if (s instanceof BooleanSetting b) {
            c.text(tr, Lang.tr(b.getName()), rx, ry + 6, label, false);
            Smooth a = anim(b, b.get() ? 1 : 0);
            a.to(b.get() ? 1 : 0);
            drawSwitch(c, rx + rw - 26, ry + 4, a.update());
        } else if (s instanceof NumberSetting n) {
            c.text(tr, Lang.tr(n.getName()), rx, ry + 3, label, false);
            String v = format(n);
            c.text(tr, v, rx + rw - tr.width(v), ry + 3, Theme.f(Theme.TEXT), false);
            double ratio = (n.get() - n.getMin()) / (n.getMax() - n.getMin());
            Smooth a = anim(n, ratio);
            a.to(ratio);
            double t = a.update();
            int fw = (int) Math.round(rw * t);
            RenderUtil.roundedRect(c, rx, ry + 17, rw, 4, 2, Theme.f(Theme.TRACK));
            if (fw > 1) RenderUtil.hGradient(c, rx + 1, ry + 17, Math.max(fw - 1, 1), 4, Theme.f(Theme.a1()), Theme.f(Theme.a2()));
            RenderUtil.roundedRect(c, rx + fw - 3, ry + 15, 6, 8, 3, Theme.f(0xFFFFFFFF));
        } else if (s instanceof ColorSetting col) {
            c.text(tr, Lang.tr(col.getName()), rx, ry + 8, label, false);
            int[] pal = col.getPalette();
            int sx = paletteX(rx, rw, pal.length);
            for (int i = 0; i < pal.length; i++) {
                int px = sx + i * 13;
                if (pal[i] == col.get()) RenderUtil.roundedRect(c, px - 2, ry + 5, 14, 14, 4, Theme.f(0xFFFFFFFF));
                RenderUtil.roundedRect(c, px, ry + 7, 10, 10, 3, Theme.f(0xFF000000 | pal[i]));
            }
            // button that opens the full color picker (shows the current color)
            int bx = rx + rw - 12;
            RenderUtil.roundedRect(c, bx - 1, ry + 5, 14, 14, 4, Theme.f(pickers.contains(col) ? 0xFFFFFFFF : 0xFF6B6B8A));
            RenderUtil.roundedRect(c, bx, ry + 6, 12, 12, 3, Theme.f(0xFF000000 | col.get()));
            if (pickers.contains(col)) renderPicker(c, col, rx, ry, rw);
        } else if (s instanceof ModeSetting mode) {
            c.text(tr, Lang.tr(mode.getName()), rx, ry + 7, label, false);
            int bw = 112;
            int bx = rx + rw - bw;
            boolean hov = hit(mx, my, bx, ry + 3, bw, 16);
            RenderUtil.roundedRect(c, bx, ry + 3, bw, 16, 4, Theme.f(hov ? 0xFF2A2A44 : 0xFF222238));
            String t = Lang.tr(mode.getMode());
            c.text(tr, t, bx + (bw - tr.width(t)) / 2, ry + 7, Theme.f(Theme.TEXT), false);
        }
    }

    private static int paletteX(int rx, int rw, int count) {
        return rx + rw - 18 - count * 13 + 3;
    }

    private float[] hsvOf(ColorSetting col) {
        float[] h = hsv.get(col);
        if (h == null || ColorSetting.hsvToRgb(h[0], h[1], h[2]) != col.get()) {
            h = ColorSetting.rgbToHsv(col.get());
            hsv.put(col, h);
        }
        return h;
    }

    /** Saturation/brightness square plus a hue bar. */
    private void renderPicker(GuiGraphicsExtractor c, ColorSetting col, int rx, int ry, int rw) {
        int svX = rx, svY = ry + 26, svW = rw - 20, svH = PICKER_H - 6;
        int hueX = rx + rw - 14, hueW = 12;
        geo.put(col, new int[]{svX, svY, svW, svH, hueX, hueW});
        float[] h = hsvOf(col);

        for (int i = 0; i < svW; i += 2) {
            float sat = i / (float) (svW - 1);
            int top = 0xFF000000 | ColorSetting.hsvToRgb(h[0], sat, 1f);
            c.fillGradient(svX + i, svY, svX + Math.min(i + 2, svW), svY + svH, Theme.f(top), Theme.f(0xFF000000));
        }
        for (int j = 0; j < svH; j += 2) {
            int hc = 0xFF000000 | ColorSetting.hsvToRgb(j / (float) (svH - 1), 1f, 1f);
            c.fill(hueX, svY + j, hueX + hueW, svY + Math.min(j + 2, svH), Theme.f(hc));
        }
        // markers
        int mx = svX + Math.round(h[1] * (svW - 1)), my = svY + Math.round((1f - h[2]) * (svH - 1));
        c.fill(mx - 3, my - 3, mx + 4, my + 4, Theme.f(0xFFFFFFFF));
        c.fill(mx - 2, my - 2, mx + 3, my + 3, Theme.f(0xFF000000 | col.get()));
        int hy = svY + Math.round(h[0] * (svH - 1));
        c.fill(hueX - 2, hy - 1, hueX + hueW + 2, hy + 2, Theme.f(0xFFFFFFFF));
    }

    private void applyPickerDrag(int mx, int my) {
        ColorSetting col = draggingColor;
        if (col == null) return;
        int[] g = geo.get(col);
        if (g == null) return;
        float[] h = hsvOf(col);
        float ty = clamp01((my - g[1]) / (float) (g[3] - 1));
        if (draggingHue) {
            h[0] = ty;
        } else {
            h[1] = clamp01((mx - g[0]) / (float) (g[2] - 1));
            h[2] = 1f - ty;
        }
        col.set(ColorSetting.hsvToRgb(h[0], h[1], h[2]));
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

    private void renderBind(GuiGraphicsExtractor c, int rx, int ry, int rw, int mx, int my) {
        c.text(tr, Lang.tr("Keybind"), rx, ry + 7, Theme.f(Theme.DIM), false);
        int bw = 84, bx = rx + rw - bw;
        boolean listening = screen.bindTarget() == module;
        boolean hov = hit(mx, my, bx, ry + 3, bw, 16);
        int bg = listening ? RenderUtil.withAlpha(Theme.a1() & 0xFFFFFF, 0.35 * Theme.fade) : Theme.f(hov ? 0xFF2A2A44 : 0xFF222238);
        RenderUtil.roundedRect(c, bx, ry + 3, bw, 16, 4, bg);
        String t = listening ? Lang.tr("Press a key...") : keyName(module.getKeyCode());
        c.text(tr, t, bx + (bw - tr.width(t)) / 2, ry + 7, Theme.f(Theme.TEXT), false);
    }

    static String keyName(int key) {
        if (key == Keys.NONE) return Lang.tr("None");
        return Keys.name(key);
    }

    private static String format(NumberSetting n) {
        return n.getStep() >= 1 ? Integer.toString((int) Math.round(n.get())) : String.format(Locale.ROOT, "%.2f", n.get());
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean click(int x, int y, int w, int mx, int my, int button) {
        if (!hit(mx, my, x, y, w, height())) return false;

        if (my < y + HEAD) {
            if (!module.isAlwaysOn() && button == 0 && mx >= x + w - 48 && mx < x + w - 14) {
                module.toggle();
            } else {
                open = !open;
                expand.to(open ? 1 : 0);
            }
            return true;
        }
        if (!open || expand.get() < 0.6) return true;

        int rx = x + 10, rw = w - 20, yy = y + HEAD + 4;
        for (Setting<?> s : module.getSettings()) {
            int rh = rowHeight(s);
            if (my >= yy && my < yy + rh) {
                clickRow(s, rx, yy, rw, mx, my, button);
                return true;
            }
            yy += rh;
        }
        if (!module.isAlwaysOn() && my >= yy && my < yy + BIND_ROW) {
            if (button == 1) {
                module.setKeyCode(Keys.NONE);
                screen.setBindTarget(null);
            } else {
                screen.setBindTarget(module);
            }
        }
        return true;
    }

    private void clickRow(Setting<?> s, int rx, int ry, int rw, int mx, int my, int button) {
        if (s instanceof BooleanSetting b) {
            if (button == 0) b.toggle();
        } else if (s instanceof NumberSetting n) {
            if (button == 0) {
                dragging = n;
                dragX = rx;
                dragW = rw;
                drag(mx);
            }
        } else if (s instanceof ColorSetting col) {
            if (button != 0) return;
            if (my < ry + 24) {
                int bx = rx + rw - 12;
                if (mx >= bx - 1 && mx < bx + 13) {            // open / close the picker
                    if (!pickers.remove(col)) pickers.add(col); else geo.remove(col);
                    return;
                }
                int[] pal = col.getPalette();
                int sx = paletteX(rx, rw, pal.length);
                for (int i = 0; i < pal.length; i++) {
                    if (mx >= sx + i * 13 - 1 && mx < sx + i * 13 + 11) { col.set(pal[i]); hsv.remove(col); break; }
                }
            } else if (pickers.contains(col)) {
                int[] g = geo.get(col);
                if (g == null) return;
                if (mx >= g[4] - 2 && mx < g[4] + g[5] + 2 && my >= g[1] && my < g[1] + g[3]) {
                    draggingColor = col; draggingHue = true;
                } else if (mx >= g[0] && mx < g[0] + g[2] && my >= g[1] && my < g[1] + g[3]) {
                    draggingColor = col; draggingHue = false;
                } else {
                    return;
                }
                applyPickerDrag(mx, my);
            }
        } else if (s instanceof ModeSetting mode) {
            mode.cycle(button == 1 ? -1 : 1);
        }
    }

    @Override
    public void drag(int mx) {
        if (dragging == null) return;
        double t = Math.max(0, Math.min(1, (mx - dragX) / (double) dragW));
        dragging.set(dragging.getMin() + t * (dragging.getMax() - dragging.getMin()));
    }

    @Override
    public void drag(int mx, int my) {
        drag(mx);
        applyPickerDrag(mx, my);
    }

    @Override
    public void release() { dragging = null; draggingColor = null; }
}
