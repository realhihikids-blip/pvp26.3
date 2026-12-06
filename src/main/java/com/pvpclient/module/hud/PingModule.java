package com.pvpclient.module.hud;

import com.pvpclient.util.Lang;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;

public final class PingModule extends HudModule {
    public PingModule() {
        super("Ping Counter", "Latency to the server", 1.5, 13.5);
    }

    @Override
    protected void draw(GuiGraphicsExtractor c) {
        String text = Lang.tr("Ping: ") + "--";
        if ((mc.getSingleplayerServer() != null)) {
            text = Lang.tr("Ping: local");
        } else if (mc.getConnection() != null && mc.player != null) {
            PlayerInfo entry = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (entry != null) text = Lang.tr("Ping: ") + entry.getLatency() + Lang.tr(" ms");
        }
        textBox(c, text);
    }
}
