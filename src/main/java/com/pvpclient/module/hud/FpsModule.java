package com.pvpclient.module.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class FpsModule extends HudModule {
    public FpsModule() {
        super("FPS Counter", "Frames per second", 1.5, 7.5);
    }

    @Override
    protected void draw(GuiGraphicsExtractor c) {
        textBox(c, "FPS: " + mc.getFps());
    }
}
