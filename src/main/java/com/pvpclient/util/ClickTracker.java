package com.pvpclient.util;

import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;

/** Counts mouse clicks per second by polling button state once per rendered frame. */
public final class ClickTracker {
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
    private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();
    private static boolean leftDown, rightDown;

    private ClickTracker() {}

    public static void update(Minecraft mc) {
        long now = System.currentTimeMillis();
        boolean l = mc.mouseHandler.isLeftPressed();
        boolean r = mc.mouseHandler.isRightPressed();
        if (mc.gui.screen() == null) {
            if (l && !leftDown) LEFT.addLast(now);
            if (r && !rightDown) RIGHT.addLast(now);
        }
        leftDown = l;
        rightDown = r;
        prune(LEFT, now);
        prune(RIGHT, now);
    }

    private static void prune(ArrayDeque<Long> q, long now) {
        while (!q.isEmpty() && now - q.peekFirst() > 1000) q.pollFirst();
    }

    public static int leftCps() { return LEFT.size(); }
    public static int rightCps() { return RIGHT.size(); }
}
