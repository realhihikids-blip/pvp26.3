package com.pvpclient.mixin;

import com.pvpclient.module.visual.FreecamModule;
import com.pvpclient.module.visual.PlayerEspModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    /** Mouse movement turns the freecam instead of your real character while Freecam runs. */
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true, require = 0)
    private void pvpclient$freecamLook(double dx, double dy, CallbackInfo ci) {
        if (FreecamModule.isRunning() && (Object) this == Minecraft.getInstance().player) {
            FreecamModule.look(dx, dy);
            ci.cancel();
        }
    }

    /** Player ESP "Glow Outline": the game draws its glow silhouette (visible through walls) for players. */
    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true, require = 0)
    private void pvpclient$espGlow(CallbackInfoReturnable<Boolean> cir) {
        if (PlayerEspModule.glowColor((Entity) (Object) this) >= 0) cir.setReturnValue(true);
    }

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true, require = 0)
    private void pvpclient$espColor(CallbackInfoReturnable<Integer> cir) {
        int c = PlayerEspModule.glowColor((Entity) (Object) this);
        if (c >= 0) cir.setReturnValue(c);
    }
}
