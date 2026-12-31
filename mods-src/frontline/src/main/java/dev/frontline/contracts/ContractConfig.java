package dev.frontline.contracts;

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

public final class ContractConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-contracts.json");

    public static final class Def {
        public String id = "clear_g7_patrol";
        public String title = "Зачистка патруля Гарнизона-7";
        public String type = "KILL_GARRISON";
        public int targetCount = 4;
        public int rewardTreasury = 450;
        public int rewardControlPoints = 5;
    }

    public static final class Settings {
        public int dailyLimitPerFaction = 5;
        public int cancelGraceSeconds = 60;
        public List<Def> contracts = new ArrayList<>();
    }

    private static Settings current = defaultSettings();
    private static Map<String, Def> byId = index(current);

    private ContractConfig() {}

    private static Settings defaultSettings() {
        Settings s = new Settings();
        s.contracts.add(make("clear_g7_patrol", "Зачистка патруля Гарнизона-7", "KILL_GARRISON", 4, 450, 5));
        s.contracts.add(make("capture_sector", "Захват контрольной точки", "CAPTURE_POINT", 1, 600, 8));
        s.contracts.add(make("destroy_tower", "Подавление радиовышки врага", "DESTROY_TOWER", 1, 900, 12));
        s.contracts.add(make("anti_armor", "Уничтожение бронетехники", "KILL_VEHICLE", 1, 750, 10));
        return s;
    }

    private static Def make(String id, String title, String type, int target, int reward, int cp) {
        Def d = new Def();
        d.id = id; d.title = title; d.type = type; d.targetCount = target;
        d.rewardTreasury = reward; d.rewardControlPoints = cp;
        return d;
    }

    private static Map<String, Def> index(Settings s) {
        Map<String, Def> map = new LinkedHashMap<>();
        for (Def d : s.contracts) {
            if (d != null && d.id != null && !d.id.isBlank()) map.put(d.id.toLowerCase(), d);
        }
        return map;
    }

    public static void load() {
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null && loaded.contracts != null && !loaded.contracts.isEmpty()) {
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
    public static Def def(String id) { return id == null ? null : byId.get(id.toLowerCase()); }
    public static List<Def> all() { return current.contracts; }
}
