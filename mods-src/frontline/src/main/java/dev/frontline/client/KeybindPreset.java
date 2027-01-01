package dev.frontline.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.settings.KeyModifier;

public final class KeybindPreset {
    private static final String MARKER_FILE = "frontline-keybinds-v1.applied";
    private static boolean checkedThisSession = false;

    private static final Map<String, String> PRESET = new LinkedHashMap<>();

    static {
        // Core Frontline & Squads
        PRESET.put("key.frontline.manual", "key.keyboard.f4");
        PRESET.put("key.sbwnpc.hud_toggle", "key.keyboard.f6");

        // Vanilla essentials (kept clean, zero surprises)
        PRESET.put("key.inventory", "key.keyboard.e");
        PRESET.put("key.drop", "key.keyboard.q");
        PRESET.put("key.swapOffhand", "key.keyboard.f");
        PRESET.put("key.chat", "key.keyboard.t");
        PRESET.put("key.advancements", "key.keyboard.f8");

        // TaCZ guns (clean FPS ergonomics)
        PRESET.put("key.tacz.reload.desc", "key.keyboard.r");
        PRESET.put("key.tacz.unload.desc", "key.keyboard.y");
        PRESET.put("key.tacz.fire_select.desc", "key.keyboard.g");
        PRESET.put("key.tacz.inspect.desc", "key.keyboard.h");
        PRESET.put("key.tacz.refit.desc", "key.keyboard.p");
        PRESET.put("key.tacz.interact.desc", "key.keyboard.o");
        PRESET.put("key.tacz.melee.desc", "key.keyboard.v");
        PRESET.put("key.tacz.crawl.desc", "key.keyboard.c");
        PRESET.put("key.tacz.zoom.desc", "key.keyboard.left.alt");

        // TACtical Movement (clean lean on Z/X, disable clashing spam keys)
        PRESET.put("key.tacmove.lean_left", "key.keyboard.z");
        PRESET.put("key.tacmove.lean_right", "key.keyboard.x");
        PRESET.put("key.tacmove.animation_reload", "key.keyboard.r");
        PRESET.put("key.tacmove.animation_reload_vic_blank", "key.keyboard.unknown");
        PRESET.put("key.tacmove.prone_and_slide", "key.keyboard.unknown");
        PRESET.put("key.tacmove.mantle", "key.keyboard.unknown");
        PRESET.put("key.tacmove.dolphin_dive", "key.keyboard.unknown");
        PRESET.put("key.tacmove.high_ready", "key.keyboard.unknown");
        PRESET.put("key.tacmove.low_ready", "key.keyboard.unknown");
        PRESET.put("key.tacmove.tac_sprint", "key.keyboard.unknown");

        // Backpacks, Curios, Corpse, Maps
        PRESET.put("keybind.sophisticatedbackpacks.open_backpack", "key.keyboard.b");
        PRESET.put("key.curios.open.desc", "key.keyboard.i");
        PRESET.put("key.corpse.death_history", "key.keyboard.f7");
        PRESET.put("gui.xaero_open_map", "key.keyboard.m");
        PRESET.put("gui.xaero_new_waypoint", "key.keyboard.n");
        PRESET.put("gui.xaero_open_settings", "key.keyboard.right.bracket");

        // Drones (Skyfront) & Aviation (AshVehicle) — freed from T/G/F/H/Z!
        PRESET.put("key.skyfront.drone_arm", "key.keyboard.tab");
        PRESET.put("key.skyfront.drone_thermal", "key.keyboard.j");
        PRESET.put("key.skyfront.drone_lrf", "key.keyboard.k");
        PRESET.put("key.skyfront.drone_orbit", "key.keyboard.l");
        PRESET.put("key.skyfront.drone_turret", "key.keyboard.left.alt");
        PRESET.put("key.skyfront.radio_settings", "key.keyboard.grave.accent");
        PRESET.put("key.sfw.drone_thermal", "key.keyboard.j");
        PRESET.put("key.sfw.radio_settings", "key.keyboard.grave.accent");

        PRESET.put("key.ashvehicle.thermalvision", "key.keyboard.j");
        PRESET.put("key.ashvehicle.open_coordinate", "key.keyboard.k");
        PRESET.put("key.ashvehicle.vtol_toggle", "key.keyboard.l");
        PRESET.put("key.ashvehicle.ac130_orbit", "key.keyboard.apostrophe");
        PRESET.put("key.ashvehicle.toggle_pod", "key.keyboard.u");
    }

    private KeybindPreset() {}

    public static void applyOnceIfNeeded(Minecraft mc) {
        if (checkedThisSession || mc == null || mc.options == null) return;
        checkedThisSession = true;
        try {
            Path marker = mc.gameDirectory.toPath().resolve("config").resolve(MARKER_FILE);
            if (Files.exists(marker)) return;
            int changed = apply(mc, false);
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "applied=" + changed + "\n");
            LogUtils.getLogger().info("[Frontline] Applied clean tactical keybind preset ({} bindings).", changed);
        } catch (Throwable ex) {
            LogUtils.getLogger().warn("[Frontline] Could not auto-apply keybind preset.", ex);
        }
    }

    public static int apply(Minecraft mc, boolean showMessage) {
        if (mc == null || mc.options == null) return 0;
        int changed = 0;
        for (KeyMapping km : mc.options.keyMappings) {
            String target = PRESET.get(km.getName());
            if (target == null) continue;
            try {
                InputConstants.Key key = InputConstants.getKey(target);
                km.setKeyModifierAndCode(KeyModifier.NONE, key);
                changed++;
            } catch (Throwable ignored) {}
        }
        // Keep aim animation synced with vanilla right-click / aim key
        for (KeyMapping km : mc.options.keyMappings) {
            if ("key.tacmove.aim_animation".equals(km.getName())) {
                km.setKeyModifierAndCode(KeyModifier.NONE, InputConstants.Type.MOUSE.getOrCreate(1));
                changed++;
            }
        }
        KeyMapping.resetMapping();
        mc.options.save();
        if (showMessage && mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal("§a[FRONTLINE] §fПрименена чистая раскладка (" + changed + " клавиш)."), false);
        }
        return changed;
    }
}
