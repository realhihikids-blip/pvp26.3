package com.pvpclient.mixin;

import com.pvpclient.module.movement.NoSlowModule;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * No Slow: while an item is being used (eating, drinking, shield...), the movement code is told that no item
 * is in use, so the slowdown is skipped and you can keep sprinting. require = 0: skipped if the target is missing.
 */
@Mixin(LocalPlayer.class)
public abstract class ClientPlayerEntityMixin {
    @Redirect(method = {"aiStep", "canStartSprinting"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"),
            require = 0)
    private boolean pvpclient$noSlow(LocalPlayer self) {
        return self.isUsingItem() && !NoSlowModule.removesSlow(self);
    }
}
