package com.pvpclient.module.combat;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import net.minecraft.world.entity.Entity;

public class TargetStrafeModule extends ClientModule {

    private final double radius = 2.5; 
    private boolean direction = true; 

    public TargetStrafeModule() {
        super("TargetStrafe+", "Кружение вокруг цели, Анти-отдача и Авто-спринт", Category.COMBAT);
    }

    @Override
    public void onTick() {
        if (!this.isActive() || mc.player == null) return;

        // 1. ФУНКЦИЯ АВТО-БЕГА (AutoSprint)
        if (mc.options.keyUp.isDown() && !mc.player.isShiftKeyDown()) {
            mc.player.setSprinting(true);
        }

        // 2. ФУНКЦИЯ АНТИ-ОТКАТА (NoVelocity)
        if (mc.player.hurtTime > 0) {
            mc.player.setDeltaMovement(0, mc.player.getDeltaMovement().y, 0);
        }

        // 3. ФУНКЦИЯ СТРЕЙФОВ (TargetStrafe)
        Entity target = mc.crosshairPickEntity; 
        if (target == null) return;

        if (mc.player.horizontalCollision) {
            direction = !direction;
        }

        if (mc.player.distanceTo(target) <= radius + 1.5) {
            // ИСПРАВЛЕНО: берём текущий yaw игрока напрямую для стабильной работы
            float yaw = mc.player.getYRot();
            double moveYaw = Math.toRadians(yaw + (direction ? 90 : -90));
            
            mc.player.setDeltaMovement(
                -Math.sin(moveYaw) * 0.23,
                mc.player.getDeltaMovement().y,
                Math.cos(moveYaw) * 0.23
            );
        }
    }
}