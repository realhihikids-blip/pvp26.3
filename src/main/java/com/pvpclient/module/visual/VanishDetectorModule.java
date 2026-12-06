package com.pvpclient.module.visual;

import com.pvpclient.util.Compat;
import com.pvpclient.module.Category;
import com.pvpclient.module.ClientModule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class VanishDetectorModule extends ClientModule {

    private long lastNotifyTime = 0;

    public VanishDetectorModule() {
        // Меняем категорию на COMBAT, так как VISUAL в твоем чите называется иначе
        super("VanishDetector+", "Палит админов в Ванише + Авто-Тотем при опасности", Category.COMBAT);
    }

    @Override
    public void onTick() {
        if (!this.isActive() || mc.player == null || mc.level == null || mc.gameMode == null) return;

        // Прямое получение тотема по его ID из реестра игры для обхода ошибок маппинга
        Item totemItem = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", "totem_of_undying"));

        // --- 1. ЛОГИКА АВТО-ТОТЕМА ---
        if (mc.player.getOffhandItem().getItem() != totemItem && mc.player.getHealth() <= 14) {
            Inventory inv = mc.player.getInventory();
            for (int i = 0; i < 45; i++) {
                if (inv.getItem(i).getItem() == totemItem) {
                    int slot = i < 9 ? i + 36 : i;
                    mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, slot, 40, ContainerInput.SWAP, mc.player);
                    break;
                }
            }
        }

        // --- 2. ЛОГИКА ДЕТЕКТОРА ВАНИША ---
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastNotifyTime > 7000) {
            for (Player player : mc.level.players()) {
                if (player != mc.player && player.isInvisible() && mc.player.distanceTo(player) <= 25) {
                    Compat.msg(mc.player, Component.literal("§c[Радар] ВНИМАНИЕ! Рядом обнаружен скрытый АДМИН в ванише!"), false);
                    lastNotifyTime = currentTime;
                    break;
                }
            }
        }
    }
}