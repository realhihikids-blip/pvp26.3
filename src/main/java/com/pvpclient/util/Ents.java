package com.pvpclient.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.multiplayer.ClientLevel;

/** Registry-name based lookups: keeps the code independent of class/package moves between 26.x versions. */
public final class Ents {
    private Ents() {}

    /** True if the entity's type has this registry path (e.g. "end_crystal", "ender_pearl", "armor_stand"). */
    public static boolean is(Entity e, String path) {
        if (e == null) return false;
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id != null && id.getPath().equals(path);
    }

    /** Status effect by registry path ("speed", "strength", "instant_health", ...). */
    public static Holder<MobEffect> effect(String path) {
        return BuiltInRegistries.MOB_EFFECT.get(Identifier.withDefaultNamespace(path)).orElseThrow();
    }

    /** Closest player to an entity within maxDist (used to guess who threw a pearl; the owner is not exposed generically). */
    public static Player nearestPlayer(ClientLevel level, Entity to, double maxDist, boolean includeSpectators) {
        Player best = null;
        double bd = maxDist * maxDist;
        for (Player o : level.players()) {
            if (!includeSpectators && o.isSpectator()) continue;
            double d = o.distanceToSqr(to);
            if (d < bd) { bd = d; best = o; }
        }
        return best;
    }
}
