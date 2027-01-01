package dev.frontline.events;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraftforge.fml.loading.FMLPaths;

public record EventConfig(boolean enabled, int minIntervalMinutes, int maxIntervalMinutes,
                          int timeoutMinutes, int airdropWarningSeconds, int airdropUnlockSeconds,
                          int assaultWarningSeconds, int assaultSpawnIntervalSeconds) {
    private static final String FILE = "frontline-events.json";

    static EventConfig load() throws IOException {
        var path = FMLPaths.CONFIGDIR.get().resolve(FILE);
        if (Files.notExists(path)) {
            Files.createDirectories(path.getParent());
            try (var defaults = EventConfig.class.getResourceAsStream("/" + FILE)) {
                if (defaults == null) throw new IOException("Missing embedded " + FILE);
                Files.copy(defaults, path);
            }
        }
        try (var reader = Files.newBufferedReader(path)) {
            var config = new Gson().fromJson(reader, EventConfig.class);
            if (config == null || config.minIntervalMinutes < 1 || config.maxIntervalMinutes < config.minIntervalMinutes
                    || config.maxIntervalMinutes > 1440 || config.timeoutMinutes < 1 || config.timeoutMinutes > 15
                    || config.airdropWarningSeconds < 1 || config.airdropUnlockSeconds < 1
                    || config.assaultWarningSeconds < 1 || config.assaultSpawnIntervalSeconds < 1
                    || (long) config.airdropWarningSeconds + config.airdropUnlockSeconds + 5 >= config.timeoutMinutes * 60L
                    || (long) config.assaultWarningSeconds + config.assaultSpawnIntervalSeconds * 5L >= config.timeoutMinutes * 60L) {
                throw new IOException("Invalid event intervals or timeout in " + FILE);
            }
            return config;
        }
    }
}
