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
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.client.settings.KeyModifier;

public final class KeybindPreset {
    private static final String MARKER_FILE = "frontline-keybinds-v2.applied";
    private static boolean checkedThisSession = false;
    private static String lastStatus = "";
    private static long lastStatusAtMs = 0L;

    private record Binding(String key, KeyModifier modifier) {
        static Binding plain(String key) {
            return new Binding(key, KeyModifier.NONE);
        }

        static Binding shift(String key) {
            return new Binding(key, KeyModifier.SHIFT);
        }
    }

    private static final Map<String, Binding> PRESET = new LinkedHashMap<>();

    static {
        // Core Frontline & Squads
        PRESET.put("key.frontline.manual", Binding.plain("key.keyboard.f4"));
        PRESET.put("key.sbwnpc.hud_toggle", Binding.plain("key.keyboard.f6"));

        // Vanilla essentials (kept clean, zero surprises)
        PRESET.put("key.inventory", Binding.plain("key.keyboard.e"));
        PRESET.put("key.drop", Binding.plain("key.keyboard.q"));
        PRESET.put("key.swapOffhand", Binding.plain("key.keyboard.f"));
        PRESET.put("key.chat", Binding.plain("key.keyboard.t"));
        PRESET.put("key.advancements", Binding.plain("key.keyboard.f8"));

        // TaCZ guns (clean FPS ergonomics)
        PRESET.put("key.tacz.reload.desc", Binding.plain("key.keyboard.r"));
        PRESET.put("key.tacz.unload.desc", Binding.plain("key.keyboard.y"));
        PRESET.put("key.tacz.fire_select.desc", Binding.plain("key.keyboard.g"));
        PRESET.put("key.tacz.inspect.desc", Binding.plain("key.keyboard.h"));
        PRESET.put("key.tacz.refit.desc", Binding.plain("key.keyboard.p"));
        PRESET.put("key.tacz.interact.desc", Binding.plain("key.keyboard.o"));
        PRESET.put("key.tacz.melee.desc", Binding.plain("key.keyboard.v"));
        PRESET.put("key.tacz.crawl.desc", Binding.plain("key.keyboard.c"));
        PRESET.put("key.tacz.zoom.desc", Binding.plain("key.keyboard.left.alt"));

        // TaCZ Tactical Breaching (jam clear on Shift+R, flashlight on [)
        PRESET.put("key.tacz_tactical_breaching.clear_malfunction", Binding.shift("key.keyboard.r"));
        PRESET.put("key.tacz_tactical_breaching.toggle_nightstick_flashlight", Binding.plain("key.keyboard.left.bracket"));

        // TACtical Movement (clean lean on Z/X, disable clashing spam keys)
        PRESET.put("key.tacmove.lean_left", Binding.plain("key.keyboard.z"));
        PRESET.put("key.tacmove.lean_right", Binding.plain("key.keyboard.x"));
        PRESET.put("key.tacmove.animation_reload", Binding.plain("key.keyboard.r"));
        PRESET.put("key.tacmove.animation_reload_vic_blank", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.prone_and_slide", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.mantle", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.dolphin_dive", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.high_ready", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.low_ready", Binding.plain("key.keyboard.unknown"));
        PRESET.put("key.tacmove.tac_sprint", Binding.plain("key.keyboard.unknown"));

        // Ping Wheel (3D tactical pings on MMB, settings on F9)
        PRESET.put("key.pingwheel.ping_location", Binding.plain("key.mouse.middle"));
        PRESET.put("key.pingwheel.open_settings", Binding.plain("key.keyboard.f9"));

        // Backpacks, Storage, Curios, Corpse, Maps
        PRESET.put("keybind.sophisticatedbackpacks.open_backpack", Binding.plain("key.keyboard.b"));
        PRESET.put("keybind.sophisticatedstorage.sort", Binding.plain("key.mouse.middle"));
        PRESET.put("key.curios.open.desc", Binding.plain("key.keyboard.i"));
        PRESET.put("key.corpse.death_history", Binding.plain("key.keyboard.f7"));
        PRESET.put("gui.xaero_open_map", Binding.plain("key.keyboard.m"));
        PRESET.put("gui.xaero_new_waypoint", Binding.plain("key.keyboard.n"));
        PRESET.put("gui.xaero_open_settings", Binding.plain("key.keyboard.right.bracket"));

        // Drones (Skyfront) & Aviation (AshVehicle) — freed from T/G/F/H/Z!
        PRESET.put("key.skyfront.drone_arm", Binding.plain("key.keyboard.tab"));
        PRESET.put("key.skyfront.drone_thermal", Binding.plain("key.keyboard.j"));
        PRESET.put("key.skyfront.drone_lrf", Binding.plain("key.keyboard.k"));
        PRESET.put("key.skyfront.drone_orbit", Binding.plain("key.keyboard.l"));
        PRESET.put("key.skyfront.drone_turret", Binding.plain("key.keyboard.left.alt"));
        PRESET.put("key.skyfront.radio_settings", Binding.plain("key.keyboard.grave.accent"));
        PRESET.put("key.sfw.drone_thermal", Binding.plain("key.keyboard.j"));
        PRESET.put("key.sfw.radio_settings", Binding.plain("key.keyboard.grave.accent"));

        PRESET.put("key.ashvehicle.thermalvision", Binding.plain("key.keyboard.j"));
        PRESET.put("key.ashvehicle.open_coordinate", Binding.plain("key.keyboard.k"));
        PRESET.put("key.ashvehicle.vtol_toggle", Binding.plain("key.keyboard.l"));
        PRESET.put("key.ashvehicle.ac130_orbit", Binding.plain("key.keyboard.apostrophe"));
        PRESET.put("key.ashvehicle.toggle_pod", Binding.plain("key.keyboard.u"));
    }

    private KeybindPreset() {}

    public static String recentStatus() {
        if (lastStatus.isEmpty()) return "";
        return (System.currentTimeMillis() - lastStatusAtMs < 6000L) ? lastStatus : "";
    }

    private static void setStatus(String msg) {
        lastStatus = msg;
        lastStatusAtMs = System.currentTimeMillis();
    }

    public static void applyOnceIfNeeded(Minecraft mc) {
        if (checkedThisSession || mc == null || mc.options == null) return;
        checkedThisSession = true;
        try {
            Path marker = mc.gameDirectory.toPath().resolve("config").resolve(MARKER_FILE);
            if (Files.exists(marker)) return;
            applyClientDefaults(mc);
            int changed = apply(mc, false);
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "applied=" + changed + "\n");
            LogUtils.getLogger().info("[Frontline] Applied client defaults and clean tactical keybind preset v2 ({} bindings).", changed);
        } catch (Throwable ex) {
            LogUtils.getLogger().warn("[Frontline] Could not auto-apply keybind preset v2.", ex);
        }
    }

