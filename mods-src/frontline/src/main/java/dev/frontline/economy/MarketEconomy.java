package dev.frontline.economy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class MarketEconomy extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String NAME = "frontline_economy";
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-economy.json");

    public static final class Settings {
        public boolean enabled = true;
        public double minMultiplier = 0.65;
        public double maxMultiplier = 1.85;
        public double pressureDecayPerMinute = 0.03;
        public double buyPressureStep = 0.08;
        public double sellPressureStep = -0.06;
        public double sellRatio = 0.65;
    }

    private static Settings settings = new Settings();
    private final Map<String, Double> pressure = new HashMap<>();
    private int tickCounter = 0;

    public static MarketEconomy get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(MarketEconomy::loadData, MarketEconomy::new, NAME);
    }

    public static void loadConfig() {
        settings = new Settings();
        if (Files.isRegularFile(FILE)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Settings.class);
                if (loaded != null) settings = loaded;
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Failed to load {}, using defaults.", FILE, e);
            }
        }
    }

    public static void started(ServerStartedEvent event) {
        loadConfig();
    }

    public static int adjustPrice(MinecraftServer server, String key, int basePrice) {
        if (!settings.enabled || basePrice <= 0) return basePrice;
        double mult = multiplier(server, key);
        return Math.max(1, (int) Math.round(basePrice * mult));
    }

    public static double multiplier(MinecraftServer server, String key) {
        if (!settings.enabled) return 1.0;
        double p = get(server).pressure.getOrDefault(key, 0.0);
        return Mth.clamp(1.0 + p, settings.minMultiplier, settings.maxMultiplier);
    }

    public static double sellRatio() {
        return Double.isFinite(settings.sellRatio) ? Mth.clamp(settings.sellRatio, 0.0, 0.95) : 0;
    }

    public static void recordBuy(MinecraftServer server, String key) {
        if (!settings.enabled) return;
        MarketEconomy eco = get(server);
        double cur = eco.pressure.getOrDefault(key, 0.0);
        eco.pressure.put(key, Mth.clamp(cur + settings.buyPressureStep,
                settings.minMultiplier - 1.0, settings.maxMultiplier - 1.0));
        eco.setDirty();
    }

    public static void recordSell(MinecraftServer server, String key) {
        if (!settings.enabled) return;
        MarketEconomy eco = get(server);
        double cur = eco.pressure.getOrDefault(key, 0.0);
        eco.pressure.put(key, Mth.clamp(cur + settings.sellPressureStep,
                settings.minMultiplier - 1.0, settings.maxMultiplier - 1.0));
        eco.setDirty();
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !settings.enabled) return;
        MarketEconomy eco = get(event.getServer());
        if (++eco.tickCounter < 1200) return; // every minute
        eco.tickCounter = 0;
        if (eco.pressure.isEmpty()) return;
        double decay = Math.max(0.0, settings.pressureDecayPerMinute);
        boolean dirty = false;
        var it = eco.pressure.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            double v = e.getValue();
            if (Math.abs(v) <= decay) {
                it.remove();
                dirty = true;
            } else {
                e.setValue(v > 0 ? v - decay : v + decay);
                dirty = true;
            }
        }
        if (dirty) eco.setDirty();
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fleconomy")
                .then(Commands.literal("status").executes(ctx -> {
                    MarketEconomy eco = get(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("§6[Экономика] §ractive=" + settings.enabled
                            + " | позиций под давлением: " + eco.pressure.size()), false);
                    for (var e : eco.pressure.entrySet()) {
                        double mult = Mth.clamp(1.0 + e.getValue(), settings.minMultiplier, settings.maxMultiplier);
                        ctx.getSource().sendSuccess(() -> Component.literal(
                                "  §e" + e.getKey() + "§r: x" + String.format("%.2f", mult)), false);
                    }
                    return 1;
                }))
                .then(Commands.literal("reset").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    MarketEconomy eco = get(ctx.getSource().getServer());
                    eco.pressure.clear();
                    eco.setDirty();
                    ctx.getSource().sendSuccess(() -> Component.literal("§aДавление рынка сброшено."), true);
                    return 1;
                }))
                .then(Commands.literal("reload").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    loadConfig();
                    ctx.getSource().sendSuccess(() -> Component.literal("§aКонфиг экономики перезагружен."), true);
                    return 1;
                })));
    }

    public static MarketEconomy loadData(CompoundTag tag) {
        MarketEconomy eco = new MarketEconomy();
        CompoundTag p = tag.getCompound("pressure");
        for (String key : p.getAllKeys()) {
            eco.pressure.put(key, p.getDouble(key));
        }
        return eco;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag p = new CompoundTag();
        for (var e : pressure.entrySet()) p.putDouble(e.getKey(), e.getValue());
        tag.put("pressure", p);
        return tag;
    }
}
