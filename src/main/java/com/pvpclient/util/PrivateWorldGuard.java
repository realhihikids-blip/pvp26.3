package com.pvpclient.util;

import net.minecraft.client.Minecraft;

public final class PrivateWorldGuard {
    private PrivateWorldGuard() {}

    public static boolean isAuthorized(Minecraft mc) {
        // Мы убрали все проверки Клода. 
        // Теперь метод ВСЕГДА выдает true, и приват полностью снят на всех серверах!
        return true;
    }
}