package com.pvpclient.module.combat;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.BooleanSetting;
import com.pvpclient.setting.NumberSetting;
import com.pvpclient.util.ItemUser;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.pvpclient.util.Ents;
import net.minecraft.core.Holder;

/** Drinks a potion from your hotbar whenever one of the chosen effects has run out. */
public final class AutoBuffModule extends ClientModule {
    private final BooleanSetting speed = add(new BooleanSetting("Speed", true));
    private final BooleanSetting strength = add(new BooleanSetting("Strength", true));
    private final BooleanSetting fireRes = add(new BooleanSetting("Fire Resistance", false));
    private final BooleanSetting resistance = add(new BooleanSetting("Resistance", false));
    private final BooleanSetting regeneration = add(new BooleanSetting("Regeneration", false));
    private final NumberSetting delay = add(new NumberSetting("Delay (ticks)", 20.0, 0.0, 100.0, 5.0));
    private int cooldown;

    public AutoBuffModule() {
        super("Auto Buff", "Drinks potions to keep chosen effects active (private worlds only)", Category.COMBAT);
        markRestricted();
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.gui.screen() != null) return;
        if (cooldown > 0) { cooldown--; return; }
        if (ItemUser.busy() || p.isUsingItem()) return;

        if (tryBuff(p, speed.get(), Ents.effect("speed"))
                || tryBuff(p, strength.get(), Ents.effect("strength"))
                || tryBuff(p, fireRes.get(), Ents.effect("fire_resistance"))
                || tryBuff(p, resistance.get(), Ents.effect("resistance"))
                || tryBuff(p, regeneration.get(), Ents.effect("regeneration"))) {
            cooldown = delay.getInt();
        }
    }

    private boolean tryBuff(LocalPlayer p, boolean wanted, Holder<MobEffect> effect) {
        if (!wanted || p.hasEffect(effect)) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.POTION) && ItemUser.hasEffect(s, effect)) return ItemUser.begin(mc, i);
        }
        return false;
    }
}
