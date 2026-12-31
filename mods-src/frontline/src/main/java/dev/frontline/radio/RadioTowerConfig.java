package dev.frontline.radio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class RadioTowerConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-radio-towers.json");

    public record Ingredient(String item, int count) {}
    public record Fuel(String item, int minutes) {}

    public static final class Height {
        public boolean enabled = true;
        public int baseY = 80;
        public int baseRadius = 120;
        public double blocksPerYAbove = 4;
        public double penaltyPerYBelow = 4;
        public int minRadius = 64;
        public int maxRadius = 320;
    }

    public static final class Settings {
        public Height radiusByHeight = new Height();
        public int defaultRadiusBlocks = 120;
        public int maxFuelMinutes = 1440;
        public int startingFuelMinutes = 120;
        public int maxIntegrity = 1000;
        public double explosionDamageMultiplier = 1.0;
        public boolean jamFactionWhenDestroyed = true;
        public List<Ingredient> repairCost = List.of(
                new Ingredient("minecraft:iron_ingot", 8),
                new Ingredient("minecraft:copper_ingot", 6),
                new Ingredient("minecraft:redstone", 4));
        public List<Fuel> fuelItems = List.of(
                new Fuel("minecraft:coal", 30),
                new Fuel("minecraft:charcoal", 30),
                new Fuel("minecraft:coal_block", 270),
                new Fuel("minecraft:redstone_block", 90));
    }

    private static Settings settings = new Settings();
    private static Map<Item, Integer> repairCost = Map.of();
    private static Map<Item, Integer> fuels = Map.of();

    private RadioTowerConfig() {}

    public static void load() {
        settings = new Settings();
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null) {
                    if (loaded.radiusByHeight == null) loaded.radiusByHeight = new Height();
                    if (loaded.repairCost == null) loaded.repairCost = settings.repairCost;
                    if (loaded.fuelItems == null) loaded.fuelItems = settings.fuelItems;
                    settings = loaded;
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Failed to load {}, using defaults.", FILE, e);
            }
        }
        Map<Item, Integer> rep = new HashMap<>();
        for (Ingredient ing : settings.repairCost) {
            ResourceLocation rl = ResourceLocation.tryParse(ing.item());
            if (rl != null && ing.count() > 0) {
                Item item = BuiltInRegistries.ITEM.get(rl);
                if (item != Items.AIR) rep.put(item, ing.count());
            }
        }
        Map<Item, Integer> f = new HashMap<>();
        for (Fuel fuel : settings.fuelItems) {
            ResourceLocation rl = ResourceLocation.tryParse(fuel.item());
            if (rl != null && fuel.minutes() > 0) {
                Item item = BuiltInRegistries.ITEM.get(rl);
                if (item != Items.AIR) f.put(item, fuel.minutes());
            }
        }
        repairCost = Map.copyOf(rep);
        fuels = Map.copyOf(f);
    }

    public static Settings get() { return settings; }
    public static Map<Item, Integer> repairCost() { return repairCost; }
    public static Map<Item, Integer> fuels() { return fuels; }
}
