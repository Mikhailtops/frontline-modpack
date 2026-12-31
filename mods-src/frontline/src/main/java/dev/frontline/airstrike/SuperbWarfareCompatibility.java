package dev.frontline.airstrike;

import com.mojang.logging.LogUtils;
import dev.frontline.factions.FactionConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;

public final class SuperbWarfareCompatibility {
    private SuperbWarfareCompatibility() {}

    public static void starting(ServerStartingEvent event) {
        if (!ModList.get().isLoaded("superbwarfare")) return;
        FactionConfig.load();
        boolean wantDestroy = FactionConfig.get().warfare.explosionDestroyInCity;
        boolean wantExtra = FactionConfig.get().warfare.extraExplosionEffectInCity;

        for (ModConfig config : ConfigTracker.INSTANCE.configSets().get(ModConfig.Type.SERVER)) {
            if (!config.getModId().equals("superbwarfare") || !(config.getSpec() instanceof ForgeConfigSpec spec)) {
                continue;
            }
            Object terrain = spec.getValues().get("explosion.explosion_destroy");
            Object extra = spec.getValues().get("explosion.extra_explosion_effect");
            if (terrain instanceof ForgeConfigSpec.BooleanValue destroy
                    && extra instanceof ForgeConfigSpec.BooleanValue effects) {
                if (destroy.get() != wantDestroy || effects.get() != wantExtra) {
                    destroy.set(wantDestroy);
                    effects.set(wantExtra);
                    config.save();
                }
                LogUtils.getLogger().info(
                        "Frontline synced Superb Warfare explosions (destroy={}, extra={}) in {}.",
                        wantDestroy, wantExtra, config.getFileName());
                return;
            }
        }
        LogUtils.getLogger().warn("Could not find Superb Warfare server explosion settings.");
    }
}
