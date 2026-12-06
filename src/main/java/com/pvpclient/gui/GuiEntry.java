package com.pvpclient.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** One row in the scrolling content list. Coordinates are in menu-local (unscaled) space. */
interface GuiEntry {
    int height();

    void render(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my);

    boolean click(int x, int y, int w, int mx, int my, int button);

    default void drag(int mx) {}

    /** Drag with both coordinates (menu-local); defaults to the horizontal-only version. */
    default void drag(int mx, int my) { drag(mx); }

    default void release() {}
}
