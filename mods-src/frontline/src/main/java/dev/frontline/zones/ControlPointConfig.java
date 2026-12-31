package dev.frontline.zones;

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

public final class ControlPointConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-control-points.json");

    public static final class PointDef {
        public String id = "center";
        public String displayName = "Центр";
        public int incomeCredits = 100;
        public int fuelMinutesPerTick = 1;
        public int controlPointsPerTick = 2;
        public int unlocksAirstrikeDiscountPercent = 0;
    }

    public static final class Settings {
        public int captureRadiusBlocks = 20;
        public int captureTimeSeconds = 30;
        public int tickIncomeIntervalSeconds = 60;
        public List<PointDef> points = new ArrayList<>();
    }

    private static Settings current = defaultSettings();
    private static Map<String, PointDef> byId = index(current);

    private ControlPointConfig() {}

    private static Settings defaultSettings() {
        Settings s = new Settings();
        s.points.add(make("center", "Центральная площадь", 120, 2, 3, 0));
        s.points.add(make("depot", "Склад боеприпасов", 90, 1, 2, 0));
        s.points.add(make("factory", "Промзона / Завод", 100, 3, 2, 0));
        s.points.add(make("bridge", "Стратегический мост", 75, 1, 2, 0));
        s.points.add(make("airfield", "Аэродром", 110, 2, 3, 20));
        return s;
    }

    private static PointDef make(String id, String name, int credits, int fuel, int cp, int discount) {
        PointDef p = new PointDef();
        p.id = id; p.displayName = name; p.incomeCredits = credits;
        p.fuelMinutesPerTick = fuel; p.controlPointsPerTick = cp;
        p.unlocksAirstrikeDiscountPercent = discount;
        return p;
    }

    private static Map<String, PointDef> index(Settings s) {
        Map<String, PointDef> map = new LinkedHashMap<>();
        for (PointDef p : s.points) {
            if (p != null && p.id != null && !p.id.isBlank()) map.put(p.id.toLowerCase(), p);
        }
        return map;
    }

    public static void load() {
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null && loaded.points != null && !loaded.points.isEmpty()) {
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
    public static PointDef def(String id) { return id == null ? null : byId.get(id.toLowerCase()); }
    public static List<PointDef> all() { return current.points; }
}
