package com.pvpclient.util;

import com.mojang.blaze3d.platform.InputConstants;

/** All keyboard access in one place (26.3 replaced GLFW with SDL; key codes come from InputConstants). */
public final class Keys {
    /** "No key" marker stored in the config. */
    public static final int NONE = -1;

    private Keys() {}

    public static boolean isDown(int key) {
        if (key < 0) return false;
        return InputConstants.isKeyDown(key);
    }

    public static String name(int key) {
        if (key < 0) return "None";
        return InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
    }
}
