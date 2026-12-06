package com.pvpclient.module.movement;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.module.bot.BotGuard;
import com.pvpclient.setting.NumberSetting;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Ускоряет ходьбу через модификатор атрибута MOVEMENT_SPEED (тот же механизм, что у зелья
 * Скорости), а не подменой пакетов позиции — так и сервер, и ты сам видите одинаковое движение.
 *
 * Только singleplayer / LAN / authorizedServers (BotGuard): настоящий survival-сервер не разрешает
 * игроку самому задирать себе скорость — он либо откатит тебя назад («rubber-banding»), либо
 * античит забанит за скорость выше ожидаемой. Это не «обход», а честный ускоритель для своего мира.
 */
public final class SpeedModule extends ClientModule {
    private static final Identifier MODIFIER_ID = Identifier.fromNamespaceAndPath("pvpclient", "speed_boost");

    private final NumberSetting multiplier = add(new NumberSetting("Multiplier", 1.5, 1.0, 3.0, 0.05));

    private int warnTicks;

    public SpeedModule() {
        super("Speed", "Ускоряет ходьбу (singleplayer / свои серверы)", Category.MOVEMENT);
        markRestricted();
    }

    private AttributeInstance attr() {
        return mc.player == null ? null : mc.player.getAttribute(Attributes.MOVEMENT_SPEED);
    }

    @Override
    protected void onEnable() { apply(); }

    @Override
    protected void onDisable() {
        AttributeInstance a = attr();
        if (a != null) a.removeModifier(MODIFIER_ID);
    }

    private void apply() {
        AttributeInstance a = attr();
        if (a == null) return;
        a.removeModifier(MODIFIER_ID);
        // ADD_MULTIPLIED_TOTAL: итоговая скорость умножается на (1 + value), т.е. value=0.5 → ×1.5
        a.addTransientModifier(new AttributeModifier(MODIFIER_ID, multiplier.get() - 1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        if (!BotGuard.allowed(mc)) {
            if (warnTicks++ % 60 == 0) Compat.msg(mc.player, Component.literal("Speed: только singleplayer / LAN / authorizedServers"), true);
            setEnabled(false);
            return;
        }
        AttributeInstance a = attr();
        if (a != null && !a.hasModifier(MODIFIER_ID)) apply(); // модификатор могли сбросить (смерть/респавн)
    }
}
