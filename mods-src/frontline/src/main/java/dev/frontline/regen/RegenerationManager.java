package dev.frontline.regen;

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
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class RegenerationManager extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("frontline-regeneration.json");
    private static final String NAME = "frontline_regeneration";
    private static final int MAX_QUEUE = 12000;

    public static final class Settings {
        public boolean enabled = true;
        public int repairDelayMinutes = 20;
        public int blocksPerSecond = 24;
        public int minPlayerDistanceBlocks = 24;
    }

    private record PendingBlock(ResourceLocation dim, BlockPos pos, BlockState state, long restoreAtTick) {}

    private static Settings settings = new Settings();
    private final Map<String, PendingBlock> queue = new LinkedHashMap<>();
    private int tickCounter = 0;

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

    public static RegenerationManager get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(tag -> loadData(server, tag), RegenerationManager::new, NAME);
    }

    public static void started(ServerStartedEvent event) {
        loadConfig();
    }

    public static void recordExplosionBlocks(ServerLevel level, List<BlockPos> affected) {
        if (!settings.enabled || affected == null || affected.isEmpty()) return;
        RegenerationManager mgr = get(level.getServer());
        if (mgr.queue.size() >= MAX_QUEUE) return;
        ResourceLocation dim = level.dimension().location();
        long restoreAt = level.getServer().overworld().getGameTime() + Math.max(1, settings.repairDelayMinutes) * 1200L;
        boolean dirty = false;
        for (BlockPos pos : affected) {
            if (mgr.queue.size() >= MAX_QUEUE) break;
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) continue;
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || !state.getFluidState().isEmpty()) continue;
            String key = dim + "|" + pos.asLong();
            if (!mgr.queue.containsKey(key)) {
                mgr.queue.put(key, new PendingBlock(dim, pos.immutable(), state, restoreAt));
                dirty = true;
            }
        }
        if (dirty) mgr.setDirty();
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !settings.enabled) return;
        MinecraftServer server = event.getServer();
        RegenerationManager mgr = get(server);
        if (++mgr.tickCounter < 20 || mgr.queue.isEmpty()) return;
        mgr.tickCounter = 0;

        long now = server.overworld().getGameTime();
        restoreBatch(server, mgr, now, false);
    }

    private static int restoreBatch(MinecraftServer server, RegenerationManager mgr, long now, boolean force) {
        int limit = force ? 256 : Math.max(1, settings.blocksPerSecond);
        int restored = 0;
        double minDistSq = (double) settings.minPlayerDistanceBlocks * settings.minPlayerDistanceBlocks;
        List<String> done = new ArrayList<>();
        for (var e : mgr.queue.entrySet()) {
            if (restored >= limit) break;
            PendingBlock pb = e.getValue();
            if (!force && now < pb.restoreAtTick) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, pb.dim));
            if (level == null || !level.isLoaded(pb.pos)) continue;
            if (!force && anyPlayerNear(level, pb.pos, minDistSq)) continue;
            BlockState cur = level.getBlockState(pb.pos);
            if (cur.isAir() || cur.is(Blocks.FIRE) || cur.canBeReplaced()) {
                level.setBlock(pb.pos, pb.state, 3);
                level.sendParticles(ParticleTypes.CLOUD, pb.pos.getX() + 0.5, pb.pos.getY() + 0.5, pb.pos.getZ() + 0.5,
                        2, 0.25, 0.25, 0.25, 0.01);
            }
            done.add(e.getKey());
            restored++;
        }
        if (!done.isEmpty()) {
            for (String k : done) mgr.queue.remove(k);
            mgr.setDirty();
        }
        return restored;
    }

    private static boolean anyPlayerNear(ServerLevel level, BlockPos pos, double minDistSq) {
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < minDistSq) {
                return true;
            }
        }
        return false;
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flregen")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> {
                    RegenerationManager mgr = get(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("§6[Регенерация] §renabled=" + settings.enabled
                            + " | задержка=" + settings.repairDelayMinutes + " мин | в очереди=" + mgr.queue.size() + " блоков"), false);
                    return 1;
                }))
                .then(Commands.literal("flush").executes(ctx -> {
                    RegenerationManager mgr = get(ctx.getSource().getServer());
                    int n = restoreBatch(ctx.getSource().getServer(), mgr, Long.MAX_VALUE, true);
                    ctx.getSource().sendSuccess(() -> Component.literal("§aВосстановлено блоков: " + n + " (осталось: " + mgr.queue.size() + ")"), true);
                    return n;
                }))
                .then(Commands.literal("clear").executes(ctx -> {
                    RegenerationManager mgr = get(ctx.getSource().getServer());
                    mgr.queue.clear();
                    mgr.setDirty();
                    ctx.getSource().sendSuccess(() -> Component.literal("§eОчередь восстановления очищена."), true);
                    return 1;
                }))
                .then(Commands.literal("toggle").executes(ctx -> {
                    settings.enabled = !settings.enabled;
                    ctx.getSource().sendSuccess(() -> Component.literal("Регенерация: " + settings.enabled), true);
                    return 1;
                })));
    }

    public static RegenerationManager loadData(MinecraftServer server, CompoundTag tag) {
        RegenerationManager mgr = new RegenerationManager();
        var lookup = server.overworld().holderLookup(Registries.BLOCK);
        ListTag list = tag.getList("queue", Tag.TAG_COMPOUND);
        for (Tag raw : list) {
            CompoundTag c = (CompoundTag) raw;
            ResourceLocation dim = ResourceLocation.tryParse(c.getString("dim"));
            if (dim == null) continue;
            BlockPos pos = BlockPos.of(c.getLong("pos"));
            BlockState st = NbtUtils.readBlockState(lookup, c.getCompound("state"));
            long at = c.getLong("at");
            mgr.queue.put(dim + "|" + pos.asLong(), new PendingBlock(dim, pos, st, at));
        }
        return mgr;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (PendingBlock pb : queue.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("dim", pb.dim.toString());
            c.putLong("pos", pb.pos.asLong());
            c.put("state", NbtUtils.writeBlockState(pb.state));
            c.putLong("at", pb.restoreAtTick);
            list.add(c);
        }
        tag.put("queue", list);
        return tag;
    }
}
