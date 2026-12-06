package com.pvpclient.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a small "Blip Client" label to the title screen (the logo texture is not drawn on 26.3, see README). */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void blip$label(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        String text = "Blip Client";
        int x = mc.getWindow().getGuiScaledWidth() - mc.font.width(text) - 8;
        graphics.text(mc.font, text, x, 8, 0xFFA855F7, true);
    }
}
