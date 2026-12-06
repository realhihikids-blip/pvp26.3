package com.pvpclient.module.hud;

import com.pvpclient.util.Lang;
import com.pvpclient.PvpClient;
import com.pvpclient.util.ClickTracker;
import com.pvpclient.util.RenderUtil;
import com.pvpclient.util.Smooth;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class KeystrokesModule extends HudModule {
    private final Smooth[] pressed = new Smooth[7];

    public KeystrokesModule() {
        super("Keystrokes", "WASD, mouse buttons and space", 1.5, 22.0);
        for (int i = 0; i < pressed.length; i++) pressed[i] = new Smooth(0);
    }

    @Override
    protected void draw(GuiGraphicsExtractor c) {
        key(c, 0, 24, 0, 22, 22, "W", null, mc.options.keyUp.isDown());
        key(c, 1, 0, 24, 22, 22, "A", null, mc.options.keyLeft.isDown());
        key(c, 2, 24, 24, 22, 22, "S", null, mc.options.keyDown.isDown());
        key(c, 3, 48, 24, 22, 22, "D", null, mc.options.keyRight.isDown());
        key(c, 4, 0, 48, 34, 22, Lang.tr("LMB"), ClickTracker.leftCps() + Lang.tr(" cps"), mc.options.keyAttack.isDown());
        key(c, 5, 36, 48, 34, 22, Lang.tr("RMB"), ClickTracker.rightCps() + Lang.tr(" cps"), mc.options.keyUse.isDown());
        key(c, 6, 0, 72, 70, 14, "", null, mc.options.keyJump.isDown());
    }

    private void key(GuiGraphicsExtractor c, int i, int x, int y, int w, int h, String label, String sub, boolean down) {
        Smooth s = pressed[i];
        s.to(down ? 1 : 0);
        double t = s.update();
        int accent = 0xE0000000 | PvpClient.settings().accentPrimary.get();
        int bg = RenderUtil.lerpColor(0xB00A0A14, accent, t);
        RenderUtil.roundedRect(c, x, y, w, h, 4, bg);
        int fg = RenderUtil.lerpColor(0xFF9A9AB8, 0xFFFFFFFF, t);

        if (i == 6) {
            c.fill(x + 16, y + 6, x + w - 16, y + 8, fg);
        } else if (sub == null) {
            c.text(mc.font, label, x + (w - mc.font.width(label)) / 2, y + 7, fg, false);
        } else {
            c.text(mc.font, label, x + (w - mc.font.width(label)) / 2, y + 3, fg, false);
            float sw = mc.font.width(sub) * 0.7f;
            RenderUtil.text(c, mc.font, sub, x + (w - sw) / 2f, y + 13, 0.7f, fg, false);
        }
    }
}
