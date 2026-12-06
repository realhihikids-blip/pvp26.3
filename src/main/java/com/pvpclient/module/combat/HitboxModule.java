package com.pvpclient.module.combat;

import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import com.pvpclient.setting.NumberSetting;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.AABB;

/**
 * Enlarges other players' client-side hitboxes (affects your crosshair and KillAura reach checks).
 * Private worlds only. The Player ESP outline shows the enlarged box.
 */
public final class HitboxModule extends ClientModule {
    private final NumberSetting size = add(new NumberSetting("Hitbox Size", 0.3, 0.0, 4.0, 0.05));

    public HitboxModule() {
        super("Hitbox", "Enlarges other players' hitboxes (private worlds only)", Category.COMBAT);
        markRestricted();
    }

    private static AABB baseBox(AbstractClientPlayer p) {
        return p.getDimensions(p.getPose()).makeBoundingBox(p.position());
    }

    // Re-applied every tick: the game resets an entity's box whenever its position updates.
    @Override
    public void onTick() {
        if (mc.level == null) return;
        double grow = size.get();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            AABB base = baseBox(p);
            p.setBoundingBox(grow > 0 ? base.inflate(grow) : base);
        }
    }

    @Override
    protected void onDisable() { restore(); }

    private void restore() {
        if (mc.level == null) return;
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p != mc.player) p.setBoundingBox(baseBox(p));
        }
    }
}
