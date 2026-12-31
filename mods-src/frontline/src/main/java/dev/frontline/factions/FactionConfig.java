package dev.frontline.factions;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class FactionConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-factions.json");

    public static final class FactionDef {
        public String id = "zk";
        public String shortTag = "ЗК";
        public String displayName = "Западный Корпус";
        public String colorHex = "#3B82F6";
        public boolean aiOnly = false;
        public int hqCoreRadiusBlocks = 64;
        public boolean protectHqFromExplosions = true;
        public int startingTreasury = 2500;

        public int rgb() {
            try {
                return Integer.parseInt(colorHex.replace("#", ""), 16) & 0xFFFFFF;
            } catch (NumberFormatException ignored) {
                return 0x3B82F6;
            }
        }
    }

    public static final class Diplomacy {
        public boolean allowTruces = true;
        public boolean allowTemporaryAlliances = true;
        public boolean friendlyFire = false;
    }

    public static final class Warfare {
        public boolean explosionDestroyInCity = true;
        public boolean extraExplosionEffectInCity = false;
        public boolean hqCoreExplosionProtection = true;
    }

    public static final class Settings {
        public List<FactionDef> factions = new ArrayList<>();
        public Diplomacy diplomacy = new Diplomacy();
        public Warfare warfare = new Warfare();
    }

    private static Settings current = defaultSettings();
    private static Map<String, FactionDef> byId = index(current);

    private FactionConfig() {}

    private static Settings defaultSettings() {
        Settings s = new Settings();
        s.factions.add(make("zk", "ЗК", "Западный Корпус", "#3B82F6", false, 64, true, 2500));
        s.factions.add(make("vf", "ВФ", "Восточный Фронт", "#EF4444", false, 64, true, 2500));
        s.factions.add(make("sd", "СД", "Свободный Дивизион", "#10B981", false, 64, true, 2500));
        s.factions.add(make("garrison7", "Г-7", "Гарнизон-7", "#F59E0B", true, 0, false, 0));
        return s;
    }

    private static FactionDef make(String id, String tag, String name, String color, boolean ai, int r, boolean prot, int tr) {
        FactionDef f = new FactionDef();
        f.id = id;
        f.shortTag = tag;
        f.displayName = name;
        f.colorHex = color;
        f.aiOnly = ai;
        f.hqCoreRadiusBlocks = r;
        f.protectHqFromExplosions = prot;
        f.startingTreasury = tr;
        return f;
    }

    private static Map<String, FactionDef> index(Settings s) {
        Map<String, FactionDef> map = new LinkedHashMap<>();
        for (FactionDef f : s.factions) {
            if (f != null && f.id != null && !f.id.isBlank()) {
                map.put(f.id.toLowerCase(), f);
            }
        }
        return map;
    }

    public static void load() {
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null && loaded.factions != null && !loaded.factions.isEmpty()) {
                    if (loaded.diplomacy == null) loaded.diplomacy = new Diplomacy();
                    if (loaded.warfare == null) loaded.warfare = new Warfare();
                    current = loaded;
                    byId = index(loaded);
                    return;
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Failed to load {}, using defaults.", FILE, e);
            }
        }
        current = defaultSettings();
        byId = index(current);
    }

    public static Settings get() { return current; }
    public static FactionDef def(String id) { return id == null ? null : byId.get(id.toLowerCase()); }
    public static List<FactionDef> all() { return current.factions; }
    public static boolean isAiOnly(String id) {
        FactionDef d = def(id);
        return d != null && d.aiOnly;
    }
}
