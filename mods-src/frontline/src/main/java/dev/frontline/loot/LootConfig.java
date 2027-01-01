package dev.frontline.loot;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

public record LootConfig(boolean enabled, int respawnMinutes, int minHqDistance,
                         int supplyCrateIntervalMinutes, Map<String, Pool> pools) {
    private static final String FILE = "frontline-loot.json";
    private static final Gson GSON = new Gson();

    public enum Tier {
        CIVILIAN, POLICE, MILITARY, AIRDROP;

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    public record Entry(String item, String variant, int weight, int minCount, int maxCount) {}
    public record Pool(int minRolls, int maxRolls, List<Entry> entries) {}
    record Loaded(LootConfig config, Set<ResourceLocation> excluded) {}

    static Loaded load() throws IOException {
        Path dir = FMLPaths.CONFIGDIR.get();
        Path file = dir.resolve(FILE);
        if (Files.notExists(file)) {
            Files.createDirectories(dir);
            try (InputStream defaults = LootConfig.class.getResourceAsStream("/" + FILE)) {
                if (defaults == null) throw new IOException("Missing embedded " + FILE);
                Files.copy(defaults, file);
            }
        }
        LootConfig config;
        try (var reader = Files.newBufferedReader(file)) {
            config = GSON.fromJson(reader, LootConfig.class);
        }
        if (config == null || config.pools == null || config.respawnMinutes < 1
                || config.minHqDistance < 0 || config.supplyCrateIntervalMinutes < 0) {
            throw new IOException("Invalid loot settings in " + FILE);
        }
        for (Tier tier : Tier.values()) {
            Pool pool = config.pools.get(tier.id());
            if (pool == null || pool.minRolls < 1 || pool.maxRolls < pool.minRolls
                    || pool.maxRolls > 27 || pool.entries == null || pool.entries.isEmpty()) {
                throw new IOException("Invalid loot pool: " + tier.id());
            }
            long weight = 0;
            for (Entry entry : pool.entries) {
                if (entry == null || entry.item == null || ResourceLocation.tryParse(entry.item) == null
                        || (entry.variant != null && ResourceLocation.tryParse(entry.variant) == null)
                        || entry.weight <= 0 || entry.minCount < 1 || entry.maxCount < entry.minCount
                        || entry.maxCount > 64) {
                    throw new IOException("Invalid loot entry in " + tier.id());
                }
                weight += entry.weight;
            }
            if (weight > Integer.MAX_VALUE) throw new IOException("Pool weight overflow: " + tier.id());
        }
        return new Loaded(config, exclusions(dir.resolve("item_obliterator.json5")));
    }

    private static Set<ResourceLocation> exclusions(Path file) throws IOException {
        if (Files.notExists(file) && !ModList.get().isLoaded("item_obliterator")) return Set.of();
        try (var reader = Files.newBufferedReader(file)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            Set<ResourceLocation> items = new HashSet<>();
            for (String key : List.of("blacklisted_items", "only_disable_interactions", "only_disable_attacks", "only_disable_recipes")) {
                if (!json.has(key)) {
                    if (key.equals("blacklisted_items")) throw new IOException("Missing " + key + " in " + file);
                    continue;
                }
                for (var value : json.getAsJsonArray(key)) {
                    if (value.isJsonNull()) continue;
                    var id = ResourceLocation.tryParse(value.getAsString());
                    if (id == null) throw new IOException("Expected exact item ID in " + key);
                    items.add(id);
                }
            }
            return Set.copyOf(items);
        }
    }
}
