package com.pvpclient.mixin;

import com.pvpclient.module.movement.NoSlowModule;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftClientMixin {
    /** While an item is in use the game throws away attack clicks; No Slow can process them instead. */
    @Inject(method = "handleKeybinds", at = @At("HEAD"), require = 0)
    private void pvpclient$attackWhileUsing(CallbackInfo ci) {
        NoSlowModule.pumpAttacks((Minecraft) (Object) this);
    }
}
