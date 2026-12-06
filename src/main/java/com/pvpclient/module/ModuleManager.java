package com.pvpclient.module;

import com.pvpclient.PvpClient;
import com.pvpclient.util.Anim;
import com.pvpclient.util.ClickTracker;
import com.pvpclient.util.ItemUser;
import com.pvpclient.util.Keys;
import com.pvpclient.util.WorldDraw;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ModuleManager {
    private final List<ClientModule> modules = new ArrayList<>();
    private final Map<ClientModule, Boolean> keyState = new HashMap<>();

    public void register(ClientModule module) { modules.add(module); }
    public List<ClientModule> all() { return modules; }

    public List<ClientModule> inCategory(Category category) {
        List<ClientModule> out = new ArrayList<>();
        for (ClientModule m : modules) if (m.getCategory() == category) out.add(m);
        return out;
    }

    public void init() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pvpclient", "hud"), this::hud);
        LevelExtractionEvents.END_EXTRACTION.register(ctx -> world());
        WorldDraw.init();
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            ItemUser.finish(mc);
            for (ClientModule m : modules) m.onIdle();
            return;
        }
        ItemUser.tick(mc);
        handleKeybinds(mc);
        for (ClientModule m : modules) {
            if (m.isActive()) m.onTick(); else m.onIdle();
        }
    }

    private void handleKeybinds(Minecraft mc) {
        if (mc.gui.screen() != null) return;
        for (ClientModule m : modules) {
            int key = m.getKeyCode();
            if (key == Keys.NONE || m.isAlwaysOn()) continue;
            boolean down = Keys.isDown(key);
            boolean was = keyState.getOrDefault(m, false);
            if (down && !was) m.toggle();
            keyState.put(m, down);
        }
    }

    private void hud(GuiGraphicsExtractor graphics, DeltaTracker counter) {
        Minecraft mc = Minecraft.getInstance();
        Anim.tick();
        SettingsModule s = PvpClient.settings();
        Anim.enabled = s.animations.get();
        Anim.speed = s.animSpeed.get();
        if (mc.player == null || mc.level == null) return;
        ClickTracker.update(mc);
        if (mc.gui.hud.isHidden()) return;
        float td = counter.getGameTimeDeltaPartialTick(false);
        for (ClientModule m : modules) {
            if (m.isActive()) m.onHudRender(graphics, td);
        }
    }

    private void world() {
        WorldDraw.begin();
        for (ClientModule m : modules) {
            if (m.isActive()) m.onWorldRender();
        }
        WorldDraw.end();
    }
}