    private static void applyClientDefaults(Minecraft mc) {
        try {
            mc.options.autoJump().set(false);
            mc.options.bobView().set(false);
            mc.options.pauseOnLostFocus = false;
            mc.options.skipMultiplayerWarning = true;
            mc.options.renderDistance().set(Math.min(10, Math.max(8, mc.options.renderDistance().get())));
            mc.options.simulationDistance().set(Math.min(8, Math.max(6, mc.options.simulationDistance().get())));
            mc.options.mipmapLevels().set(2);
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(120);
            if (mc.options.getSoundSourceVolume(SoundSource.MUSIC) > 0.25f) {
                mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.15);
            }
            mc.options.save();
        } catch (Throwable ex) {
            LogUtils.getLogger().warn("[Frontline] Could not apply default Minecraft options.", ex);
        }
    }

    public static int apply(Minecraft mc, boolean showMessage) {
        if (mc == null || mc.options == null) return 0;
        int changed = 0;
        for (KeyMapping km : mc.options.keyMappings) {
            Binding target = PRESET.get(km.getName());
            if (target == null) continue;
            try {
                InputConstants.Key key = InputConstants.getKey(target.key());
                km.setKeyModifierAndCode(target.modifier(), key);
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
        String msg = "§a[FRONTLINE] §fПрименена раскладка v2 (" + changed + " клавиш).";
        setStatus("✔ Раскладка v2 применена (" + changed + ")");
        if (showMessage && mc.player != null) {
            mc.player.displayClientMessage(Component.literal(msg), false);
        }
        return changed;
    }

    public static int resetToDefaults(Minecraft mc, boolean showMessage) {
        if (mc == null || mc.options == null) return 0;
        int reset = 0;
        for (KeyMapping km : mc.options.keyMappings) {
            try {
                km.setToDefault();
                reset++;
            } catch (Throwable ignored) {}
        }
        KeyMapping.resetMapping();
        mc.options.save();
        String msg = "§e[FRONTLINE] §fВсе клавиши сброшены к значениям по умолчанию (" + reset + ").";
        setStatus("↺ Сброшены к дефолту (" + reset + ")");
        if (showMessage && mc.player != null) {
            mc.player.displayClientMessage(Component.literal(msg), false);
        }
        return reset;
    }
}
