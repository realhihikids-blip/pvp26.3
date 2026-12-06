package com.pvpclient.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

/** Calls whose signature changed in 26.3, kept in one place. */
public final class Compat {
    private static String lastOverlay = "";
    private static long lastOverlayTime;

    private Compat() {}

    /** Arm swing: 26.3 needs an animation (taken from the item in that hand). */
    public static void swing(LocalPlayer p, InteractionHand hand) {
        p.swing(hand, p.getItemInHand(hand).getAttackAnimation(), false);
    }

    /**
     * Message to the player. 26.3 has no displayClientMessage; everything goes to chat. "Overlay" messages are
     * periodic warnings, so the same text is shown at most once every 3 seconds.
     */
    public static void msg(LocalPlayer p, Component text, boolean overlay) {
        if (p == null) return;
        if (overlay) {
            String s = text.getString();
            long now = System.currentTimeMillis();
            if (s.equals(lastOverlay) && now - lastOverlayTime < 3000) return;
            lastOverlay = s;
            lastOverlayTime = now;
        }
        p.sendSystemMessage(text);
    }
}
