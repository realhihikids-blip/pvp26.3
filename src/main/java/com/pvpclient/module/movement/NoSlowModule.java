package com.pvpclient.module.movement;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;

/**
 * No Slow: walk and sprint at full speed while eating, drinking potions, holding a shield up (or drawing a bow),
 * and hit other players with a left click while an item is in use.
 * The hooks live in ClientPlayerEntityMixin and MinecraftClientMixin and call the static methods below.
 */
public final class NoSlowModule extends ClientModule {
    private final BooleanSetting food = add(new BooleanSetting("Food & Potions", true));
    private final BooleanSetting shield = add(new BooleanSetting("Shield", true));
    private final BooleanSetting ranged = add(new BooleanSetting("Bow / Crossbow / Trident", false));
    private final BooleanSetting attack = add(new BooleanSetting("Attack While Using Item", true));

    private static NoSlowModule instance;

    public NoSlowModule() {
        super("No Slow", "Full speed + sprint while eating, drinking or blocking with a shield; attack while using an item", Category.MOVEMENT);
        markRestricted();
        instance = this;
    }

    private static NoSlowModule active() {
        NoSlowModule m = instance;
        return m != null && m.isActive() ? m : null;
    }

    /** True if the slowdown should be skipped for the item the player is currently using. */
    public static boolean removesSlow(LocalPlayer p) {
        NoSlowModule m = active();
        if (m == null || p.isPassenger()) return false;
        ItemStack s = p.getUseItem();
        if (s.isEmpty()) return false;
        if (s.is(Items.SHIELD)) return m.shield.get();
        if (s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.TRIDENT)) return m.ranged.get();
        return m.food.get(); // food, potions, milk, honey, ...
    }

    /** Called at the start of every input pass: turns left clicks into attacks while an item is in use. */
    public static void pumpAttacks(Minecraft mc) {
        NoSlowModule m = active();
        if (m == null || !m.attack.get()) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.gui.screen() != null || !p.isUsingItem()) return;
        while (mc.options.keyAttack.consumeClick()) {
            if (mc.hitResult instanceof EntityHitResult hit && !p.isSpectator()) {
                mc.gameMode.attack(p, hit.getEntity());
                Compat.swing(p, InteractionHand.MAIN_HAND);
            }
        }
    }
}
