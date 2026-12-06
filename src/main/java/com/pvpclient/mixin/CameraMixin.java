package com.pvpclient.mixin;

import com.pvpclient.module.visual.FreecamModule;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While Freecam runs, the camera uses the freecam position and rotation instead of the player's. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    // The handler takes no target arguments on purpose, so a changed parameter list does not break the hook.
    @Inject(method = {"setup", "update"}, at = @At("TAIL"), require = 0)
    private void pvpclient$freecam(CallbackInfo ci) {
        if (!FreecamModule.isRunning()) return;
        FreecamModule.step();
        setPosition(FreecamModule.camX(), FreecamModule.camY(), FreecamModule.camZ());
        setRotation(FreecamModule.camYaw(), FreecamModule.camPitch());
    }
}
