package com.pvpclient.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Holder;

/**
 * Uses one hotbar item the way a player does: select the slot, hold "use" until the item is finished,
 * then switch back. Only one item is used at a time (Auto Heal and Auto Buff share this).
 */
public final class ItemUser {
    private static boolean active, started, once;
    private static int previousSlot, ticks;

    private ItemUser() {}

    public static boolean busy() { return active; }

    public static boolean begin(Minecraft mc, int slot) {
        LocalPlayer p = mc.player;
        if (active || p == null || slot < 0 || slot > 8) return false;
        previousSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);
        mc.options.keyUse.setDown(true);
        active = true;
        started = false;
        once = false;
        ticks = 0;
        return true;
    }

    /** Like begin(), but only taps "use" briefly (for instant items such as ender pearls). */
    public static boolean beginOnce(Minecraft mc, int slot) {
        if (!begin(mc, slot)) return false;
        once = true;
        return true;
    }

    /** Call once per tick. */
    public static void tick(Minecraft mc) {
        if (!active) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gui.screen() != null) { finish(mc); return; }
        ticks++;
        if (p.isUsingItem()) started = true;
        if (once ? ticks >= 2 : ((started && !p.isUsingItem()) || ticks > 80)) finish(mc);
    }

    public static void finish(Minecraft mc) {
        if (!active) return;
        mc.options.keyUse.setDown(false);
        if (mc.player != null && previousSlot >= 0 && previousSlot <= 8) {
            mc.player.getInventory().setSelectedSlot(previousSlot);
        }
        active = false;
        once = false;
    }

    /** True if this potion item carries the given effect. */
    public static boolean hasEffect(ItemStack stack, Holder<MobEffect> effect) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (MobEffectInstance inst : contents.getAllEffects()) {
            if (inst.getEffect().equals(effect)) return true;
        }
        return false;
    }
}
