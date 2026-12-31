package dev.frontline.garrison;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class GarrisonConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-garrison.json");

    public static final class Settings {
        public boolean enabled = true;
        public String factionId = "garrison7";
        public String startingControlPointsOwner = "garrison7";
        public int maxActiveNpcs = 16;
        public int maxActiveVehicles = 3;
        public int despawnDistanceBlocks = 180;
        public int patrolSpawnIntervalSeconds = 180;
        public int convoyIntervalSeconds = 600;
        public int minDistanceFromHqBlocks = 85;
        public int patrolSize = 3;
        public List<String> easyNpcPresets = List.of("g7_rifleman", "g7_heavy", "g7_at");
        public List<String> vehicleIds = List.of("superbwarfare:truck", "superbwarfare:lav_150");
    }

    private static Settings current = new Settings();

    private GarrisonConfig() {}

    public static void load() {
        current = new Settings();
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null) {
                    if (loaded.easyNpcPresets == null || loaded.easyNpcPresets.isEmpty()) {
                        loaded.easyNpcPresets = current.easyNpcPresets;
                    }
                    if (loaded.vehicleIds == null) loaded.vehicleIds = List.of();
                    current = loaded;
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Failed to load {}, using defaults.", FILE, e);
            }
        }
    }

    public static Settings get() {
        return current;
    }
}
